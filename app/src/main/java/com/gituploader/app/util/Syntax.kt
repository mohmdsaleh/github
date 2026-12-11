package com.gituploader.app.util

enum class Tok { KEYWORD, LITERAL, STRING, COMMENT, NUMBER, TYPE, FUNCTION, ANNOTATION, TAG, ATTR, PROPERTY, HEADING, EMPHASIS, LINK }

class Span(val start: Int, val end: Int, val tok: Tok)

enum class Family { C_LIKE, PYTHON_LIKE, JSON, XML, MARKDOWN, YAML, CSS, CONFIG, SQL, PLAIN }

class LangDef(
    val id: String,
    val label: String,
    val family: Family,
    val keywords: Set<String> = emptySet(),
    val literals: Set<String> = setOf("true", "false", "null"),
    val lineComments: List<String> = emptyList(),
    val blockComment: Pair<String, String>? = null,
    val quotes: String = "\"'",
    val tripleQuotes: Boolean = false,
    val annotations: Boolean = false,
    val ignoreCase: Boolean = false
)

/** Lightweight, dependency-free tokenizer used for code colouring. */
object Syntax {

    private fun kw(s: String): Set<String> = s.trim().split(Regex("\\s+")).toSet()

    private val cFamilyComments = listOf("//")
    private val cBlock = "/*" to "*/"

