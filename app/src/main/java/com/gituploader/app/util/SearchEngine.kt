package com.gituploader.app.util

import com.gituploader.app.data.FileMatches
import com.gituploader.app.data.FileNameHit
import com.gituploader.app.data.LineMatch
import com.gituploader.app.data.RepoSnapshot
import com.gituploader.app.data.SearchOptions
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** Pure-Kotlin search / replace over an in-memory [RepoSnapshot]. */
object SearchEngine {

    class InvalidQueryException(message: String) : IllegalArgumentException(message)

    const val MAX_FILES_SHOWN = 400
    const val MAX_LINES_PER_FILE = 25
    const val MAX_LINE_CHARS = 400

    /**
     * Turns what the user typed into regex source. Newlines (typed in the multi-line field, or written as `\n`
     * in regex mode) match both LF and CRLF line endings, so multi-line searches work on Windows-style files too.
     */
    fun toRegexSource(query: String, useRegex: Boolean): String {
        if (!useRegex) {
            return query.replace("\r\n", "\n").split('\n').joinToString("\\r?\\n") { Pattern.quote(it) }
        }
        val sb = StringBuilder()
        var i = 0
        val q = query.replace("\r\n", "\n")
        while (i < q.length) {
            val c = q[i]
            when {
                c == '\\' && i + 1 < q.length -> {
                    if (q[i + 1] == 'n') sb.append("\\r?\\n") else sb.append(c).append(q[i + 1])
                    i += 2
                }
                c == '\n' -> { sb.append("\\r?\\n"); i++ }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString()
    }

    fun compile(options: SearchOptions): Pattern {
        if (options.query.isEmpty()) throw InvalidQueryException("Enter text to search for.")
        var body = toRegexSource(options.query, options.useRegex)
        if (options.wholeWord) body = "(?<![\\p{L}\\p{N}_])(?:$body)(?![\\p{L}\\p{N}_])"
        var flags = Pattern.MULTILINE
        if (options.dotAll) flags = flags or Pattern.DOTALL
        if (!options.caseSensitive) flags = flags or Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        return try {
            Pattern.compile(body, flags)
        } catch (e: PatternSyntaxException) {
            throw InvalidQueryException("Invalid regular expression: ${e.description}")
        }
    }

    /** Replacement text adapted to the file: `\n` escapes (regex mode) and CRLF files. */
    fun adaptReplacement(fileText: String, replacement: String, useRegex: Boolean): String {
        var r = replacement.replace("\r\n", "\n")
        if (useRegex) r = r.replace(Regex("(?<!\\\\)\\\\n"), "\n").replace(Regex("(?<!\\\\)\\\\t"), "\t")
        return if (fileText.contains("\r\n")) r.replace("\n", "\r\n") else r
    }

    /** Comma separated glob list (for example "*.kt, docs") to matchers. A blank list matches everything. */
    fun globMatcher(spec: String): (String) -> Boolean {
        val patterns = spec.split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { globToRegex(it) }
        if (patterns.isEmpty()) return { true }
        return { path ->
            val name = path.substringAfterLast('/')
            patterns.any { it.matcher(path).matches() || it.matcher(name).matches() }
        }
    }

    private fun globToRegex(glob: String): Pattern {
        val sb = StringBuilder()
        var i = 0
        while (i < glob.length) {
            val c = glob[i]
            when (c) {
                '*' -> if (i + 1 < glob.length && glob[i + 1] == '*') {
                    sb.append(".*"); i++
                } else sb.append("[^/]*")
                '?' -> sb.append("[^/]")
                '.', '(', ')', '+', '|', '^', '$', '@', '%', '{', '}', '[', ']', '\\' -> sb.append('\\').append(c)
                else -> sb.append(c)
            }
            i++
        }
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE)
    }

    private fun inScope(path: String, scope: String): Boolean {
        val s = scope.trim('/')
        return s.isEmpty() || path == s || path.startsWith("$s/")
    }

    private fun candidateFilter(options: SearchOptions): (String) -> Boolean {
        val inc = globMatcher(options.include)
        val excSpec = options.exclude.trim()
        val exc: ((String) -> Boolean)? = if (excSpec.isEmpty()) null else globMatcher(excSpec)
        return { path -> inScope(path, options.scopePath) && inc(path) && (exc == null || !exc(path)) }
    }

    /** File name / path search. Supports plain substrings and globs ("*.xml"). */
    fun findFiles(snapshot: RepoSnapshot, query: String, scopePath: String, limit: Int = 300): List<FileNameHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val isGlob = q.any { it == '*' || it == '?' }
        val glob = if (isGlob) globMatcher(q) else null
        val lower = q.lowercase()
        return snapshot.files.asSequence()
            .filter { inScope(it.path, scopePath) }
            .mapNotNull { f ->
                val name = f.path.substringAfterLast('/')
                val score = when {
                    glob != null -> if (glob(f.path)) 1 else return@mapNotNull null
                    name.equals(q, ignoreCase = true) -> 0
                    name.lowercase().startsWith(lower) -> 1
                    name.lowercase().contains(lower) -> 2
                    f.path.lowercase().contains(lower) -> 3
                    else -> return@mapNotNull null
                }
                score to FileNameHit(f.path, f.size)
            }
            .sortedWith(compareBy({ it.first }, { it.second.path.length }, { it.second.path }))
            .map { it.second }
            .take(limit)
            .toList()
    }

