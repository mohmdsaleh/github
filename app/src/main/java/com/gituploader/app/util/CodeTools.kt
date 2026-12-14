package com.gituploader.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

data class Symbol(val name: String, val kind: String, val line: Int, val depth: Int)

/** "Go to symbol": a regex outline of classes, functions and headings. */
object Outline {
    private val kt = Regex("^(\\s*)(?:(?:public|private|protected|internal|open|abstract|override|suspend|inline|data|sealed|enum|annotation|companion|tailrec|operator|infix|external|actual|expect|const|lateinit)\\s+)*(class|interface|object|fun|typealias)\\s+(?:<[^>]+>\\s*)?([\\w.]+)")
    private val java = Regex("^(\\s*)(?:(?:public|private|protected|static|final|abstract|sealed|strictfp)\\s+)*(class|interface|enum|record)\\s+(\\w+)")
    private val javaMethod = Regex("^(\\s*)(?:(?:public|private|protected|static|final|abstract|synchronized|native|default)\\s+)+[\\w<>\\[\\],.?\\s]+?\\s+(\\w+)\\s*\\([^;{]*\\)\\s*(?:throws [\\w., ]+)?\\s*\\{?\\s*$")
    private val js = Regex("^(\\s*)(?:export\\s+)?(?:default\\s+)?(?:async\\s+)?(function\\*?|class)\\s+(\\w+)")
    private val jsArrow = Regex("^(\\s*)(?:export\\s+)?(?:const|let|var)\\s+(\\w+)\\s*=\\s*(?:async\\s*)?(?:\\([^)]*\\)|\\w+)\\s*=>")
    private val py = Regex("^(\\s*)(class|def|async def)\\s+(\\w+)")
    private val go = Regex("^(func)\\s+(?:\\([^)]*\\)\\s*)?(\\w+)")
    private val goType = Regex("^(type)\\s+(\\w+)\\s+(struct|interface)")
    private val rust = Regex("^(\\s*)(?:pub(?:\\([^)]*\\))?\\s+)?(?:async\\s+)?(?:unsafe\\s+)?(fn|struct|enum|trait|impl|mod)\\s+(\\w+)")
    private val c = Regex("^(\\s*)(?:(?:static|inline|virtual|extern|const|unsigned|signed|struct|class)\\s+)*([\\w:<>*&]+[\\s*&]+)(\\w+)\\s*\\([^;]*\\)\\s*(?:const)?\\s*(?:\\{\\s*)?$")
    private val cClass = Regex("^(\\s*)(?:public\\s+|private\\s+|internal\\s+|static\\s+|abstract\\s+|sealed\\s+|partial\\s+)*(class|struct|namespace|interface|enum)\\s+(\\w+)")
    private val heading = Regex("^(#{1,6})\\s+(.+?)\\s*#*$")
    private val yamlTop = Regex("^([A-Za-z_][\\w.-]*):")
    private val sql = Regex("^\\s*create\\s+(?:or\\s+replace\\s+)?(table|view|function|procedure|index)\\s+(?:if not exists\\s+)?([\\w.\"]+)", RegexOption.IGNORE_CASE)
    private val sh = Regex("^\\s*(?:function\\s+)?(\\w+)\\s*\\(\\)\\s*\\{?")

