package com.gituploader.app.util

/** Cheap, dependency-free checks that show a problem while typing (JSON, YAML tabs, unbalanced brackets). */
object SyntaxLint {
    data class Problem(val line: Int, val message: String)   // 1-based line

    fun check(path: String, text: String, limit: Int = 200_000): List<Problem> {
        if (text.length > limit) return emptyList()
        val ext = path.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "json" -> json(text)
            "yml", "yaml" -> yaml(text)
            "kt", "kts", "java", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "cs", "go", "rs", "swift", "dart", "php", "css", "scss" -> brackets(text, hashComments = false)
            "py", "rb", "sh" -> brackets(text, hashComments = true)
            else -> emptyList()
        }
    }

    fun yaml(text: String): List<Problem> {
        val out = ArrayList<Problem>()
        text.split('\n').forEachIndexed { i, l ->
            if (Regex("^ *\t").containsMatchIn(l)) out += Problem(i + 1, "YAML must be indented with spaces, not tabs.")
        }
        return out
    }

    /** Strict JSON validation; reports the first error only (line of the offending character). */
    fun json(text: String): List<Problem> {
        if (text.isBlank()) return emptyList()
        var i = 0
        var line = 1
        class Fail(val msg: String, val ln: Int) : Exception()
        fun fail(m: String): Nothing = throw Fail(m, line)
        fun ws() { while (i < text.length && text[i].isWhitespace()) { if (text[i] == '\n') line++; i++ } }
        fun str() {
            i++ // opening quote
            while (i < text.length) {
                val c = text[i]
                if (c == '"') { i++; return }
                if (c == '\n') fail("Unterminated string")
                if (c == '\\') i++
                i++
            }
            fail("Unterminated string")
        }
        fun value(depth: Int) {
            if (depth > 200) fail("Nested too deeply")
            ws()
            if (i >= text.length) fail("Unexpected end of file")
            when (val c = text[i]) {
                '{' -> {
                    i++; ws()
                    if (i < text.length && text[i] == '}') { i++; return }
                    while (true) {
                        ws()
                        if (i >= text.length) fail("Unexpected end of file")
                        if (text[i] != '"') fail("Expected a property name in quotes")
                        str(); ws()
                        if (i >= text.length || text[i] != ':') fail("Expected ':' after the property name")
                        i++; value(depth + 1); ws()
                        if (i >= text.length) fail("Unexpected end of file")
                        if (text[i] == ',') { i++; continue }
                        if (text[i] == '}') { i++; return }
                        fail("Expected ',' or '}'")
                    }
                }
                '[' -> {
                    i++; ws()
                    if (i < text.length && text[i] == ']') { i++; return }
                    while (true) {
                        value(depth + 1); ws()
                        if (i >= text.length) fail("Unexpected end of file")
                        if (text[i] == ',') { i++; continue }
                        if (text[i] == ']') { i++; return }
                        fail("Expected ',' or ']'")
                    }
                }
                '"' -> str()
                else -> {
                    val m = Regex("^(-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?|true|false|null)").find(text.substring(i, minOf(text.length, i + 64)))
                        ?: fail("Unexpected '${c}'")
                    i += m.value.length
                }
            }
        }
        return try {
            value(0); ws()
            if (i < text.length) fail("Unexpected text after the end of the JSON value")
            emptyList()
        } catch (e: Fail) { listOf(Problem(e.ln, e.msg)) }
    }

    /** Reports the first unmatched/mismatched bracket, skipping strings and comments. */
    fun brackets(text: String, hashComments: Boolean): List<Problem> {
        val stack = ArrayList<Pair<Char, Int>>()
        var line = 1
        var i = 0
        val pairs = mapOf(')' to '(', ']' to '[', '}' to '{')
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\n' -> line++
                c == '/' && !hashComments && text.startsWith("//", i) -> { while (i < text.length && text[i] != '\n') i++; continue }
                c == '/' && !hashComments && text.startsWith("/*", i) -> {
                    i += 2
                    while (i < text.length && !text.startsWith("*/", i)) { if (text[i] == '\n') line++; i++ }
                    i += 2; continue
                }
                c == '#' && hashComments -> { while (i < text.length && text[i] != '\n') i++; continue }
                c == '"' || c == '\'' || c == '`' -> {
                    if (text.startsWith("\"\"\"", i)) {
                        i += 3
                        while (i < text.length && !text.startsWith("\"\"\"", i)) { if (text[i] == '\n') line++; i++ }
                        i += 3; continue
                    }
                    i++
                    while (i < text.length && text[i] != c) {
                        if (text[i] == '\\') i++
                        else if (text[i] == '\n' && c != '`') break   // unterminated: stop at end of line
                        if (i < text.length && text[i] == '\n') line++
                        i++
                    }
                }
                c in "([{" -> stack += c to line
                c in ")]}" -> {
                    val top = stack.lastOrNull()
                    if (top == null) return listOf(Problem(line, "Unexpected '$c'"))
                    if (top.first != pairs[c]) return listOf(Problem(line, "'$c' does not match '${top.first}' opened on line ${top.second}"))
                    stack.removeAt(stack.lastIndex)
                }
            }
            i++
        }
        return stack.lastOrNull()?.let { listOf(Problem(it.second, "'${it.first}' is never closed")) } ?: emptyList()
    }
}
