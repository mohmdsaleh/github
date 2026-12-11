package com.gituploader.app.util

import java.io.InputStream
import java.util.zip.ZipInputStream

/** Unpacks a ZIP in memory so its files can be staged for upload. Hostile archives are rejected. */
object ZipImport {
    class Result(val rootName: String?, val files: List<Pair<String, ByteArray>>)

    fun extract(input: InputStream, maxFiles: Int = 5000, maxTotalBytes: Long = 300L * 1024 * 1024): Result {
        val out = ArrayList<Pair<String, ByteArray>>()
        var total = 0L
        ZipInputStream(input.buffered()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val name = clean(e.name)
                if (!e.isDirectory && name != null) {
                    if (out.size >= maxFiles) throw IllegalStateException("The ZIP has more than $maxFiles files.")
                    val bytes = zin.readBytes()
                    total += bytes.size
                    if (total > maxTotalBytes) throw IllegalStateException("The ZIP expands to more than ${maxTotalBytes / 1_048_576} MB.")
                    out += name to bytes
                }
                e = zin.nextEntry
            }
        }
        // One common top-level folder is stripped and reported as the root name.
        val tops = out.map { it.first.substringBefore('/', "") }.toSet()
        if (tops.size == 1 && tops.first().isNotEmpty() && out.all { it.first.contains('/') }) {
            val root = tops.first()
            return Result(root, out.map { it.first.removePrefix("$root/") to it.second })
        }
        return Result(null, out)
    }

    /** Normalises an entry name; null for entries that must be skipped (unsafe or junk). */
    fun clean(raw: String): String? {
        val n = raw.replace('\\', '/').trimStart('/')
        if (n.isEmpty()) return null
        val parts = n.split('/')
        if (parts.any { it == ".." || it == "." || it.isEmpty() }) return null
        if (parts.first() == "__MACOSX" || parts.last() == ".DS_Store" || parts.last() == "Thumbs.db") return null
        return n
    }
}