    fun symbols(text: String, langId: String): List<Symbol> {
        val out = ArrayList<Symbol>()
        var inFence = false
        text.split('\n').forEachIndexed { i, raw ->
            val line = raw.removeSuffix("\r")
            val n = i + 1
            fun add(name: String, kind: String, indent: String = "") { out += Symbol(name, kind, n, (indent.replace("\t", "    ").length / 4).coerceAtMost(4)) }
            when (langId) {
                "kotlin" -> kt.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                "java", "scala", "groovy", "dart", "php" -> (java.find(line) ?: cClass.find(line))?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                    ?: javaMethod.find(line)?.let { if (!line.trimStart().startsWith("return") && !line.trimStart().startsWith("new ")) add(it.groupValues[2], "method", it.groupValues[1]) }
                "javascript", "typescript" -> (js.find(line))?.let { add(it.groupValues[3], it.groupValues[2].trimEnd('*'), it.groupValues[1]) }
                    ?: jsArrow.find(line)?.let { add(it.groupValues[2], "function", it.groupValues[1]) }
                "python", "ruby" -> py.find(line)?.let { add(it.groupValues[3], it.groupValues[2].removePrefix("async "), it.groupValues[1]) }
                "go" -> go.find(line)?.let { add(it.groupValues[2], "func") } ?: goType.find(line)?.let { add(it.groupValues[2], it.groupValues[3]) }
                "rust" -> rust.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                "c", "csharp" -> cClass.find(line)?.let { add(it.groupValues[3], it.groupValues[2], it.groupValues[1]) }
                    ?: c.find(line)?.let { if (it.groupValues[3] !in setOf("if", "for", "while", "switch", "return")) add(it.groupValues[3], "func", it.groupValues[1]) }
                "markdown" -> {
                    if (line.trimStart().startsWith("```")) inFence = !inFence
                    if (!inFence) heading.find(line)?.let { add(it.groupValues[2], "h" + it.groupValues[1].length, "") .also { _ -> out[out.lastIndex] = out.last().copy(depth = it.groupValues[1].length - 1) } }
                }
                "yaml" -> yamlTop.find(line)?.let { add(it.groupValues[1], "key") }
                "sql" -> sql.find(line)?.let { add(it.groupValues[2], it.groupValues[1].lowercase()) }
                "shell" -> sh.find(line)?.let { add(it.groupValues[1], "function") }
            }
        }
        return out
    }
}

data class Snippet(val trigger: String, val title: String, val body: String)

/** Tab-expandable code templates. `$0` marks where the caret ends up. */
object Snippets {
    private fun s(t: String, title: String, b: String) = Snippet(t, title, b)
    private val generic = listOf(
        s("date", "Today's date", "\$0"),
        s("todo", "TODO comment", "TODO: \$0"),
    )
    private val byLang: Map<String, List<Snippet>> = mapOf(
        "kotlin" to listOf(
            s("main", "main function", "fun main() {\n    \$0\n}"),
            s("fun", "function", "fun \$0() {\n    \n}"),
            s("class", "class", "class \$0 {\n    \n}"),
            s("data", "data class", "data class \$0(val )"),
            s("if", "if", "if (\$0) {\n    \n}"),
            s("ifelse", "if / else", "if (\$0) {\n    \n} else {\n    \n}"),
            s("for", "for loop", "for (i in 0 until \$0) {\n    \n}"),
            s("when", "when", "when (\$0) {\n    else -> {}\n}"),
            s("try", "try / catch", "try {\n    \$0\n} catch (e: Exception) {\n    \n}"),
            s("log", "println", "println(\$0)"),
            s("comp", "companion object", "companion object {\n    \$0\n}")
        ),
        "java" to listOf(
            s("main", "main method", "public static void main(String[] args) {\n    \$0\n}"),
            s("sout", "System.out.println", "System.out.println(\$0);"),
            s("class", "class", "public class \$0 {\n    \n}"),
            s("for", "for loop", "for (int i = 0; i < \$0; i++) {\n    \n}"),
            s("try", "try / catch", "try {\n    \$0\n} catch (Exception e) {\n    e.printStackTrace();\n}"),
            s("if", "if", "if (\$0) {\n    \n}")
        ),
        "javascript" to listOf(
            s("log", "console.log", "console.log(\$0);"),
            s("fn", "function", "function \$0() {\n  \n}"),
            s("afn", "arrow function", "const \$0 = () => {\n  \n};"),
            s("class", "class", "class \$0 {\n  constructor() {\n    \n  }\n}"),
            s("forof", "for…of", "for (const item of \$0) {\n  \n}"),
            s("try", "try / catch", "try {\n  \$0\n} catch (err) {\n  console.error(err);\n}"),
            s("imp", "import", "import \$0 from '';")
        ),
        "python" to listOf(
            s("main", "main guard", "if __name__ == \"__main__\":\n    \$0"),
            s("def", "function", "def \$0():\n    pass"),
            s("class", "class", "class \$0:\n    def __init__(self):\n        pass"),
            s("for", "for loop", "for i in range(\$0):\n    pass"),
            s("try", "try / except", "try:\n    \$0\nexcept Exception as e:\n    print(e)"),
            s("with", "with open", "with open(\$0) as f:\n    pass"),
            s("if", "if", "if \$0:\n    pass")
        ),
        "go" to listOf(
            s("main", "main", "package main\n\nfunc main() {\n\t\$0\n}"),
            s("func", "function", "func \$0() {\n\t\n}"),
            s("iferr", "if err != nil", "if err != nil {\n\treturn \$0err\n}")
        ),
        "rust" to listOf(
            s("main", "main", "fn main() {\n    \$0\n}"),
            s("fn", "function", "fn \$0() {\n    \n}"),
            s("test", "test", "#[test]\nfn \$0() {\n    \n}")
        ),
        "c" to listOf(
            s("main", "main", "int main(int argc, char **argv) {\n    \$0\n    return 0;\n}"),
            s("for", "for loop", "for (int i = 0; i < \$0; i++) {\n    \n}")
        ),
        "xml" to listOf(
            s("html5", "HTML5 page", "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n  <meta charset=\"utf-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n  <title>\$0</title>\n</head>\n<body>\n  \n</body>\n</html>"),
            s("link", "stylesheet link", "<link rel=\"stylesheet\" href=\"\$0\">"),
            s("script", "script tag", "<script src=\"\$0\"></script>")
        ),
        "shell" to listOf(
            s("sh", "bash header", "#!/usr/bin/env bash\nset -euo pipefail\n\n\$0"),
            s("if", "if", "if [ \$0 ]; then\n  \nfi"),
            s("for", "for loop", "for f in \$0; do\n  \ndone")
        ),
        "markdown" to listOf(
            s("table", "table", "| \$0 | |\n|---|---|\n| | |"),
            s("code", "code block", "```\n\$0\n```"),
            s("link", "link", "[\$0](https://)"),
            s("task", "task list", "- [ ] \$0")
        ),
        "yaml" to listOf(
            s("ghw", "GitHub Actions workflow", "name: \$0CI\non:\n  push:\n    branches: [ main ]\n  workflow_dispatch:\njobs:\n  build:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v5\n      - run: echo hello"),
            s("step", "workflow step", "- name: \$0\n  run: ")
        ),
        "json" to listOf(s("obj", "object", "{\n  \"\$0\": \"\"\n}"))
    )