    private val kotlin = LangDef("kotlin", "Kotlin", Family.C_LIKE,
        kw("as break class continue do else for fun if in interface is object package return super this throw try typealias typeof val var when while by catch constructor delegate dynamic field file finally get import init param property receiver set setparam value where abstract actual annotation companion const crossinline data enum expect external final infix inline inner internal lateinit noinline open operator out override private protected public reified sealed suspend tailrec vararg"),
        kw("true false null"), cFamilyComments, cBlock, "\"'", true, true)
    private val java = LangDef("java", "Java", Family.C_LIKE,
        kw("abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for goto if implements import instanceof int interface long native new package private protected public return short static strictfp super switch synchronized this throw throws transient try void volatile while var record sealed permits yield"),
        kw("true false null"), cFamilyComments, cBlock, "\"'", true, true)
    private val js = LangDef("javascript", "JavaScript", Family.C_LIKE,
        kw("async await break case catch class const continue debugger default delete do else export extends finally for function if import in instanceof let new of return static super switch this throw try typeof var void while with yield get set from as"),
        kw("true false null undefined NaN Infinity"), cFamilyComments, cBlock, "\"'`")
    private val ts = LangDef("typescript", "TypeScript", Family.C_LIKE,
        js.keywords + kw("interface type enum implements namespace declare abstract readonly private public protected keyof infer is satisfies unknown never any number string boolean object"),
        js.literals, cFamilyComments, cBlock, "\"'`", annotations = true)
    private val python = LangDef("python", "Python", Family.PYTHON_LIKE,
        kw("and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield match case"),
        kw("True False None"), listOf("#"), null, "\"'", true, true)
    private val c = LangDef("c", "C/C++", Family.C_LIKE,
        kw("auto break case char const continue default do double else enum extern float for goto if inline int long register restrict return short signed sizeof static struct switch typedef union unsigned void volatile while class namespace template typename public private protected virtual override new delete this using try catch throw operator bool nullptr constexpr noexcept final explicit friend mutable"),
        kw("true false NULL nullptr"), cFamilyComments, cBlock, "\"'")
    private val csharp = LangDef("csharp", "C#", Family.C_LIKE,
        kw("abstract as base bool break byte case catch char checked class const continue decimal default delegate do double else enum event explicit extern finally fixed float for foreach goto if implicit in int interface internal is lock long namespace new object operator out override params private protected public readonly ref return sbyte sealed short sizeof stackalloc static string struct switch this throw try typeof uint ulong unchecked unsafe ushort using virtual void volatile while var async await record init get set"),
        kw("true false null"), cFamilyComments, cBlock, "\"'", annotations = false)
    private val go = LangDef("go", "Go", Family.C_LIKE,
        kw("break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var"),
        kw("true false nil iota"), cFamilyComments, cBlock, "\"'`")
    private val rust = LangDef("rust", "Rust", Family.C_LIKE,
        kw("as async await break const continue crate dyn else enum extern fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait type unsafe use where while"),
        kw("true false None Some Ok Err"), cFamilyComments, cBlock, "\"")
    private val swift = LangDef("swift", "Swift", Family.C_LIKE,
        kw("associatedtype class deinit enum extension fileprivate func import init inout internal let open operator private protocol public rethrows static struct subscript typealias var break case continue default defer do else fallthrough for guard if in repeat return switch where while as catch is super self throw throws try async await actor"),
        kw("true false nil"), cFamilyComments, cBlock, "\"", true, true)
    private val php = LangDef("php", "PHP", Family.C_LIKE,
        kw("abstract and array as break callable case catch class clone const continue declare default do echo else elseif empty enddeclare endfor endforeach endif endswitch endwhile extends final finally fn for foreach function global goto if implements include include_once instanceof insteadof interface isset list match namespace new or print private protected public require require_once return static switch throw trait try unset use var while xor yield"),
        kw("true false null TRUE FALSE NULL"), listOf("//", "#"), cBlock, "\"'")
    private val dart = LangDef("dart", "Dart", Family.C_LIKE,
        kw("abstract as assert async await break case catch class const continue covariant default deferred do dynamic else enum export extends extension external factory final finally for Function get hide if implements import in interface is late library mixin new on operator part required rethrow return set show static super switch sync this throw try typedef var void while with yield"),
        kw("true false null"), cFamilyComments, cBlock, "\"'", true, true)
    private val ruby = LangDef("ruby", "Ruby", Family.PYTHON_LIKE,
        kw("alias and begin break case class def defined do else elsif end ensure for if in module next not or redo rescue retry return self super then undef unless until when while yield require include extend attr_accessor attr_reader attr_writer"),
        kw("true false nil"), listOf("#"), null, "\"'")
    private val shell = LangDef("shell", "Shell", Family.PYTHON_LIKE,
        kw("if then else elif fi for while until do done case esac in function select time return exit export local readonly declare set unset source alias echo cd eval exec trap shift"),
        kw("true false"), listOf("#"), null, "\"'`")
    private val sql = LangDef("sql", "SQL", Family.SQL,
        kw("select from where and or not insert into values update set delete create table alter drop index view join inner left right outer full on group by order having limit offset as distinct union all case when then else end null is in exists between like primary key foreign references constraint default unique check begin commit rollback"),
        kw("true false null"), listOf("--"), cBlock, "\"'", ignoreCase = true)
    private val groovy = LangDef("groovy", "Gradle/Groovy", Family.C_LIKE,
        kw("as assert break case catch class continue def default do else enum extends finally for if implements import in instanceof interface new package return super switch this throw throws trait try while plugins dependencies repositories android apply implementation api"),
        kw("true false null"), cFamilyComments, cBlock, "\"'", true)
    private val scala = LangDef("scala", "Scala", Family.C_LIKE,
        kw("abstract case catch class def do else extends final finally for forSome if implicit import lazy match new object override package private protected return sealed super this throw trait try type val var while with yield given using enum"),
        kw("true false null"), cFamilyComments, cBlock, "\"'", true, true)
    private val lua = LangDef("lua", "Lua", Family.PYTHON_LIKE,
        kw("and break do else elseif end for function goto if in local not or repeat return then until while"),
        kw("true false nil"), listOf("--"), null, "\"'")

    private val json = LangDef("json", "JSON", Family.JSON, quotes = "\"")
    private val xml = LangDef("xml", "XML/HTML", Family.XML)
    private val markdown = LangDef("markdown", "Markdown", Family.MARKDOWN)
    private val yaml = LangDef("yaml", "YAML", Family.YAML, literals = kw("true false null yes no on off True False"), lineComments = listOf("#"), quotes = "\"'")
    private val css = LangDef("css", "CSS", Family.CSS, lineComments = listOf("//"), blockComment = cBlock, quotes = "\"'")
    private val config = LangDef("config", "Config", Family.CONFIG, literals = kw("true false null yes no on off"), lineComments = listOf("#", ";"), quotes = "\"'")
    val plain = LangDef("plain", "Plain text", Family.PLAIN)

