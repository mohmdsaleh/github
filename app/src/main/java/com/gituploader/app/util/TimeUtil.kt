package com.gituploader.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeUtil {

    private fun parse(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val clean = iso.trim().removeSuffix("Z").substringBefore('+').substringBefore('.')
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            fmt.parse(clean)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun epochMillis(iso: String?): Long? = parse(iso)

    /** "just now", "5 min ago", "3 h ago", "2 d ago", otherwise a short date. */
    fun relative(iso: String?): String {
        val t = parse(iso) ?: return ""
        val diff = (System.currentTimeMillis() - t) / 1000
        return when {
            diff < 0 -> "just now"
            diff < 45 -> "just now"
            diff < 90 -> "1 min ago"
            diff < 3600 -> "${diff / 60} min ago"
            diff < 86_400 -> "${diff / 3600} h ago"
            diff < 30L * 86_400 -> "${diff / 86_400} d ago"
            else -> shortDate(t)
        }
    }

    fun dateTime(iso: String?): String {
        val t = parse(iso) ?: return ""
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(t))
    }

    fun clock(epochMillis: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(epochMillis))

    private fun shortDate(t: Long): String = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(t))

    /** Duration between two ISO timestamps, e.g. "2m 14s". Uses "now" when [endIso] is null. */
    fun duration(startIso: String?, endIso: String?): String {
        val s = parse(startIso) ?: return ""
        val e = parse(endIso) ?: System.currentTimeMillis()
        val sec = ((e - s) / 1000).coerceAtLeast(0)
        return when {
            sec < 60 -> "${sec}s"
            sec < 3600 -> "${sec / 60}m ${sec % 60}s"
            else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
        }
    }

    fun resetIn(epochSec: Long): String {
        val mins = ((epochSec - System.currentTimeMillis() / 1000) / 60).coerceAtLeast(0)
        return if (mins < 1) "less than a minute" else "$mins min"
    }
}

fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}