    fun forLanguage(langId: String): List<Snippet> = (byLang[if (langId == "typescript") "javascript" else langId] ?: emptyList()) + generic

    fun insertAt(v: TextFieldValue, body: String, tabSize: Int, replaceFrom: Int = v.selection.min): TextFieldValue {
        val text = v.text
        val lineStart = text.lastIndexOf('\n', replaceFrom - 1) + 1
        val indent = text.substring(lineStart, replaceFrom).takeWhile { it == ' ' || it == '\t' }
        var b = body.replace("\$0", "\u0000").replace("\t", " ".repeat(tabSize))
        if (b.contains("TODAY")) b = b
        val withIndent = b.split('\n').mapIndexed { i, l -> if (i == 0) l else indent + l }.joinToString("\n")
        val caret = withIndent.indexOf('\u0000').let { if (it < 0) withIndent.length else it }
        val clean = withIndent.replace("\u0000", "")
        val end = v.selection.max
        return TextFieldValue(text.substring(0, replaceFrom) + clean + text.substring(end), TextRange(replaceFrom + caret))
    }

    /** If the word before the caret is a snippet trigger, returns the expanded text. */
    fun tryExpand(v: TextFieldValue, langId: String, tabSize: Int): TextFieldValue? {
        if (!v.selection.collapsed) return null
        val pos = v.selection.start
        val text = v.text
        var s = pos
        while (s > 0 && (text[s - 1].isLetterOrDigit() || text[s - 1] == '_')) s--
        if (s == pos) return null
        val word = text.substring(s, pos)
        val snip = forLanguage(langId).firstOrNull { it.trigger == word } ?: return null
        if (snip.trigger == "date") {
            val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            return TextFieldValue(text.substring(0, s) + d + text.substring(pos), TextRange(s + d.length))
        }
        return insertAt(TextFieldValue(text, TextRange(s, pos)), snip.body, tabSize, s)
    }
}

/** Word completion from the current file + language keywords. */
object Completion {
    fun prefixAt(text: String, caret: Int): String {
        var s = caret.coerceIn(0, text.length)
        val end = s
        while (s > 0 && (text[s - 1].isLetterOrDigit() || text[s - 1] == '_')) s--
        return text.substring(s, end)
    }