    private val byExt: Map<String, LangDef> = buildMap {
        fun reg(l: LangDef, vararg exts: String) { exts.forEach { put(it, l) } }
        reg(kotlin, "kt", "kts"); reg(java, "java"); reg(js, "js", "jsx", "mjs", "cjs"); reg(ts, "ts", "tsx")
        reg(python, "py", "pyw", "pyi"); reg(c, "c", "h", "cpp", "hpp", "cc", "cxx", "hh", "ino"); reg(csharp, "cs")
        reg(go, "go"); reg(rust, "rs"); reg(swift, "swift"); reg(php, "php"); reg(dart, "dart"); reg(ruby, "rb", "rake", "gemspec")
        reg(shell, "sh", "bash", "zsh", "bat", "cmd"); reg(sql, "sql"); reg(groovy, "gradle", "groovy"); reg(scala, "scala", "sc")
        reg(lua, "lua"); reg(json, "json", "jsonc", "json5", "webmanifest", "map"); reg(xml, "xml", "html", "htm", "svg", "xhtml", "plist", "vue", "xaml", "iml", "csproj", "fxml", "storyboard")
        reg(markdown, "md", "markdown", "mdx"); reg(yaml, "yml", "yaml"); reg(css, "css", "scss", "less", "sass")
        reg(config, "toml", "ini", "properties", "conf", "cfg", "env", "gitignore", "gitattributes", "editorconfig", "dockerignore", "lock")
    }
    private val byName = mapOf(
        "dockerfile" to shell, "makefile" to shell, "gemfile" to ruby, "rakefile" to ruby, "jenkinsfile" to groovy,
        "cmakelists.txt" to config, "license" to markdown, "readme" to markdown, "gradlew" to shell
    )

    fun languageFor(fileName: String): LangDef {
        val lower = fileName.substringAfterLast('/').lowercase()
        byName[lower]?.let { return it }
        if (lower.startsWith(".")) {
            val rest = lower.removePrefix(".")
            byExt[rest]?.let { return it }
            return if (rest.startsWith("env")) config else plain
        }
        val ext = lower.substringAfterLast('.', "")
        return byExt[ext] ?: plain
    }

    fun isMarkdown(fileName: String): Boolean = languageFor(fileName).id == "markdown"

    fun tokenize(text: String, lang: LangDef): List<Span> = when (lang.family) {
        Family.PLAIN -> emptyList()
        Family.XML -> tokenizeXml(text)
        Family.MARKDOWN -> tokenizeMarkdown(text)
        Family.YAML -> tokenizeYaml(text, lang)
        Family.CONFIG -> tokenizeConfig(text, lang)
        else -> tokenizeGeneric(text, lang)
    }

    // -------------------------------------------------------------------------------------------

    private fun isIdStart(ch: Char) = ch.isLetter() || ch == '_' || ch == '$'
    private fun isIdPart(ch: Char) = ch.isLetterOrDigit() || ch == '_' || ch == '$'

