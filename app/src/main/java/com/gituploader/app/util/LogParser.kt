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

/** Collapses a wall of compiler errors into a short human diagnosis. */
object LogSummary {
    data class Summary(val headline: String, val details: List<String>, val hints: List<String>)

    fun summarize(lines: List<LogLine>): Summary? {
        val errors = lines.filter { it.level == LogLevel.ERROR }.map { it.text.trim() }.filter { it.isNotEmpty() }
        if (errors.isEmpty()) return null
        val hints = ArrayList<String>()
        val details = ArrayList<String>()
        val unresolved = errors.mapNotNull { Regex("^e: file://(\\S+?):(\\d+):\\d+\\s+Unresolved reference '?([^']*)'?").find(it) }
        if (unresolved.isNotEmpty()) {
            val names = unresolved.groupingBy { it.groupValues[3] }.eachCount().entries.sortedByDescending { it.value }
            val files = unresolved.map { it.groupValues[1].substringAfterLast('/') }.distinct()
            details += "${unresolved.size} unresolved reference(s) in ${files.size} file(s): ${files.take(4).joinToString()}"
            details += "Most common: " + names.take(6).joinToString { "${it.key} (${it.value})" }
            val lower = names.map { it.key }
            if (lower.any { it in setOf("core", "feature", "data", "domain", "ui") })
                hints += "Packages like core/feature are missing: the folders were not uploaded, or the module is not in settings.gradle(.kts) / app dependencies."
            if (lower.any { it == "R" }) hints += "'R' unresolved: resources failed to generate (often a manifest/resource error earlier in the log) or the namespace is wrong."
            if (lower.any { it in setOf("dagger", "Inject", "HiltAndroidApp", "AndroidEntryPoint") }) hints += "Hilt/Dagger missing: add the Hilt plugin and ksp/kapt dependencies."
            if (lower.any { it in setOf("navigation", "NavHost", "composable", "rememberNavController") }) hints += "Navigation Compose dependency is missing."
            if (lower.any { it == "adaptive" }) hints += "material3-adaptive dependency is missing."
        }
        val wrong = errors.firstOrNull { it.contains("What went wrong") || it.startsWith("* What went wrong") }
        Regex("Could not resolve ([^\\s]+)").find(errors.joinToString("\n"))?.let { hints += "Dependency '${it.groupValues[1]}' could not be resolved: check its name/version and the repositories block." }
        if (errors.any { it.contains("SDK location not found") }) hints += "Android SDK not found: use the setup-android action or a runner image with the SDK."
        if (errors.any { it.contains("Unsupported class file major version") || it.contains("requires Java") }) hints += "Java version mismatch: set up JDK 17 with actions/setup-java."
        val first = errors.firstOrNull { !it.startsWith("Process completed") && !it.startsWith("FAILURE") && !it.startsWith("e: file") && !it.contains("What went wrong") } ?: errors.first()
        val head = if (unresolved.isNotEmpty()) "The compiler could not find ${unresolved.map { it.groupValues[3] }.distinct().size} name(s)" else first.take(160)
        if (unresolved.isEmpty()) details += errors.filterNot { it.startsWith("Process completed") }.distinct().take(5).map { it.take(200) }
        if (wrong != null && unresolved.isEmpty()) details += wrong
        return Summary(head, details, hints)
    }
}
