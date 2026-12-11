package com.gituploader.app

import androidx.compose.ui.text.TextRange
import com.gituploader.app.util.EditorOps
import org.junit.Assert.*
import org.junit.Test

class FormatOpsTest {
    @Test fun sortWholeText() = assertEquals("a\nb\nc", EditorOps.sortLines("c\na\nb", TextRange(0)))
    @Test fun sortSelectionOnly() = assertEquals("z\na\nb\nc\nx", EditorOps.sortLines("z\nc\nb\na\nx", TextRange(2, 7)))
    @Test fun sortDescendingUnique() = assertEquals("b\na", EditorOps.sortLines("a\nb\na", TextRange(0), descending = true, unique = true))
    @Test fun finalNewline() { assertEquals("x\n", EditorOps.ensureFinalNewline("x")); assertEquals("x\n", EditorOps.ensureFinalNewline("x\n")); assertEquals("", EditorOps.ensureFinalNewline("")) }
    @Test fun tabs() = assertEquals("  a", EditorOps.tabsToSpaces("\ta", 2))
    @Test fun previewable() { assertTrue(EditorOps.isWebPreviewable("a/B.HTML")); assertFalse(EditorOps.isWebPreviewable("a.md")) }
}
