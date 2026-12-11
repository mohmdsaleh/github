package com.gituploader.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** A whole code block (function, class, if, …) as 0-based inclusive line numbers. */
data class Block(val startLine: Int, val endLine: Int)

/** VS Code-style structural editing: find, select, delete and fold the block around the caret. */
object BlockOps {
    fun blocks(text: String, langId: String): List<Block> = fromRegions(text, Folding.regions(text, langId))

    fun fromRegions(text: String, regions: List<Folding.Region>): List<Block> {
        val lines by lazy(LazyThreadSafetyMode.NONE) { text.split('\n') }
        return regions.map { Block(headerLine(lines, it.startLine), it.endLine) }
    }

    /** An Allman-style "{" alone on its line belongs to the line above (the function header). */
    private fun headerLine(lines: List<String>, startLine: Int): Int {
        if (startLine == 0) return startLine
        if (lines.getOrNull(startLine)?.trim() != "{") return startLine
        var l = startLine - 1
        while (l > 0 && lines[l].isBlank()) l--
        return l
    }

    /**
     * The block the caret refers to: the innermost block that starts or ends on the caret's line
     * (caret on a function header), otherwise the innermost block containing that line.
     */
    fun blockAt(text: String, langId: String, line: Int): Block? {
        val all = blocks(text, langId)
        all.filter { it.startLine == line || it.endLine == line }.minByOrNull { it.endLine - it.startLine }?.let { return it }
        return all.filter { line in it.startLine..it.endLine }.minByOrNull { it.endLine - it.startLine }
    }

    /** The smallest block that strictly contains the lines [first]..[last]. */
    fun parentOf(text: String, langId: String, first: Int, last: Int): Block? =
        blocks(text, langId).filter { it.startLine <= first && it.endLine >= last && (it.startLine < first || it.endLine > last) }
            .minByOrNull { it.endLine - it.startLine }

    private fun lineStarts(text: String): IntArray {
        val out = ArrayList<Int>(); out += 0
        var i = text.indexOf('\n')
        while (i >= 0) { out += i + 1; i = text.indexOf('\n', i + 1) }
        return out.toIntArray()
    }

    fun lineOfOffset(text: String, offset: Int): Int {
        var l = 0
        for (i in 0 until offset.coerceIn(0, text.length)) if (text[i] == '\n') l++
        return l
    }

    /** Offsets covering whole lines [first]..[last], without the trailing newline. */
    fun linesRange(text: String, first: Int, last: Int): TextRange {
        val starts = lineStarts(text)
        val a = starts[first.coerceIn(0, starts.lastIndex)]
        val lastL = last.coerceIn(0, starts.lastIndex)
        val b = if (lastL == starts.lastIndex) text.length else starts[lastL + 1] - 1
        return TextRange(a, b)
    }

    fun selectLine(v: TextFieldValue): TextFieldValue {
        val first = lineOfOffset(v.text, v.selection.min)
        val last = lineOfOffset(v.text, if (v.selection.collapsed) v.selection.max else (v.selection.max - 1).coerceAtLeast(v.selection.min))
        return v.copy(selection = linesRange(v.text, first, last))
    }

    /** Select the block around the caret; pressing again grows to the enclosing block, then the whole file. */
    fun selectBlock(v: TextFieldValue, langId: String): TextFieldValue? {
        val text = v.text
        val first = lineOfOffset(text, v.selection.min)
        val last = lineOfOffset(text, if (v.selection.collapsed) v.selection.max else (v.selection.max - 1).coerceAtLeast(v.selection.min))
        val currentIsBlock = !v.selection.collapsed && v.selection == linesRange(text, first, last)
        val target = if (currentIsBlock) parentOf(text, langId, first, last) else blockAt(text, langId, first)
        if (target == null) {
            return if (currentIsBlock) v.copy(selection = TextRange(0, text.length)) else null
        }
        return v.copy(selection = linesRange(text, target.startLine, target.endLine))
    }

    /** word → line → block → enclosing block … → whole file. */
    fun expandSelection(v: TextFieldValue, langId: String): TextFieldValue {
        val text = v.text
        val sel = v.selection
        if (sel.collapsed) {
            var a = sel.start; var b = sel.start
            while (a > 0 && (text[a - 1].isLetterOrDigit() || text[a - 1] == '_')) a--
            while (b < text.length && (text[b].isLetterOrDigit() || text[b] == '_')) b++
            if (a != b) return v.copy(selection = TextRange(a, b))
            return selectLine(v)
        }
        val first = lineOfOffset(text, sel.min)
        val last = lineOfOffset(text, (sel.max - 1).coerceAtLeast(sel.min))
        val lineSel = linesRange(text, first, last)
        if (sel.min >= lineSel.min && sel.max <= lineSel.max && sel != lineSel) return v.copy(selection = lineSel)
        selectBlock(v, langId)?.let { if (it.selection != sel) return it }
        return v.copy(selection = TextRange(0, text.length))
    }

    /** Deletes the whole block around the caret (header to closing brace) including its line break. */
    fun deleteBlock(v: TextFieldValue, langId: String): TextFieldValue? {
        val text = v.text
        val b = blockAt(text, langId, lineOfOffset(text, v.selection.min)) ?: return null
        return deleteLines(v, b.startLine, b.endLine)
    }

    fun deleteLines(v: TextFieldValue, first: Int, last: Int): TextFieldValue {
        val text = v.text
        val r = linesRange(text, first, last)
        var a = r.min; var b = r.max
        if (b < text.length) b++ else if (a > 0) a-- // take one line break so no blank line is left behind
        val out = text.removeRange(a, b)
        return TextFieldValue(out, TextRange(a.coerceAtMost(out.length)))
    }

    /** The line whose fold should toggle for the caret: header of the block at the caret. */
    fun foldLineAt(text: String, langId: String, caretLine: Int): Int? {
        val b = blockAt(text, langId, caretLine) ?: return null
        // folds are keyed by the region's own start line (the "{" line)
        val regions = Folding.regions(text, langId)
        val all = fromRegions(text, regions)
        return regions.indices.firstOrNull { all[it] == b }?.let { regions[it].startLine }
    }
}
