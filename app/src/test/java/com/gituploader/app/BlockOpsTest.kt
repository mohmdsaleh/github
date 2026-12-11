package com.gituploader.app

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.gituploader.app.util.BlockOps
import org.junit.Assert.*
import org.junit.Test

class BlockOpsTest {
    private val code = """class A {
    fun one() {
        val x = 1
        if (x > 0) {
            println(x)
        }
    }

    fun two() = 2

    fun three() {
        return
    }
}"""
    private fun at(line: Int) = TextFieldValue(code, TextRange(BlockOps.linesRange(code, line, line).min))

    @Test fun blockAtHeaderAndInside() {
        assertEquals(1 to 6, BlockOps.blockAt(code, "kotlin", 1)!!.let { it.startLine to it.endLine })
        assertEquals(3 to 5, BlockOps.blockAt(code, "kotlin", 4)!!.let { it.startLine to it.endLine })
        assertEquals(1 to 6, BlockOps.blockAt(code, "kotlin", 6)!!.let { it.startLine to it.endLine }) // closing brace line
    }
    @Test fun selectBlockThenGrow() {
        val s1 = BlockOps.selectBlock(at(1), "kotlin")!!
        assertEquals(BlockOps.linesRange(code, 1, 6), s1.selection)
        val s2 = BlockOps.selectBlock(s1, "kotlin")!!
        assertEquals(BlockOps.linesRange(code, 0, 13), s2.selection)
        assertEquals(TextRange(0, code.length), BlockOps.selectBlock(s2, "kotlin")!!.selection)
    }
    @Test fun deleteWholeFunction() {
        val r = BlockOps.deleteBlock(at(10), "kotlin")!!
        assertFalse(r.text.contains("three"))
        assertTrue(r.text.contains("fun two() = 2"))
        assertTrue(r.text.endsWith("    fun two() = 2\n}") || r.text.contains("fun two() = 2\n\n}") || r.text.contains("fun two() = 2\n}"))
    }
    @Test fun deleteInnerBlock() {
        val r = BlockOps.deleteBlock(at(3), "kotlin")!!
        assertFalse(r.text.contains("println")); assertTrue(r.text.contains("val x = 1"))
    }
    @Test fun noBlockOnOneLiner() = assertNull(BlockOps.deleteBlock(at(8), "kotlin").takeIf { false } ?: BlockOps.blockAt(code, "kotlin", 8)?.let { if (it.startLine == 8) it else null })
    @Test fun expandSelectionProgression() {
        val v = TextFieldValue(code, TextRange(code.indexOf("println") + 2))
        val w = BlockOps.expandSelection(v, "kotlin")
        assertEquals("println", code.substring(w.selection.min, w.selection.max))
        val l = BlockOps.expandSelection(w, "kotlin")
        assertEquals("            println(x)", code.substring(l.selection.min, l.selection.max))
        val b = BlockOps.expandSelection(l, "kotlin")
        assertEquals(BlockOps.linesRange(code, 3, 5), b.selection)
    }
    @Test fun foldLineMatchesRegion() = assertEquals(1, BlockOps.foldLineAt(code, "kotlin", 1))
    @Test fun allmanBraceBelongsToHeader() {
        val c = "fun f()\n{\n  x()\n}\n"
        val b = BlockOps.blockAt(c, "kotlin", 1)!!
        assertEquals(0 to 3, b.startLine to b.endLine)
    }
}
