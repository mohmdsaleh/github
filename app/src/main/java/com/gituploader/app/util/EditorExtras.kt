package com.gituploader.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Auto-closing HTML/XML tags: typing the `>` of `<div` inserts `</div>` and keeps the caret in between. */
object TagOps {
    private val voidTags = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")

    /** [old] → [new] was a single typed character; returns the value with the closing tag added, or null. */
    fun autoClose(old: TextFieldValue, new: TextFieldValue): TextFieldValue? {
        val o = old.text; val n = new.text
        if (!old.selection.collapsed || !new.selection.collapsed) return null
        val oc = old.selection.start
        if (n.length != o.length + 1 || new.selection.start != oc + 1 || n[oc] != '>') return null
        val open = n.lastIndexOf('<', oc)
        if (open < 0 || n.substring(open, oc).contains('>') || n.substring(open, oc).contains('\n')) return null
        val inner = n.substring(open + 1, oc)
        if (inner.startsWith("/") || inner.startsWith("!") || inner.startsWith("?") || inner.endsWith("/")) return null
        val name = Regex("^[A-Za-z][\\w.:-]*").find(inner)?.value ?: return null
        if (name.lowercase() in voidTags) return null
        if (n.startsWith("</$name", oc + 1)) return null
        val closing = "</$name>"
        return TextFieldValue(n.substring(0, oc + 1) + closing + n.substring(oc + 1), TextRange(oc + 1))
    }
}

/** A small Emmet: `ul>li.item*3`, `div#app.box>h1+p`, `a[href=#]`-less basics. Returns null when the text is not an abbreviation. */
object Emmet {
    private class Node(val tag: String, val id: String?, val classes: List<String>, val count: Int, val children: MutableList<Node> = ArrayList())
    private val voidTags = setOf("br", "hr", "img", "input", "link", "meta")

    fun expand(abbrev: String, indent: String = "  "): String? {
        if (abbrev.isBlank() || abbrev.any { it.isWhitespace() }) return null
        val roots = parse(abbrev) ?: return null
        val sb = StringBuilder()
        roots.forEachIndexed { i, n -> render(n, 0, indent, sb); if (i < roots.lastIndex) sb.append('\n') }
        return sb.toString().trimEnd('\n')
    }

    private fun parse(s: String): List<Node>? {
        var i = 0
        fun item(): Node? {
            val m = Regex("^([A-Za-z][A-Za-z0-9-]*)?(#[\\w-]+)?((?:\\.[\\w-]+)*)(?:\\*(\\d{1,3}))?").find(s.substring(i)) ?: return null
            if (m.value.isEmpty()) return null
            i += m.value.length
            val tag = m.groupValues[1].ifEmpty { if (m.groupValues[2].isNotEmpty() || m.groupValues[3].isNotEmpty()) "div" else return null }
            return Node(tag, m.groupValues[2].removePrefix("#").ifEmpty { null }, m.groupValues[3].split('.').filter { it.isNotEmpty() }, m.groupValues[4].toIntOrNull() ?: 1)
        }
        fun sequence(): MutableList<Node>? {
            val list = ArrayList<Node>()
            while (true) {
                val n = item() ?: return null
                list += n
                if (i < s.length && s[i] == '>') { i++; n.children += sequence() ?: return null; return list }
                if (i < s.length && s[i] == '+') { i++; continue }
                return list
            }
        }
        val r = sequence() ?: return null
        return if (i == s.length) r else null
    }

    private fun render(n: Node, depth: Int, indent: String, sb: StringBuilder) {
        repeat(n.count) {
            val pad = indent.repeat(depth)
            val attrs = (n.id?.let { " id=\"$it\"" } ?: "") + (if (n.classes.isNotEmpty()) " class=\"${n.classes.joinToString(" ")}\"" else "")
            if (n.tag in voidTags) sb.append(pad).append("<${n.tag}$attrs>\n")
            else if (n.children.isEmpty()) sb.append(pad).append("<${n.tag}$attrs></${n.tag}>\n")
            else {
                sb.append(pad).append("<${n.tag}$attrs>\n")
                n.children.forEach { render(it, depth + 1, indent, sb) }
                sb.append(pad).append("</${n.tag}>\n")
            }
        }
    }

