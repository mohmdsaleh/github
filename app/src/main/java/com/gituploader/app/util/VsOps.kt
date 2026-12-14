package com.gituploader.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Whole-word occurrences, used for the highlight under the caret and "select next occurrence" (Ctrl+D). */
object Occurrences {
    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'

    /** Ranges of [word] as a whole word (start until end), at most [limit]. */
    fun wholeWord(text: String, word: String, limit: Int = 300): List<IntRange> {
        if (word.length < 2) return emptyList()
        val out = ArrayList<IntRange>()
        var i = text.indexOf(word)
        while (i >= 0 && out.size < limit) {
            val before = if (i > 0) text[i - 1] else ' '
            val after = if (i + word.length < text.length) text[i + word.length] else ' '
            if (!isWordChar(before) && !isWordChar(after)) out += i until i + word.length
            i = text.indexOf(word, i + word.length)
        }
        return out
    }

    /** Plain (not whole-word) occurrences of an arbitrary selected string. */
    fun exact(text: String, needle: String, limit: Int = 300): List<IntRange> {
        if (needle.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var i = text.indexOf(needle)
        while (i >= 0 && out.size < limit) { out += i until i + needle.length; i = text.indexOf(needle, i + needle.length) }
        return out
    }

    /** VS Code's Ctrl+D: first press selects the word under the caret, each next press the next match (wrapping). */
    fun selectNext(v: TextFieldValue): TextFieldValue {
        val t = v.text
        val sel = v.selection
        if (sel.collapsed) {
            var s = sel.start.coerceIn(0, t.length); var e = s
            while (s > 0 && isWordChar(t[s - 1])) s--
            while (e < t.length && isWordChar(t[e])) e++
            return if (e > s) v.copy(selection = TextRange(s, e)) else v
        }
        val needle = t.substring(sel.min, sel.max)
        val next = t.indexOf(needle, sel.max).takeIf { it >= 0 } ?: t.indexOf(needle).takeIf { it >= 0 && it != sel.min } ?: return v
        return v.copy(selection = TextRange(next, next + needle.length))
    }

    /** Replaces every occurrence of the selection (or the word under the caret) with [replacement]. Returns text and count. */
    fun replaceAll(v: TextFieldValue, replacement: String): Pair<String, Int> {
        val t = v.text; val sel = v.selection
        val ranges = if (!sel.collapsed) exact(t, t.substring(sel.min, sel.max), 10_000)
        else { val w = wordAt(t, sel.start); wholeWord(t, w, 10_000) }
        val sb = StringBuilder(); var last = 0
        for (r in ranges) { sb.append(t, last, r.first).append(replacement); last = r.last + 1 }
        sb.append(t, last, t.length)
        return sb.toString() to ranges.size
    }

    fun wordAt(t: String, caret: Int): String {
        var s = caret.coerceIn(0, t.length); var e = s
        while (s > 0 && isWordChar(t[s - 1])) s--
        while (e < t.length && isWordChar(t[e])) e++
        return t.substring(s, e)
    }
}

/** Case conversions for the selection. */
object CaseOps {
    private fun words(s: String): List<String> =
        s.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }

    fun upper(s: String) = s.uppercase()
    fun lower(s: String) = s.lowercase()
    fun title(s: String) = Regex("\\b\\p{L}").replace(s.lowercase()) { it.value.uppercase() }
    fun camel(s: String) = words(s).mapIndexed { i, w -> if (i == 0) w.lowercase() else w.lowercase().replaceFirstChar { it.uppercase() } }.joinToString("")
    fun pascal(s: String) = words(s).joinToString("") { it.lowercase().replaceFirstChar { c -> c.uppercase() } }
    fun snake(s: String) = words(s).joinToString("_") { it.lowercase() }
    fun kebab(s: String) = words(s).joinToString("-") { it.lowercase() }
    fun constant(s: String) = words(s).joinToString("_") { it.uppercase() }

    /** Applies [f] to the selection (or the word under the caret when nothing is selected). */
    fun applyToSelection(v: TextFieldValue, f: (String) -> String): TextFieldValue {
        val t = v.text; var s = v.selection.min; var e = v.selection.max
        if (v.selection.collapsed) { val w = Occurrences.wordAt(t, s); if (w.isEmpty()) return v; s = t.lastIndexOf(w, s).coerceAtLeast(0); e = s + w.length }
        val repl = f(t.substring(s, e))
        return TextFieldValue(t.substring(0, s) + repl + t.substring(e), TextRange(s, s + repl.length))
    }
}

