package com.example.ui.components

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Copies a downloaded video into the phone's Gallery (Movies/Cinedor), so it can be watched in
 * any video player, shared or moved like any other video. The app's own copy stays as it is.
 */
object GallerySaver {
    suspend fun save(context: Context, record: DownloadRecord): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(record.filePath)
            require(src.exists() && src.length() > 0) { "File not found" }
            val ext = src.extension.ifBlank { "mp4" }.lowercase()
            val mime = when (ext) { "mkv" -> "video/x-matroska"; "webm" -> "video/webm"; "mov" -> "video/quicktime"; else -> "video/mp4" }
            val name = record.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(90).ifBlank { "Cinedor video" } +
                (if (record.quality.isNotBlank()) " (${record.quality})" else "") + ".$ext"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, mime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Cinedor")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("Gallery refused the file")
                try {
                    resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out, 256 * 1024) } } ?: error("Can't write")
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                // Android 9 and older: public Movies folder, then tell the Gallery about it.
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Cinedor").apply { mkdirs() }
                val dest = File(dir, name)
                src.copyTo(dest, overwrite = true)
                android.media.MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mime), null)
            }
            Unit
        }
    }
}
