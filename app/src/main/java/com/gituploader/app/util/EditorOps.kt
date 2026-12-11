package com.gituploader.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Pure text-editing helpers (auto-indent, auto-pairs, line commands) used by the code editor. */
object EditorOps {

    private val pairs = mapOf('(' to ')', '[' to ']', '{' to '}', '"' to '"', '\'' to '\'', '`' to '`')
    private val closers = setOf(')', ']', '}', '"', '\'', '`')

    /** Inspects a user edit and returns the value to actually apply (indent, pairs, skip-over). */
    fun afterEdit(old: TextFieldValue, new: TextFieldValue, tabSize: Int, autoPair: Boolean, lineComment: Boolean = true): TextFieldValue {
        val o = old.text
        val n = new.text
        if (!old.selection.collapsed || !new.selection.collapsed) return new
        val oc = old.selection.start
        val nc = new.selection.start

        // Single character typed at the caret
        if (n.length == o.length + 1 && nc == oc + 1 && n.substring(0, oc) == o.substring(0, oc)) {
            val typed = n[oc]
            val next = o.getOrNull(oc)
            if (typed == '\n') return newline(o, oc, tabSize)
            if (autoPair) {
                if (typed in closers && next == typed && (typed !in "\"'`" || true)) {
                    return TextFieldValue(o, TextRange(oc + 1)) // type-over the closing char
                }
                val close = pairs[typed]
                if (close != null) {
                    val prev = o.getOrNull(oc - 1)
                    val quote = typed == '"' || typed == '\'' || typed == '`'
                    val nextOk = next == null || next.isWhitespace() || next in closers || next in ",;:"
                    val prevOk = !quote || prev == null || !(prev.isLetterOrDigit() || prev == '\\')
                    if (nextOk && prevOk) {
                        return TextFieldValue(o.substring(0, oc) + typed + close + o.substring(oc), TextRange(oc + 1))
                    }
                }
            }
        }
        // Backspace between an empty pair removes both characters
        if (autoPair && n.length == o.length - 1 && nc == oc - 1 && n == o.removeRange(oc - 1, oc)) {
            val deleted = o[oc - 1]
            val next = o.getOrNull(oc)
            if (pairs[deleted] != null && pairs[deleted] == next) {
                return TextFieldValue(o.removeRange(oc - 1, oc + 1), TextRange(oc - 1))
            }
        }
        return new
    }

    private fun newline(o: String, oc: Int, tabSize: Int): TextFieldValue {
        val lineStart = o.lastIndexOf('\n', oc - 1) + 1
        val line = o.substring(lineStart, oc)
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val unit = " ".repeat(tabSize)
        val before = line.trimEnd().lastOrNull()
        val next = o.getOrNull(oc)
        val extra = if (before == '{' || before == '(' || before == '[' || before == ':') unit else ""
        val closesPair = (before == '{' && next == '}') || (before == '(' && next == ')') || (before == '[' && next == ']')
        return if (closesPair) {
            val mid = "\n$indent$unit"
            val result = o.substring(0, oc) + mid + "\n" + indent + o.substring(oc)
            TextFieldValue(result, TextRange(oc + mid.length))
        } else {
            val ins = "\n$indent$extra"
            TextFieldValue(o.substring(0, oc) + ins + o.substring(oc), TextRange(oc + ins.length))
        }
    }

    private fun lineRange(t: String, sel: TextRange): Pair<Int, Int> {
        val s = t.lastIndexOf('\n', sel.min - 1) + 1
        var base = sel.max
        if (sel.max > sel.min && sel.max > 0 && t[sel.max - 1] == '\n') base = sel.max - 1
        val e = t.indexOf('\n', base).let { if (it < 0) t.length else it }
        return s to e
    }

    fun insert(v: TextFieldValue, text: String, cursorBack: Int = 0): TextFieldValue {
        val s = v.selection.min
        val e = v.selection.max
        val nt = v.text.substring(0, s) + text + v.text.substring(e)
        return TextFieldValue(nt, TextRange(s + text.length - cursorBack))
    }

    fun tab(v: TextFieldValue, tabSize: Int, outdent: Boolean): TextFieldValue {
        val unit = " ".repeat(tabSize)
        if (v.selection.collapsed && !outdent) return insert(v, unit)
        return indentLines(v, unit, outdent)
    }

    fun indentLines(v: TextFieldValue, unit: String, outdent: Boolean): TextFieldValue {
        val t = v.text
        val (s, e) = lineRange(t, v.selection)
        val block = t.substring(s, e).split('\n').joinToString("\n") { line ->
            if (!outdent) (if (line.isEmpty()) line else unit + line)
            else when {
                line.startsWith(unit) -> line.removePrefix(unit)
                line.startsWith("\t") -> line.removePrefix("\t")
                else -> line.trimStart(' ').let { stripped -> if (line.length - stripped.length >= 1) line.drop(minOf(unit.length, line.length - stripped.length)) else line }
            }
        }
        return TextFieldValue(t.substring(0, s) + block + t.substring(e), TextRange(s, s + block.length))
    }