    private fun tokenizeGeneric(t: String, lang: LangDef): List<Span> {
        val out = ArrayList<Span>()
        val n = t.length
        var i = 0
        val fam = lang.family
        while (i < n) {
            val ch = t[i]
            // comments
            var handled = false
            for (lc in lang.lineComments) {
                if (t.startsWith(lc, i)) {
                    val e = t.indexOf('\n', i).let { if (it < 0) n else it }
                    out += Span(i, e, Tok.COMMENT); i = e; handled = true; break
                }
            }
            if (handled) continue
            val bc = lang.blockComment
            if (bc != null && t.startsWith(bc.first, i)) {
                val e = t.indexOf(bc.second, i + bc.first.length).let { if (it < 0) n else it + bc.second.length }
                out += Span(i, e, Tok.COMMENT); i = e; continue
            }
            if (ch in lang.quotes) {
                val start = i
                if (lang.tripleQuotes && t.startsWith("$ch$ch$ch", i)) {
                    val close = "$ch$ch$ch"
                    val e = t.indexOf(close, i + 3).let { if (it < 0) n else it + 3 }
                    out += Span(start, e, Tok.STRING); i = e; continue
                }
                var j = i + 1
                val multiline = ch == '`'
                while (j < n) {
                    val c = t[j]
                    if (c == '\\' && j + 1 < n) { j += 2; continue }
                    if (c == ch) { j++; break }
                    if (c == '\n' && !multiline) break
                    j++
                }
                // JSON property keys
                var tok = Tok.STRING
                if (fam == Family.JSON) {
                    var k = j
                    while (k < n && (t[k] == ' ' || t[k] == '\t')) k++
                    if (k < n && t[k] == ':') tok = Tok.PROPERTY
                }
                out += Span(start, j, tok); i = j; continue
            }
            if (ch.isDigit() || (ch == '.' && i + 1 < n && t[i + 1].isDigit() && (i == 0 || !isIdPart(t[i - 1])))) {
                if (i > 0 && isIdPart(t[i - 1])) { i++; continue }
                var j = i + 1
                while (j < n && (t[j].isLetterOrDigit() || t[j] == '_' || (t[j] == '.' && j + 1 < n && t[j + 1].isDigit()))) j++
                out += Span(i, j, Tok.NUMBER); i = j; continue
            }
            if (ch == '#' && fam == Family.CSS) {
                var j = i + 1
                while (j < n && (t[j].isLetterOrDigit())) j++
                if (j - i in 4..9) { out += Span(i, j, Tok.NUMBER); i = j; continue }
            }
            if (ch == '@' && (lang.annotations || fam == Family.CSS) && i + 1 < n && isIdStart(t[i + 1])) {
                var j = i + 1
                while (j < n && (isIdPart(t[j]) || t[j] == '-')) j++
                out += Span(i, j, Tok.ANNOTATION); i = j; continue
            }
            if (isIdStart(ch) || (fam == Family.CSS && ch == '-' && i + 1 < n && isIdStart(t[i + 1]))) {
                var j = i + 1
                while (j < n && (isIdPart(t[j]) || (fam == Family.CSS && t[j] == '-'))) j++
                val word = t.substring(i, j)
                val key = if (lang.ignoreCase) word.lowercase() else word
                when {
                    key in lang.keywords -> out += Span(i, j, Tok.KEYWORD)
                    word in lang.literals || key in lang.literals -> out += Span(i, j, Tok.LITERAL)
                    fam == Family.CSS -> {
                        var k = j
                        while (k < n && (t[k] == ' ' || t[k] == '\t')) k++
                        if (k < n && t[k] == ':' && (k + 1 >= n || t[k + 1] != ':')) out += Span(i, j, Tok.PROPERTY)
                    }
                    else -> {
                        var k = j
                        while (k < n && (t[k] == ' ' || t[k] == '\t')) k++
                        if (k < n && t[k] == '(') out += Span(i, j, Tok.FUNCTION)
                        else if (word[0].isUpperCase() && word.length > 1 && word.any { it.isLowerCase() }) out += Span(i, j, Tok.TYPE)
                    }
                }
                i = j; continue
            }
            i++
        }
        return out
    }

