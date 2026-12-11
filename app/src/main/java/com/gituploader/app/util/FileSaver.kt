package com.gituploader.app.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.gituploader.app.data.SavedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/** Saves downloads into the public Downloads/GitUploader folder (no storage permission needed). */
object FileSaver {

    const val SUB_DIR = "GitUploader"

    fun guessMime(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: when (ext) {
                "md", "kt", "kts", "java", "yml", "yaml", "toml", "gradle", "properties", "log" -> "text/plain"
                else -> "application/octet-stream"
            }
    }

    fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifEmpty { "download" }

    suspend fun save(
        context: Context,
        displayName: String,
        mime: String = guessMime(displayName),
        writer: suspend (OutputStream) -> Unit
    ): SavedFile = withContext(Dispatchers.IO) {
        val safeName = sanitize(displayName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$SUB_DIR")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create a file in Downloads.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    writer(out)
                    out.flush()
                } ?: throw IllegalStateException("Could not open the Downloads file for writing.")
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            SavedFile("Downloads/$SUB_DIR/$safeName", uri.toString(), mime)
        } else {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            val dir = File(base, SUB_DIR).apply { mkdirs() }
            var target = File(dir, safeName)
            var n = 1
            while (target.exists()) {
                val stem = safeName.substringBeforeLast('.', safeName)
                val ext = safeName.substringAfterLast('.', "")
                target = File(dir, if (ext.isEmpty()) "$stem ($n)" else "$stem ($n).$ext")
                n++
            }
            try {
                target.outputStream().use { out ->
                    writer(out)
                    out.flush()
                }
            } catch (e: Throwable) {
                target.delete()
                throw e
            }
            SavedFile(target.absolutePath, null, mime)
        }
    }
}
