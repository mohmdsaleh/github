package com.gituploader.app.util

/** "Go to definition" by pattern: finds where an identifier is declared. */
object Definitions {
    data class Hit(val path: String, val line: Int)   // 0-based line

    fun wordAt(text: String, caret: Int): String {
        var s = caret.coerceIn(0, text.length); var e = s
        while (s > 0 && (text[s - 1].isLetterOrDigit() || text[s - 1] == '_' || text[s - 1] == '$')) s--
        while (e < text.length && (text[e].isLetterOrDigit() || text[e] == '_' || text[e] == '$')) e++
        return text.substring(s, e)
    }

    private fun patterns(name: String): List<Regex> {
        val n = Regex.escape(name)
        val mods = "(?:(?:public|private|protected|internal|open|abstract|final|static|override|suspend|inline|data|sealed|enum|annotation|export|default|async|const|lateinit|operator|infix|tailrec|external|actual|expect)\\s+)*"
        return listOf(
            Regex("^\\s*$mods(?:fun|function|def|func|fn|sub)\\s+(?:<[^>]*>\\s*)?(?:[\\w.<>?]+\\.)?$n\\b"),
            Regex("^\\s*$mods(?:class|interface|object|trait|struct|enum|type|typealias|protocol|record|module|namespace)\\s+$n\\b"),
            Regex("^\\s*$mods(?:val|var|let|const|final)\\s+$n\\b"),
            Regex("^\\s*$mods(?:[\\w<>?\\[\\],.]+)\\s+$n\\s*\\([^;]*\\)\\s*(?:\\{|\\bthrows\\b|$)"),   // Java/C-like method
            Regex("^\\s*$n\\s*=\\s*(?:lambda|function|\\()"),
            Regex("^\\s*(?:export\\s+)?$n\\s*:\\s*function")
        )
    }

    fun inText(name: String, text: String, path: String): List<Hit> {
        if (name.isEmpty() || !(name[0].isLetter() || name[0] == '_' || name[0] == '$')) return emptyList()
        val ps = patterns(name)
        val out = ArrayList<Hit>()
        text.split('\n').forEachIndexed { i, l -> if (l.length < 400 && ps.any { it.containsMatchIn(l) }) out += Hit(path, i) }
        return out
    }

    /** Current file first, then the other files; stops after [limit] hits. */
    fun find(name: String, currentPath: String, files: Sequence<Pair<String, String>>, limit: Int = 20): List<Hit> {
        val out = ArrayList<Hit>()
        for ((p, t) in files) {
            out += inText(name, t, p)
            if (out.size >= limit) break
        }
        return out.sortedBy { if (it.path == currentPath) 0 else 1 }.take(limit)
    }

    data class Usage(val path: String, val line: Int, val text: String)   // 0-based line

    /** Whole-word occurrences of [name] (comments and strings included; it is a text search, not type-aware). */
    fun usages(name: String, files: Sequence<Pair<String, String>>, limit: Int = 200): List<Usage> {
        if (name.isEmpty()) return emptyList()
        val re = Regex("(?<![\\w$])" + Regex.escape(name) + "(?![\\w$])")
        val out = ArrayList<Usage>()
        for ((p, t) in files) {
            t.split('\n').forEachIndexed { i, l -> if (out.size < limit && l.length < 1000 && re.containsMatchIn(l)) out += Usage(p, i, l.trim().take(160)) }
            if (out.size >= limit) break
        }
        return out
    }

    /** Result of renaming [name] to [newName] in [text] (whole words only) plus how many places changed. */
    fun rename(text: String, name: String, newName: String): Pair<String, Int> {
        val re = Regex("(?<![\\w$])" + Regex.escape(name) + "(?![\\w$])")
        var n = 0
        val out = re.replace(text) { n++; newName }
        return out to n
    }

    fun isIdentifier(s: String) = s.isNotEmpty() && (s[0].isLetter() || s[0] == '_' || s[0] == '$') && s.all { it.isLetterOrDigit() || it == '_' || it == '$' }
}