    private fun tokenizeXml(t: String): List<Span> {
        val out = ArrayList<Span>()
        val n = t.length
        var i = 0
        while (i < n) {
            if (t.startsWith("<!--", i)) {
                val e = t.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                out += Span(i, e, Tok.COMMENT); i = e; continue
            }
            if (t[i] == '<' && i + 1 < n && (t[i + 1].isLetter() || t[i + 1] == '/' || t[i + 1] == '!' || t[i + 1] == '?')) {
                var j = i + 1
                if (t[j] == '/' || t[j] == '!' || t[j] == '?') j++
                while (j < n && (t[j].isLetterOrDigit() || t[j] in ":-_.")) j++
                out += Span(i, j, Tok.TAG)
                // attributes until '>'
                while (j < n && t[j] != '>') {
                    val c = t[j]
                    if (c == '"' || c == '\'') {
                        val e = t.indexOf(c, j + 1).let { if (it < 0) n else it + 1 }
                        out += Span(j, e, Tok.STRING); j = e
                    } else if (c.isLetter() || c == '_' || c == ':') {
                        var k = j
                        while (k < n && (t[k].isLetterOrDigit() || t[k] in ":-_.")) k++
                        out += Span(j, k, Tok.ATTR); j = k
                    } else j++
                }
                if (j < n) {
                    val start = if (j > 0 && t[j - 1] == '/') j - 1 else j
                    out += Span(start, j + 1, Tok.TAG); j++
                }
                i = j; continue
            }
            i++
        }
        return out
    }