    /** Expands the abbreviation right before the caret (if the text before it looks like one). */
    fun tryExpand(v: TextFieldValue, indent: String): TextFieldValue? {
        if (!v.selection.collapsed) return null
        val pos = v.selection.start; val t = v.text
        var s = pos
        while (s > 0 && !t[s - 1].isWhitespace() && t[s - 1] != '<') s--
        if (s == pos) return null
        val abbr = t.substring(s, pos)
        if (!abbr.any { it in ">+.#*" } && abbr.lowercase() !in setOf("div", "ul", "ol", "li", "p", "span", "a", "section", "header", "footer", "nav", "main", "table", "tr", "td", "form", "button", "h1", "h2", "h3", "img", "input", "br")) return null
        val lineStart = t.lastIndexOf('\n', s - 1) + 1
        val lead = t.substring(lineStart, s).takeWhile { it == ' ' || it == '\t' }
        val out = (expand(abbr, indent) ?: return null).split('\n').mapIndexed { i, l -> if (i == 0) l else lead + l }.joinToString("\n")
        return TextFieldValue(t.substring(0, s) + out + t.substring(pos), TextRange(s + out.length))
    }
}

/** Hunks (groups of changed lines) between two texts, with side-by-side rows and per-hunk revert. */
object Hunks {
    data class Hunk(val oldStart: Int, val oldLines: List<String>, val newStart: Int, val newLines: List<String>)
    data class Row(val left: String?, val right: String?, val leftNo: Int?, val rightNo: Int?, val changed: Boolean)

    fun compute(old: String, new: String): List<Hunk> {
        val a = old.split('\n'); val b = new.split('\n')
        var p = 0
        while (p < a.size && p < b.size && a[p] == b[p]) p++
        var s = 0
        while (s < a.size - p && s < b.size - p && a[a.size - 1 - s] == b[b.size - 1 - s]) s++
        val am = a.subList(p, a.size - s); val bm = b.subList(p, b.size - s)
        if (am.isEmpty() && bm.isEmpty()) return emptyList()
        if (am.size.toLong() * bm.size > 1_000_000L) return listOf(Hunk(p, am, p, bm))
        val n = am.size; val m = bm.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) dp[i][j] = if (am[i] == bm[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        val hunks = ArrayList<Hunk>()
        var i = 0; var j = 0
        var oi = -1; var ni = -1
        val ol = ArrayList<String>(); val nl = ArrayList<String>()
        fun flush() { if (ol.isNotEmpty() || nl.isNotEmpty()) hunks += Hunk(p + oi, ol.toList(), p + ni, nl.toList()); ol.clear(); nl.clear(); oi = -1; ni = -1 }
        while (i < n || j < m) {
            when {
                i < n && j < m && am[i] == bm[j] -> { flush(); i++; j++ }
                j < m && (i >= n || dp[i][j + 1] >= dp[i + 1][j]) -> { if (oi < 0) { oi = i; ni = j }; nl += bm[j]; j++ }
                else -> { if (oi < 0) { oi = i; ni = j }; ol += am[i]; i++ }
            }
        }
        flush()
        return hunks
    }

    /** Puts the old lines of [hunk] back into [new]. */
    fun revert(new: String, hunk: Hunk): String {
        val lines = new.split('\n').toMutableList()
        repeat(hunk.newLines.size) { if (hunk.newStart < lines.size) lines.removeAt(hunk.newStart) }
        lines.addAll(hunk.newStart.coerceAtMost(lines.size), hunk.oldLines)
        return lines.joinToString("\n")
    }

    /** Pairs old and new lines of a hunk next to each other. */
    fun rows(h: Hunk): List<Row> {
        val k = maxOf(h.oldLines.size, h.newLines.size)
        return (0 until k).map { i ->
            Row(h.oldLines.getOrNull(i), h.newLines.getOrNull(i), if (i < h.oldLines.size) h.oldStart + i + 1 else null, if (i < h.newLines.size) h.newStart + i + 1 else null, true)
        }
    }
}