    class ContentSearchResult(
        val files: List<FileMatches>,
        val totalFiles: Int,
        val totalMatches: Int,
        val truncated: Boolean,
        val searchedFiles: Int
    )

    private fun stripCr(raw: String, start: Int, end: Int): Triple<String, Int, Int> {
        var crBeforeStart = 0
        var crBeforeEnd = 0
        for (i in raw.indices) {
            if (raw[i] == '\r') {
                if (i < start) crBeforeStart++
                if (i < end) crBeforeEnd++
            }
        }
        return Triple(raw.replace("\r", ""), start - crBeforeStart, end - crBeforeEnd)
    }

    /** Searches the whole text of every file, so patterns may span several lines. [isCancelled] is polled between files. */
    fun searchContent(
        snapshot: RepoSnapshot,
        options: SearchOptions,
        isCancelled: () -> Boolean = { false }
    ): ContentSearchResult {
        val pattern = compile(options)
        val accept = candidateFilter(options)
        val out = ArrayList<FileMatches>()
        var totalMatches = 0
        var matchedFiles = 0
        var searched = 0
        for (file in snapshot.files) {
            if (isCancelled()) break
            val text = file.text ?: continue
            if (!accept(file.path)) continue
            searched++
            var fileMatches = 0
            val shown = ArrayList<LineMatch>()
            val m = pattern.matcher(text)
            var lastPos = 0
            var lineNo = 1
            while (m.find()) {
                if (m.end() == m.start()) continue
                fileMatches++
                for (i in lastPos until m.start()) if (text[i] == '\n') lineNo++
                lastPos = m.start()
                if (shown.size >= MAX_LINES_PER_FILE && shown.last().lineNumber != lineNo) continue
                val last = shown.lastOrNull()
                if (last != null && last.lineNumber == lineNo && last.matchCount > 0) {
                    shown[shown.lastIndex] = last.copy(matchCount = last.matchCount + 1)
                    continue
                }
                val lineStart = text.lastIndexOf('\n', m.start() - 1) + 1
                val endRef = maxOf(m.end() - 1, m.start())
                var lineEnd = text.indexOf('\n', endRef).let { if (it < 0) text.length else it }
                // keep multi-line snippets short
                var cut = lineStart
                var linesInSnippet = 0
                while (cut < lineEnd && linesInSnippet < 6) {
                    val nl = text.indexOf('\n', cut)
                    if (nl < 0 || nl >= lineEnd) { cut = lineEnd; break }
                    cut = nl + 1; linesInSnippet++
                }
                if (linesInSnippet >= 6 && cut < lineEnd) lineEnd = cut - 1
                val raw = text.substring(lineStart, lineEnd.coerceAtLeast(lineStart))
                val s0 = m.start() - lineStart
                val e0 = (m.end() - lineStart).coerceAtMost(raw.length)
                val (line, hs, he) = stripCr(raw, s0, e0)
                val replaced = if (options.replaceMode) runCatching {
                    pattern.matcher(raw).replaceAll(replacementFor(options, text)).replace("\r", "")
                }.getOrNull() else null
                shown += clip(LineMatch(lineNo, line, hs, he, 1, replaced))
            }
            if (fileMatches > 0) {
                matchedFiles++
                totalMatches += fileMatches
                if (out.size < MAX_FILES_SHOWN) out += FileMatches(file.path, fileMatches, shown)
            }
        }
        return ContentSearchResult(out, matchedFiles, totalMatches, matchedFiles > out.size, searched)
    }

    private fun clip(m: LineMatch): LineMatch {
        if (m.line.length <= MAX_LINE_CHARS * 2 && (m.replaced?.length ?: 0) <= MAX_LINE_CHARS * 2) return m
        val from = (m.start - 80).coerceAtLeast(0)
        val to = (from + MAX_LINE_CHARS).coerceAtMost(m.line.length)
        val prefix = if (from > 0) "…" else ""
        val suffix = if (to < m.line.length) "…" else ""
        return m.copy(
            line = prefix + m.line.substring(from, to) + suffix,
            start = (m.start - from + prefix.length).coerceAtLeast(0),
            end = (m.end - from + prefix.length).coerceIn(0, to - from + prefix.length),
            replaced = m.replaced?.take(MAX_LINE_CHARS * 2)
        )
    }

    private fun replacementFor(options: SearchOptions, fileText: String): String {
        val adapted = adaptReplacement(fileText, options.replacement, options.useRegex)
        return if (options.useRegex) adapted else Matcher.quoteReplacement(adapted)
    }

    class ReplaceOutcome(val newText: String, val replacements: Int)

    /** Applies the replacement to a whole file (same semantics as the preview, multi-line aware). */
    fun replaceInText(text: String, pattern: Pattern, options: SearchOptions): ReplaceOutcome {
        var count = 0
        val m = pattern.matcher(text)
        while (m.find()) if (m.end() != m.start()) count++
        if (count == 0) return ReplaceOutcome(text, 0)
        return ReplaceOutcome(pattern.matcher(text).replaceAll(replacementFor(options, text)), count)
    }

    /** Validates the replacement string up-front (e.g. references to missing groups). */
    fun validateReplacement(options: SearchOptions): String? {
        return try {
            val p = compile(options)
            p.matcher("sample").replaceAll(replacementFor(options, ""))
            null
        } catch (e: InvalidQueryException) {
            e.message
        } catch (e: IndexOutOfBoundsException) {
            "Replacement refers to a group that does not exist in the pattern."
        } catch (e: IllegalArgumentException) {
            "Invalid replacement: ${e.message}"
        }
    }
}
