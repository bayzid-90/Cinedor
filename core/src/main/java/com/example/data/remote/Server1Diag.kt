package com.example.data.remote

import com.example.data.model.ContentLanguage
import com.example.data.model.ContentSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Hidden Server 1 test (long-press the logo on Home). Tries MovieBox step by step: the phone's own
 * DNS, the app's DNS bypass, plain requests, then the app's real requests, and writes a short report
 * the owner can copy and send. Nothing is sent anywhere by this.
 */
object Server1Diag {
    private val hosts = listOf("h5-api.aoneroom.com", "moviebox01.com")
    private const val PATH = "/wefeed-h5api-bff/subject/trending?page=1&perPage=3"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private fun short(t: Throwable?): String =
        (t?.javaClass?.simpleName ?: "Error") + ": " + (t?.message ?: "").take(110)

    private fun plainClient(smart: Boolean): OkHttpClient {
        val b = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
        if (smart) b.dns(SmartDns).addInterceptor(MultiNet)
        return b.build()
    }

    private fun describe(body: String): String {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return "not JSON: " + body.take(70).replace("\n", " ")
        val list = o.optJSONObject("data")?.optJSONArray("subjectList")
        return "code=${o.opt("code")} msg=${o.optString("message").take(30)} items=${list?.length() ?: "-"}" +
            (list?.optJSONObject(0)?.optString("title")?.let { " first=\"${it.take(30)}\"" } ?: "")
    }

    private fun plain(host: String, smart: Boolean, out: StringBuilder) {
        val label = if (smart) "app DNS " else "phone DNS"
        val start = System.currentTimeMillis()
        runCatching {
            plainClient(smart).newCall(
                Request.Builder().url("https://$host$PATH").header("User-Agent", UA).build()
            ).execute().use { r ->
                val body = r.body?.string().orEmpty()
                val date = r.header("Date").orEmpty()
                val skew = runCatching {
                    val f = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
                    (System.currentTimeMillis() - f.parse(date)!!.time) / 1000
                }.getOrNull()
                out.append("  $label plain: HTTP ${r.code} ${System.currentTimeMillis() - start}ms ${describe(body)}")
                if (skew != null) out.append(" clock=${skew}s")
                out.append('\n')
            }
        }.onFailure { out.append("  $label plain: FAIL ${System.currentTimeMillis() - start}ms ${short(it)}\n") }
    }

    private suspend fun step(out: StringBuilder, name: String, block: suspend () -> String) {
        val start = System.currentTimeMillis()
        val res = runCatching { withTimeoutOrNull(20_000L) { block() } ?: "TIMEOUT" }
            .getOrElse { "FAIL " + short(it) }
        out.append("  $name: $res (${System.currentTimeMillis() - start}ms)\n")
    }

    suspend fun run(): String = withContext(Dispatchers.IO) {
        val out = StringBuilder()
        out.append("Cinedor Server 1 test\n")
        out.append("Phone time: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())).append('\n')
        out.append("DNS mode: ${SmartDns.mode.name}\n")

        out.append("\n1) Addresses\n")
        for (h in hosts) {
            val sys = runCatching { InetAddress.getAllByName(h).joinToString(",") { it.hostAddress ?: "?" } }.getOrElse { "FAIL " + short(it) }
            val smart = runCatching { SmartDns.lookup(h).joinToString(",") { it.hostAddress ?: "?" } }.getOrElse { "FAIL " + short(it) }
            out.append("  $h\n    phone: ${sys.take(90)}\n    app:   ${smart.take(90)}\n")
        }

        out.append("\n2) Plain requests\n")
        for (h in hosts) {
            out.append(" $h\n")
            plain(h, smart = false, out = out)
            plain(h, smart = true, out = out)
        }

        out.append("\n3) App's own MovieBox requests\n")
        val direct = MovieBoxDirectClient()
        step(out, "trending") { direct.getTrending(1, "en", false).let { "${it.size} items" + (it.firstOrNull()?.let { m -> " first=\"${m.title.take(30)}\"" } ?: "") } }
        step(out, "search lucifer") { direct.search("lucifer", 1, "en", false).let { "${it.size} items" } }
        step(out, "home") { direct.getHome("en", false).let { "${it.sections.size} rows, ${it.banners.size} banners, ${it.trendingItems.size} trending" } }

        out.append("\n4) What the app screens get\n")
        val api = CinePulseApiClient()
        step(out, "Home (all servers)") {
            api.getHome(ContentSource.ALL, ContentLanguage.EN, false, true).let { f ->
                val s1 = f.sections.sumOf { s -> s.items.count { it.source != Server2Client.SOURCE } }
                val s2 = f.sections.sumOf { s -> s.items.count { it.source == Server2Client.SOURCE } }
                "${f.sections.size} rows, Server1 titles=$s1, Server2 titles=$s2"
            }
        }
        step(out, "Home (Server 1 only)") {
            api.getHome(ContentSource.MOVIEBOX, ContentLanguage.EN, false, true).let { "${it.sections.size} rows" }
        }
        step(out, "Search (all)") {
            api.search("lucifer", 1, ContentSource.ALL, false).let { l ->
                "${l.size} items, Server1=${l.count { it.source != Server2Client.SOURCE }}"
            }
        }
        out.toString()
    }
}