/** Surround the selection with a bracket/quote pair, and a few line tools. */
object SurroundOps {
    private val pairs = mapOf('(' to ')', '[' to ']', '{' to '}', '<' to '>', '"' to '"', '\'' to '\'', '`' to '`')
    fun surround(v: TextFieldValue, open: Char): TextFieldValue {
        val close = pairs[open] ?: return v
        val t = v.text; val s = v.selection.min; val e = v.selection.max
        if (s == e) return v
        return TextFieldValue(t.substring(0, s) + open + t.substring(s, e) + close + t.substring(e), TextRange(s + 1, e + 1))
    }
    /** Removes a surrounding pair if the selection (or the text just outside it) is wrapped by one. */
    fun unsurround(v: TextFieldValue): TextFieldValue {
        val t = v.text; var s = v.selection.min; var e = v.selection.max
        if (e - s >= 2 && pairs[t[s]] == t[e - 1]) return TextFieldValue(t.substring(0, s) + t.substring(s + 1, e - 1) + t.substring(e), TextRange(s, e - 2))
        if (s > 0 && e < t.length && pairs[t[s - 1]] == t[e]) return TextFieldValue(t.substring(0, s - 1) + t.substring(s, e) + t.substring(e + 1), TextRange(s - 1, e - 1))
        return v
    }

    /** Ctrl+J: joins the line with the next one (or all selected lines) with a single space. */
    fun joinLines(v: TextFieldValue): TextFieldValue {
        val t = v.text
        val startLine = t.lastIndexOf('\n', v.selection.min - 1) + 1
        var endLine = t.indexOf('\n', v.selection.max).let { if (it < 0) t.length else it }
        if (v.selection.collapsed || !t.substring(startLine, endLine).contains('\n')) {
            if (endLine >= t.length) return v
            endLine = t.indexOf('\n', endLine + 1).let { if (it < 0) t.length else it }
        }
        val joined = t.substring(startLine, endLine).split('\n').mapIndexed { i, l -> if (i == 0) l.trimEnd() else l.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        return TextFieldValue(t.substring(0, startLine) + joined + t.substring(endLine), TextRange(startLine + joined.length))
    }
}

/** "class User › fun greet" for the caret's line, from the outline. */
object Breadcrumbs {
    data class Crumb(val name: String, val kind: String, val line: Int)
    fun at(text: String, langId: String, line: Int): List<Crumb> {
        val stack = ArrayList<Symbol>()
        for (sym in Outline.symbols(text, langId)) {
            if (sym.line - 1 > line) break
            while (stack.isNotEmpty() && stack.last().depth >= sym.depth) stack.removeAt(stack.lastIndex)
            stack += sym
        }
        return stack.map { Crumb(it.name, it.kind, it.line) }
    }
}

/** Colours bracket pairs by nesting depth like VS Code's bracket pair colorization. */
object BracketColors {
    class Bracket(val index: Int, val depth: Int)
    /** [skip] = ranges (strings, comments) in which brackets must be ignored. Unmatched closers get depth -1. */
    fun compute(text: String, skip: List<IntRange>, limit: Int = 60_000): List<Bracket> {
        if (text.length > limit) return emptyList()
        val out = ArrayList<Bracket>()
        val stack = ArrayList<Char>()
        var si = 0
        val sorted = skip.sortedBy { it.first }
        val close = mapOf(')' to '(', ']' to '[', '}' to '{')
        for (i in text.indices) {
            while (si < sorted.size && sorted[si].last < i) si++
            if (si < sorted.size && i in sorted[si]) continue
            val c = text[i]
            if (c == '(' || c == '[' || c == '{') { out += Bracket(i, stack.size); stack += c }
            else if (c in close) {
                if (stack.isNotEmpty() && stack.last() == close[c]) { stack.removeAt(stack.lastIndex); out += Bracket(i, stack.size) }
                else out += Bracket(i, -1)
            }
        }
        return out
    }
}

object IndentGuess {
    /** Indentation width used by the file: the smallest positive indent among the first lines (tabs count as 1 level). */
    fun detect(text: String, default: Int): Int {
        var best = Int.MAX_VALUE
        var seen = 0
        for (line in text.lineSequence()) {
            if (++seen > 400) break
            if (line.isBlank()) continue
            if (line[0] == '\t') return 1
            val n = line.takeWhile { it == ' ' }.length
            if (n in 1 until best) best = n
        }
        return if (best == Int.MAX_VALUE) default else best.coerceIn(2, 8)
    }
}
