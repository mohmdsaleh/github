package com.gituploader.app.ui.editor

import androidx.compose.ui.text.TextRange
import com.gituploader.app.util.BlockOps
import com.gituploader.app.util.Folding
import com.gituploader.app.util.Syntax

/** Structural editing commands shared by the symbol bar, the menu, the gutter and hardware shortcuts. */
object EditorActions {
    private fun lang(doc: TabDoc) = Syntax.languageFor(doc.path).id
    private fun record(doc: TabDoc, change: () -> Unit) { doc.pushHistory(); change(); doc.pushHistory() }

    fun toggleShift(doc: TabDoc) {
        doc.shiftMode = !doc.shiftMode
        if (doc.shiftMode) doc.anchor = doc.tfv.selection.start
    }

    /** Moves the caret; in shift mode the selection grows from the anchor instead. */
    fun setCaret(doc: TabDoc, offset: Int) {
        val o = offset.coerceIn(0, doc.tfv.text.length)
        doc.tfv = doc.tfv.copy(selection = if (doc.shiftMode) TextRange(doc.anchor.coerceIn(0, doc.tfv.text.length), o) else TextRange(o))
    }

    /** Selects line [line] (0-based); in shift mode everything from the anchor's line to it. */
    fun selectLineAt(doc: TabDoc, line: Int) {
        val text = doc.tfv.text
        val target = BlockOps.linesRange(text, line, line)
        doc.tfv = doc.tfv.copy(selection = if (doc.shiftMode) {
            val a = BlockOps.lineOfOffset(text, doc.anchor)
            val anchorRange = BlockOps.linesRange(text, a, a)
            if (target.min < anchorRange.min) TextRange(target.min, anchorRange.max) else TextRange(anchorRange.min, target.max)
        } else target)
    }

    fun selectLine(doc: TabDoc) { doc.tfv = BlockOps.selectLine(doc.tfv) }

    fun selectBlock(doc: TabDoc): Boolean {
        val r = BlockOps.selectBlock(doc.tfv, lang(doc)) ?: return false
        doc.tfv = r; return true
    }

    fun expandSelection(doc: TabDoc) { doc.tfv = BlockOps.expandSelection(doc.tfv, lang(doc)) }

    fun deleteBlock(doc: TabDoc): Boolean {
        if (doc.readOnly) return false
        val r = BlockOps.deleteBlock(doc.tfv, lang(doc)) ?: return false
        record(doc) { doc.tfv = r }
        return true
    }

    fun deleteLine(doc: TabDoc) {
        if (doc.readOnly) return
        val t = doc.tfv.text
        val l = BlockOps.lineOfOffset(t, doc.tfv.selection.min)
        val last = BlockOps.lineOfOffset(t, (doc.tfv.selection.max - if (doc.tfv.selection.collapsed) 0 else 1).coerceAtLeast(0))
        record(doc) { doc.tfv = BlockOps.deleteLines(doc.tfv, l, last) }
    }

    /** Folds or unfolds the block at the caret. */
    fun toggleFold(doc: TabDoc): Boolean {
        val t = doc.tfv.text
        val line = BlockOps.lineOfOffset(t, doc.tfv.selection.min)
        val start = BlockOps.foldLineAt(t, lang(doc), line) ?: return false
        doc.folds = if (start in doc.folds) doc.folds - start else doc.folds + start
        // keep the caret on the visible header line
        if (start !in doc.folds) return true
        val hdr = BlockOps.linesRange(t, start, start)
        doc.tfv = doc.tfv.copy(selection = TextRange(hdr.max))
        return true
    }

    fun foldAll(doc: TabDoc) { doc.folds = Folding.regions(doc.tfv.text, lang(doc)).map { it.startLine }.toSet() }
    fun unfoldAll(doc: TabDoc) { doc.folds = emptySet() }
}
