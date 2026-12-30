package com.example.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class TvUpdate(val versionCode: Int, val versionName: String, val size: Long, val sha256: String, val notes: List<String>)

sealed interface UpdateStep {
    data object Offer : UpdateStep
    data class Loading(val done: Long, val total: Long) : UpdateStep
    /** Downloaded. [needsOk] = Android first wants the "install apps" switch turned on for Cinedor TV. */
    data class Ready(val needsOk: Boolean) : UpdateStep
    data class Failed(val message: String) : UpdateStep
}

/**
 * New versions of the TV app, straight on the TV: each TV build puts its number next to the APK (tv.json, see
 * build-apk.yml). The APK is downloaded, checked against that file, and handed to Android's own installer.
 */
class TvUpdater(
    private val context: Context,
    private val base: String = "https://github.com/bayzid-90/Cinedor/releases/download/tv-latest/",
    private val current: Int = BuildConfig.VERSION_CODE
) {
    private val _update = MutableStateFlow<TvUpdate?>(null)
    val update: StateFlow<TvUpdate?> = _update.asStateFlow()
    private val _step = MutableStateFlow<UpdateStep>(UpdateStep.Offer)
    val step: StateFlow<UpdateStep> = _step.asStateFlow()

    /** (Not the cache of the app itself: on Android 6 the installer could not read it there.) */
    private val dir get() = File(context.externalCacheDir ?: context.cacheDir, "updates")
    private fun file(u: TvUpdate) = File(dir, "CinedorTV-${u.versionCode}.apk")

    private fun open(name: String) = (URL(base + name).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12_000; readTimeout = 20_000; useCaches = false
        setRequestProperty("User-Agent", "Cinedor-TV")
    }

    /** True = GitHub answered (a newer version, if there is one, is then in [update]). */
    suspend fun check(): Boolean = withContext(Dispatchers.IO) {
        if (_step.value is UpdateStep.Loading) return@withContext true
        try {
            val c = open("tv.json")
            val text = try {
                if (c.responseCode != 200) return@withContext false
                c.inputStream.bufferedReader().use { it.readText() }
            } finally { c.disconnect() }
            val u = parse(text) ?: return@withContext false
            if (u.versionCode <= current) {
                dir.deleteRecursively()
                _update.value = null
            } else if (u != _update.value) {
                _step.value = UpdateStep.Offer
                _update.value = u
            }
            true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }

    suspend fun download() = withContext(Dispatchers.IO) {
        val u = _update.value ?: return@withContext
        if (_step.value is UpdateStep.Loading) return@withContext
        _step.value = UpdateStep.Loading(0, u.size)
        val part = File(dir, "part")
        try {
            val done = file(u)
            if (!done.exists() || hash(done) != u.sha256) {
                dir.deleteRecursively(); dir.mkdirs()
                if (dir.usableSpace < u.size * 2 + 20_000_000L) return@withContext fail("Not enough free space on this TV. Remove an app you don't use, then try again.")
                val c = open("CinedorTV.apk")
                try {
                    if (c.responseCode != 200) return@withContext fail(OFFLINE)
                    c.inputStream.use { from ->
                        part.outputStream().use { to ->
                            val buf = ByteArray(64 * 1024); var got = 0L; var told = 0L
                            while (true) {
                                ensureActive()
                                val n = from.read(buf); if (n < 0) break
                                to.write(buf, 0, n); got += n
                                if (got - told > 200_000) { told = got; _step.value = UpdateStep.Loading(got, u.size) }
                            }
                        }
                    }
                } finally { c.disconnect() }
                if (hash(part) != u.sha256) {
                    // Cut off on the way, or an even newer version came out meanwhile.
                    part.delete(); _step.value = UpdateStep.Offer; check()
                    return@withContext fail("The download was not complete. Please try again.")
                }
                part.renameTo(done)
            }
            done.setReadable(true, false)
            _step.value = UpdateStep.Ready(!allowed())
        } catch (e: CancellationException) { _step.value = UpdateStep.Offer; throw e } catch (_: Exception) { fail(OFFLINE) }
    }

    private fun fail(message: String) { _step.value = UpdateStep.Failed(message) }

    private fun allowed() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Back from the TV's settings: is the switch on now? Returns true when installing can go on. */
    fun recheck(): Boolean {
        if ((_step.value as? UpdateStep.Ready)?.needsOk != true || !allowed()) return false
        _step.value = UpdateStep.Ready(false)
        return true
    }

    /** The TV's own page with the "install apps" switch. Not every TV has it; then the installer asks by itself. */
    fun askPermission(from: Context) {
        val page = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
        if (runCatching { from.startActivity(page) }.isFailure) install(from)
    }

    fun install(from: Context) {
        val u = _update.value ?: return
        val apk = file(u)
        if (!apk.exists()) { _step.value = UpdateStep.Offer; return }
        val ok = runCatching {
            // Android 6 can only read a plain file.
            val uri = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) Uri.fromFile(apk)
            else androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", apk)
            from.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }.isSuccess
        if (!ok) fail("This TV can't open its installer. Get the new version at cinedor.vercel.app.")
    }

    private fun hash(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val OFFLINE = "The download stopped. Check the internet and try again."

        fun parse(text: String): TvUpdate? = runCatching {
            val o = JSONObject(text)
            val code = o.getInt("versionCode")
            val sha = o.getString("sha256").lowercase()
            require(code > 0 && sha.length == 64)
            val notes = o.optJSONArray("notes")
            TvUpdate(code, o.optString("versionName").ifBlank { "1.0.$code" }, o.optLong("size"), sha,
                (0 until (notes?.length() ?: 0)).map { notes!!.getString(it) }.filter { it.isNotBlank() }.take(4))
        }.getOrNull()
    }
}
