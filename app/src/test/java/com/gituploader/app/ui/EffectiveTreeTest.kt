package com.gituploader.app.ui

import com.gituploader.app.ui.editor.PendingChanges
import com.gituploader.app.ui.editor.PendingDelete
import com.gituploader.app.ui.editor.PendingMove
import com.gituploader.app.ui.editor.effectiveTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectiveTreeTest {
    private val base = listOf(
        TreeFile("src", true), TreeFile("src/A.kt", false, 1, "s1"), TreeFile("src/B.kt", false, 2, "s2"),
        TreeFile("docs", true), TreeFile("docs/x.md", false, 3, "s3")
    )

    @Test fun deletesMovesAndAddsShapeTheWorkingTree() {
        val p = PendingChanges()
        p.deletes["docs/x.md"] = PendingDelete("s3")
        p.moves["lib/A.kt"] = PendingMove("src/A.kt", "s1", 1)
        p.adds["new/y.bin"] = ByteArray(4)
        val t = effectiveTree(base, p, emptyList())
        val files = t.entries.filter { !it.isDir }.map { it.path }.toSet()
        assertEquals(setOf("src/B.kt", "lib/A.kt", "new/y.bin"), files)
        assertFalse("empty folder disappears", t.entries.any { it.path == "docs" })
        assertTrue(t.entries.any { it.path == "lib" && it.isDir })
        assertEquals("R", t.status["lib/A.kt"]); assertEquals("A", t.status["new/y.bin"])
    }
}
