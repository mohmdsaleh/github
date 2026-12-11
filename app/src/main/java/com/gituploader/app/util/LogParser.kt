package com.gituploader.app.util

enum class LogLevel { NORMAL, ERROR, WARNING, GROUP, DEBUG }

data class LogLine(val number: Int, val text: String, val level: LogLevel)

data class LogIssue(val lineNumber: Int, val text: String)

/** Turns raw GitHub Actions logs into annotated lines and a short list of errors. */
object LogParser {

    private val timestamp = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z ?")
    private val ansi = Regex("\\u001B\\[[0-9;]*[A-Za-z]")

    fun parse(raw: String): List<LogLine> {
        val out = ArrayList<LogLine>()
        var n = 0
        for (line in raw.split('\n')) {
            n++
            var t = line.removeSuffix("\r")
            t = timestamp.replaceFirst(t, "")
            t = ansi.replace(t, "")
            val level: LogLevel
            when {
                t.startsWith("##[error]") -> { t = t.removePrefix("##[error]"); level = LogLevel.ERROR }
                t.startsWith("##[warning]") -> { t = t.removePrefix("##[warning]"); level = LogLevel.WARNING }
                t.startsWith("##[group]") -> { t = "▸ " + t.removePrefix("##[group]"); level = LogLevel.GROUP }
                t.startsWith("##[endgroup]") -> continue
                t.startsWith("##[debug]") -> { t = t.removePrefix("##[debug]"); level = LogLevel.DEBUG }
                t.startsWith("e: ") || t.contains(" error: ") || t.startsWith("error:") ||
                    t.startsWith("FAILURE:") || t.contains("What went wrong") ||
                    Regex("^\\s*[A-Za-z0-9_.]+(Exception|Error):").containsMatchIn(t) -> level = LogLevel.ERROR
                t.startsWith("w: ") || t.contains(" warning: ") -> level = LogLevel.WARNING
                else -> level = LogLevel.NORMAL
            }
            out += LogLine(n, t, level)
        }
        return out
    }

    /** First [limit] distinct error lines, with the usual "Process completed" noise last. */
    fun issues(lines: List<LogLine>, limit: Int = 60): List<LogIssue> {
        val seen = HashSet<String>()
        val important = ArrayList<LogIssue>()
        val noise = ArrayList<LogIssue>()
        for (l in lines) {
            if (l.level != LogLevel.ERROR) continue
            val text = l.text.trim()
            if (text.isEmpty() || !seen.add(text)) continue
            val issue = LogIssue(l.number, text)
            if (text.startsWith("Process completed with exit code")) noise += issue else important += issue
        }
        return (important + noise).take(limit)
    }
}