    private fun tokenizeMarkdown(t: String): List<Span> {
        val out = ArrayList<Span>()
        var pos = 0
        var inFence = false
        while (pos <= t.length) {
            val eol = t.indexOf('\n', pos).let { if (it < 0) t.length else it }
            val line = t.substring(pos, eol)
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("```") || trimmed.startsWith("~~~") -> { out += Span(pos, eol, Tok.COMMENT); inFence = !inFence }
                inFence -> out += Span(pos, eol, Tok.STRING)
                trimmed.startsWith("#") -> out += Span(pos, eol, Tok.HEADING)
                trimmed.startsWith(">") -> out += Span(pos, eol, Tok.COMMENT)
                else -> {
                    var k = 0
                    while (k < line.length) {
                        val c = line[k]
                        if (c == '`') {
                            val e = line.indexOf('`', k + 1)
                            if (e > k) { out += Span(pos + k, pos + e + 1, Tok.STRING); k = e + 1; continue }
                        } else if ((c == '*' || c == '_') && k + 1 < line.length && line[k + 1] == c) {
                            val e = line.indexOf("$c$c", k + 2)
                            if (e > k + 1) { out += Span(pos + k, pos + e + 2, Tok.EMPHASIS); k = e + 2; continue }
                        } else if (c == '[') {
                            val m = Regex("\\[[^\\]]*]\\([^)]*\\)").matchAt(line, k)
                            if (m != null) { out += Span(pos + k, pos + k + m.value.length, Tok.LINK); k += m.value.length; continue }
                        }
                        k++
                    }
                    if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
                        val idx = line.length - trimmed.length
                        out += Span(pos + idx, pos + idx + 1, Tok.KEYWORD)
                    }
                }
            }
            pos = eol + 1
        }
        return out.sortedBy { it.start }
    }

    private val yamlKey = Regex("^(\\s*(?:-\\s+)?)([^\\s#:'\"][^:#]*?|\"[^\"]*\"|'[^']*')(\\s*:)(?=\\s|$)")

    private fun tokenizeYaml(t: String, lang: LangDef): List<Span> {
        val out = ArrayList<Span>()
        var pos = 0
        while (pos <= t.length) {
            val eol = t.indexOf('\n', pos).let { if (it < 0) t.length else it }
            val line = t.substring(pos, eol)
            var valueFrom = 0
            val m = yamlKey.find(line)
            if (m != null) {
                val ks = pos + m.groups[1]!!.range.last + 1
                out += Span(ks, pos + m.groups[2]!!.range.last + 1, Tok.PROPERTY)
                valueFrom = m.value.length
            }
            var k = valueFrom
            while (k < line.length) {
                val c = line[k]
                if (c == '#' && (k == 0 || line[k - 1] == ' ')) { out += Span(pos + k, eol, Tok.COMMENT); break }
                if (c == '"' || c == '\'') {
                    var e = k + 1
                    while (e < line.length && line[e] != c) { if (line[e] == '\\') e++; e++ }
                    e = minOf(e + 1, line.length)
                    out += Span(pos + k, pos + e, Tok.STRING); k = e; continue
                }
                if (isIdStart(c) || c.isDigit()) {
                    var e = k + 1
                    while (e < line.length && (isIdPart(line[e]) || line[e] == '.')) e++
                    val w = line.substring(k, e)
                    if (w in lang.literals) out += Span(pos + k, pos + e, Tok.LITERAL)
                    else if (w.first().isDigit() && w.all { it.isDigit() || it == '.' }) out += Span(pos + k, pos + e, Tok.NUMBER)
                    k = e; continue
                }
                if (c == '&' || c == '*' || c == '!') {
                    var e = k + 1
                    while (e < line.length && !line[e].isWhitespace()) e++
                    out += Span(pos + k, pos + e, Tok.ANNOTATION); k = e; continue
                }
                k++
            }
            pos = eol + 1
        }
        return out
    }

    private fun tokenizeConfig(t: String, lang: LangDef): List<Span> {
        val out = ArrayList<Span>()
        var pos = 0
        while (pos <= t.length) {
            val eol = t.indexOf('\n', pos).let { if (it < 0) t.length else it }
            val line = t.substring(pos, eol)
            val trimmed = line.trimStart()
            val lead = line.length - trimmed.length
            when {
                trimmed.startsWith("#") || trimmed.startsWith(";") -> out += Span(pos + lead, eol, Tok.COMMENT)
                trimmed.startsWith("[") -> out += Span(pos + lead, eol, Tok.TAG)
                else -> {
                    val eq = trimmed.indexOfFirst { it == '=' || it == ':' }
                    var from = 0
                    if (eq > 0 && trimmed.substring(0, eq).none { it == ' ' && false }) {
                        out += Span(pos + lead, pos + lead + eq, Tok.PROPERTY)
                        from = lead + eq + 1
                    }
                    var k = from
                    while (k < line.length) {
                        val c = line[k]
                        if (c == '"' || c == '\'') {
                            var e = k + 1
                            while (e < line.length && line[e] != c) { if (line[e] == '\\') e++; e++ }
                            e = minOf(e + 1, line.length)
                            out += Span(pos + k, pos + e, Tok.STRING); k = e; continue
                        }
                        if (c == '#' && k > 0 && line[k - 1] == ' ') { out += Span(pos + k, eol, Tok.COMMENT); break }
                        if (isIdStart(c) || c.isDigit()) {
                            var e = k + 1
                            while (e < line.length && (isIdPart(line[e]) || line[e] == '.')) e++
                            val w = line.substring(k, e)
                            if (w in lang.literals) out += Span(pos + k, pos + e, Tok.LITERAL)
                            else if (w.all { it.isDigit() || it == '.' }) out += Span(pos + k, pos + e, Tok.NUMBER)
                            k = e; continue
                        }
                        k++
                    }
                }
            }
            pos = eol + 1
        }
        return out
    }
}

/** Fuzzy "quick open" matching: query characters must appear in order. Higher score = better. */
object Fuzzy {
    fun score(query: String, path: String): Int? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 0
        val p = path.lowercase()
        val nameStart = p.lastIndexOf('/') + 1
        var qi = 0
        var score = 0
        var prev = -2
        for (i in p.indices) {
            if (qi < q.length && p[i] == q[qi]) {
                score += 1
                if (i == prev + 1) score += 4
                if (i == 0 || p[i - 1] == '/' || p[i - 1] == '_' || p[i - 1] == '-' || p[i - 1] == '.') score += 6
                if (i >= nameStart) score += 3
                prev = i
                qi++
            }
        }
        if (qi < q.length) return null
        if (p.substring(nameStart).startsWith(q)) score += 20
        if (p.substring(nameStart) == q) score += 30
        return score - path.length / 8
    }

    fun filter(query: String, paths: List<String>, limit: Int = 60): List<String> {
        if (query.isBlank()) return paths.take(limit)
        return paths.mapNotNull { p -> score(query, p)?.let { it to p } }
            .sortedWith(compareByDescending<Pair<Int, String>> { it.first }.thenBy { it.second.length })
            .take(limit).map { it.second }
    }
}