    fun suggest(text: String, caret: Int, lang: LangDef, limit: Int = 8): List<String> {
        val prefix = prefixAt(text, caret)
        if (prefix.length < 2 || text.length > 300_000) return emptyList()
        val counts = HashMap<String, Int>()
        Regex("[A-Za-z_][A-Za-z0-9_]{2,}").findAll(text).forEach { m ->
            if (m.range.last + 1 != caret || m.value != prefix) counts.merge(m.value, 1, Int::plus)
        }
        lang.keywords.forEach { counts.merge(it, 1, Int::plus) }
        return counts.entries
            .filter { it.key.startsWith(prefix, ignoreCase = true) && it.key != prefix }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.key.startsWith(prefix) }.thenByDescending { it.value }.thenBy { it.key.length })
            .take(limit).map { it.key }
    }

    fun apply(v: TextFieldValue, word: String): TextFieldValue {
        val caret = v.selection.start
        val prefix = prefixAt(v.text, caret)
        val start = caret - prefix.length
        return TextFieldValue(v.text.substring(0, start) + word + v.text.substring(caret), TextRange(start + word.length))
    }
}

/** Matching bracket for the caret position (ignores strings/comments; good enough for highlighting). */
object Brackets {
    private const val OPEN = "([{"
    private const val CLOSE = ")]}"

    fun match(text: String, caret: Int, limit: Int = 60_000): Pair<Int, Int>? {
        if (text.length > 300_000) return null
        for (pos in intArrayOf(caret - 1, caret)) {
            if (pos !in text.indices) continue
            val ch = text[pos]
            val o = OPEN.indexOf(ch)
            if (o >= 0) {
                var depth = 0
                var i = pos
                val end = minOf(text.length, pos + limit)
                while (i < end) {
                    val c = text[i]
                    if (c == OPEN[o]) depth++ else if (c == CLOSE[o]) { depth--; if (depth == 0) return pos to i }
                    i++
                }
                return null
            }
            val cl = CLOSE.indexOf(ch)
            if (cl >= 0) {
                var depth = 0
                var i = pos
                val start = maxOf(0, pos - limit)
                while (i >= start) {
                    val c = text[i]
                    if (c == CLOSE[cl]) depth++ else if (c == OPEN[cl]) { depth--; if (depth == 0) return i to pos }
                    i--
                }
                return null
            }
        }
        return null
    }
}

/** Foldable blocks (braces or indentation) and the offset mapping needed to hide them in a text field. */
object Folding {
    data class Region(val startLine: Int, val lastHiddenLine: Int, val endLine: Int = lastHiddenLine)   // 0-based lines; hides startLine+1..lastHiddenLine; endLine = last line of the whole block (closing brace)

    fun regions(text: String, langId: String): List<Region> {
        if (text.length > 400_000) return emptyList()
        val lines = text.split('\n')
        val out = ArrayList<Region>()
        val indentBased = langId in setOf("python", "yaml", "markdown", "config", "plain", "ruby", "shell") && langId != "shell"
        if (indentBased) {
            fun indent(l: String) = l.takeWhile { it == ' ' || it == '\t' }.length
            for (i in lines.indices) {
                if (lines[i].isBlank()) continue
                var last = -1
                val ind = indent(lines[i])
                var j = i + 1
                while (j < lines.size) {
                    if (lines[j].isNotBlank() && indent(lines[j]) <= ind) break
                    if (lines[j].isNotBlank()) last = j
                    j++
                }
                if (last > i) out += Region(i, last)
            }
        } else {
            val stack = ArrayDeque<Int>()
            for (i in lines.indices) {
                var inStr = false
                var q = ' '
                var k = 0
                val l = lines[i]
                while (k < l.length) {
                    val c = l[k]
                    if (inStr) { if (c == '\\') k++ else if (c == q) inStr = false }
                    else if (c == '"' || c == '\'' ) { inStr = true; q = c }
                    else if (c == '/' && k + 1 < l.length && l[k + 1] == '/') break
                    else if (c == '{' || c == '[' || (c == '(' && false)) stack.addLast(i)
                    else if (c == '}' || c == ']') {
                        val s = stack.removeLastOrNull()
                        if (s != null && i - 1 > s) out += Region(s, i - 1, i)
                    }
                    k++
                }
            }
        }
        return out.distinctBy { it.startLine }.sortedBy { it.startLine }
    }

    class Hidden(val start: Int, val end: Int)

    const val ELLIPSIS = " …"

