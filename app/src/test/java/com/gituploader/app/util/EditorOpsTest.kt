package com.gituploader.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class EditorOpsTest {
    private fun v(t: String, s: Int, e: Int = s) = TextFieldValue(t, TextRange(s, e))

    @Test fun enterKeepsIndentAndAddsBlockIndent() {
        val old = v("fun a() {", 9)
        val r = EditorOps.afterEdit(old, v("fun a() {\n", 10), 4, true)
        assertEquals("fun a() {\n    ", r.text)
        assertEquals(14, r.selection.start)
    }

    @Test fun enterBetweenBracesSplitsBlock() {
        val r = EditorOps.afterEdit(v("{}", 1), v("{\n}", 2), 2, true)
        assertEquals("{\n  \n}", r.text)
        assertEquals(4, r.selection.start)
    }

    @Test fun autoPairAndTypeOver() {
        val r = EditorOps.afterEdit(v("", 0), v("(", 1), 4, true)
        assertEquals("()", r.text); assertEquals(1, r.selection.start)
        val over = EditorOps.afterEdit(v("()", 1), v("())", 2), 4, true)
        assertEquals("()", over.text); assertEquals(2, over.selection.start)
    }

    @Test fun quoteNotPairedAfterLetter() {
        val r = EditorOps.afterEdit(v("it", 2), v("it'", 3), 4, true)
        assertEquals("it'", r.text)
    }

    @Test fun backspaceRemovesEmptyPair() {
        val r = EditorOps.afterEdit(v("()", 1), v(")", 0), 4, true)
        assertEquals("", r.text)
    }

    @Test fun lineCommands() {
        assertEquals("a\nb\nb", EditorOps.duplicateLine(v("a\nb", 3)).text)
        assertEquals("a", EditorOps.deleteLine(v("a\nb", 3)).text)
        assertEquals("b\na", EditorOps.moveLine(v("a\nb", 0), up = false).text)
        assertEquals("b\na", EditorOps.moveLine(v("a\nb", 2), up = true).text)
    }

    @Test fun commentToggleIsReversible() {
        val c = EditorOps.toggleComment(v("  a\n  b", 0, 7), "//")
        assertEquals("  // a\n  // b", c.text)
        assertEquals("  a\n  b", EditorOps.toggleComment(c, "//").text)
    }

    @Test fun indentOutdentAndLineOffsets() {
        assertEquals("    a\n    b", EditorOps.indentLines(v("a\nb", 0, 3), "    ", false).text)
        assertEquals("a\nb", EditorOps.indentLines(v("    a\n    b", 0, 11), "    ", true).text)
        assertEquals(2, EditorOps.offsetOfLine("a\nb\nc", 2))
        assertEquals(3, EditorOps.lineOfOffset("a\nb\nc", 4))
    }
}

class GitHashTest {
    @org.junit.Test fun matchesGitBlobIds() {
        // `printf 'hello\n' | git hash-object --stdin`
        org.junit.Assert.assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", GitHash.blobSha("hello\n"))
        // empty blob
        org.junit.Assert.assertEquals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391", GitHash.blobSha(""))
    }
}