    fun duplicateLine(v: TextFieldValue): TextFieldValue {
        val t = v.text
        val (s, e) = lineRange(t, v.selection)
        val block = t.substring(s, e)
        val shift = block.length + 1
        return TextFieldValue(
            t.substring(0, e) + "\n" + block + t.substring(e),
            TextRange(v.selection.start + shift, v.selection.end + shift)
        )
    }

    fun deleteLine(v: TextFieldValue): TextFieldValue {
        val t = v.text
        val (s, e) = lineRange(t, v.selection)
        return when {
            e < t.length -> TextFieldValue(t.removeRange(s, e + 1), TextRange(s))
            s > 0 -> TextFieldValue(t.removeRange(s - 1, e), TextRange(s - 1))
            else -> TextFieldValue("", TextRange(0))
        }
    }

    fun moveLine(v: TextFieldValue, up: Boolean): TextFieldValue {
        val t = v.text
        val (s, e) = lineRange(t, v.selection)
        val block = t.substring(s, e)
        if (up) {
            if (s == 0) return v
            val ps = t.lastIndexOf('\n', s - 2) + 1
            val prev = t.substring(ps, s - 1)
            val shift = -(prev.length + 1)
            return TextFieldValue(
                t.substring(0, ps) + block + "\n" + prev + t.substring(e),
                TextRange(v.selection.start + shift, v.selection.end + shift)
            )
        }
        if (e >= t.length) return v
        val ne = t.indexOf('\n', e + 1).let { if (it < 0) t.length else it }
        val next = t.substring(e + 1, ne)
        val shift = next.length + 1
        return TextFieldValue(
            t.substring(0, s) + next + "\n" + block + t.substring(ne),
            TextRange(v.selection.start + shift, v.selection.end + shift)
        )
    }

    fun toggleComment(v: TextFieldValue, prefix: String): TextFieldValue {
        if (prefix.isEmpty()) return v
        val t = v.text
        val (s, e) = lineRange(t, v.selection)
        val lines = t.substring(s, e).split('\n')
        val nonBlank = lines.filter { it.isNotBlank() }
        val allCommented = nonBlank.isNotEmpty() && nonBlank.all { it.trimStart().startsWith(prefix) }
        val minIndent = nonBlank.minOfOrNull { l -> l.length - l.trimStart().length } ?: 0
        val out = lines.joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                allCommented -> {
                    val idx = line.indexOf(prefix)
                    val after = idx + prefix.length
                    line.removeRange(idx, if (line.getOrNull(after) == ' ') after + 1 else after)
                }
                else -> line.substring(0, minIndent) + prefix + " " + line.substring(minIndent)
            }
        }
        return TextFieldValue(t.substring(0, s) + out + t.substring(e), TextRange(s, s + out.length))
    }

    /** Character offset of the start of 1-based [line] (clamped). */
    fun offsetOfLine(text: String, line: Int): Int {
        var off = 0
        var l = 1
        while (l < line) {
            val i = text.indexOf('\n', off)
            if (i < 0) return text.length
            off = i + 1
            l++
        }
        return off
    }

    fun lineOfOffset(text: String, offset: Int): Int {
        var l = 1
        val end = offset.coerceIn(0, text.length)
        for (i in 0 until end) if (text[i] == '\n') l++
        return l
    }

    /** Sorts the lines of the selection (or the whole text when nothing is selected). */
    fun sortLines(text: String, selection: TextRange, descending: Boolean = false, unique: Boolean = false): String {
        val whole = selection.collapsed
        val start = if (whole) 0 else text.lastIndexOf('\n', selection.min - 1) + 1
        val endRaw = if (whole) text.length else text.indexOf('\n', selection.max).let { if (it < 0) text.length else it }
        val block = text.substring(start, endRaw)
        var lines = block.split("\n")
        lines = if (descending) lines.sortedDescending() else lines.sorted()
        if (unique) lines = lines.distinct()
        return text.substring(0, start) + lines.joinToString("\n") + text.substring(endRaw)
    }

    fun ensureFinalNewline(text: String): String = if (text.isEmpty() || text.endsWith("\n")) text else text + "\n"

    fun tabsToSpaces(text: String, tabSize: Int): String = text.replace("\t", " ".repeat(tabSize))

    /** True when the file can be rendered by the in-app HTML/SVG previewer. */
    fun isWebPreviewable(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in setOf("html", "htm", "svg")
}