    /** Character ranges hidden by the folded regions (outermost only). */
    fun hiddenRanges(text: String, regions: List<Region>, folded: Set<Int>): List<Hidden> {
        if (folded.isEmpty()) return emptyList()
        val lineEnds = ArrayList<Int>()
        var idx = text.indexOf('\n')
        while (idx >= 0) { lineEnds += idx; idx = text.indexOf('\n', idx + 1) }
        lineEnds += text.length
        val out = ArrayList<Hidden>()
        var coveredUntil = -1
        for (r in regions) {
            if (r.startLine !in folded || r.startLine <= coveredUntil || r.lastHiddenLine >= lineEnds.size) continue
            out += Hidden(lineEnds[r.startLine], lineEnds[r.lastHiddenLine])
            coveredUntil = r.lastHiddenLine
        }
        return out
    }

    fun toTransformed(offset: Int, hidden: List<Hidden>): Int {
        var shift = 0
        for (h in hidden) {
            when {
                offset <= h.start -> return offset - shift
                offset < h.end -> return h.start - shift + ELLIPSIS.length.coerceAtMost(offset - h.start)
                else -> shift += (h.end - h.start) - ELLIPSIS.length
            }
        }
        return offset - shift
    }

    fun toOriginal(transformed: Int, hidden: List<Hidden>): Int {
        var shift = 0
        for (h in hidden) {
            val ts = h.start - shift
            when {
                transformed <= ts -> return transformed + shift
                transformed < ts + ELLIPSIS.length -> return h.start
                else -> shift += (h.end - h.start) - ELLIPSIS.length
            }
        }
        return transformed + shift
    }

    fun transformedText(text: String, hidden: List<Hidden>): String {
        if (hidden.isEmpty()) return text
        val sb = StringBuilder()
        var pos = 0
        for (h in hidden) { sb.append(text, pos, h.start).append(ELLIPSIS); pos = h.end }
        sb.append(text, pos, text.length)
        return sb.toString()
    }
}

/** Quick sanity checks for GitHub Actions workflow files (no YAML library needed). */
object WorkflowLint {
    fun check(text: String): List<String> {
        val out = ArrayList<String>()
        val lines = text.split('\n')
        lines.forEachIndexed { i, l ->
            if (l.startsWith("\t") || Regex("^ *\t").containsMatchIn(l)) out += "Line ${i + 1}: YAML must be indented with spaces, not tabs."
        }
        val top = lines.filter { Regex("^[A-Za-z_'\"][^ ]*:").containsMatchIn(it) }.map { it.substringBefore(':').trim('"', '\'') }
        if ("on" !in top && "true" !in top) out += "Missing the top-level `on:` trigger."
        if ("jobs" !in top) out += "Missing the top-level `jobs:` section."
        val jobsIdx = lines.indexOfFirst { it.startsWith("jobs:") }
        if (jobsIdx >= 0) {
            val jobNames = ArrayList<Pair<String, Int>>()
            for (i in jobsIdx + 1 until lines.size) {
                val l = lines[i]
                if (l.isNotBlank() && !l.startsWith(" ") && !l.startsWith("#")) break
                Regex("^  ([A-Za-z_][\\w-]*):\\s*$").find(l)?.let { jobNames += it.groupValues[1] to i }
            }
            jobNames.forEachIndexed { k, (name, start) ->
                val end = jobNames.getOrNull(k + 1)?.second ?: lines.size
                val body = lines.subList(start, end).joinToString("\n")
                val reusable = Regex("^\\s{4}uses:", RegexOption.MULTILINE).containsMatchIn(body)
                if (!reusable && !body.contains("runs-on:")) out += "Job `$name` has no `runs-on:`."
                if (!reusable && !body.contains("steps:")) out += "Job `$name` has no `steps:`."
            }
            if (jobNames.isEmpty()) out += "`jobs:` has no jobs."
        }
        Regex("uses:\\s*([\\w.-]+/[\\w.-]+(?:/[\\w./-]+)?)(?:@(\\S+))?").findAll(text).forEach { m ->
            val action = m.groupValues[1]
            val ref = m.groupValues[2]
            if (ref.isEmpty() && !action.startsWith("./")) out += "`$action` has no version (use `$action@v1`-style refs)."
            if (action == "actions/checkout" && ref in setOf("v1", "v2", "v3", "v4")) out += "`actions/checkout@$ref` is outdated; use v5."
            if (action == "actions/setup-java" && ref in setOf("v1", "v2", "v3", "v4")) out += "`actions/setup-java@$ref` is outdated; use v5."
        }
        return out
    }
}
