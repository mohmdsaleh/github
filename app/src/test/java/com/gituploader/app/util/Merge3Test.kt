package com.gituploader.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Merge3Test {
    private fun l(s: String) = if (s.isEmpty()) emptyList() else s.split(",")
    private fun merged(base: String, ours: String, theirs: String, choices: Map<Int, Merge3.Choice> = emptyMap()): String {
        val chunks = Merge3.merge(l(base), l(ours), l(theirs))
        return Merge3.render(chunks, choices, "o", "t").joinToString(",")
    }

    @Test fun independentEditsMergeCleanly() {
        assertEquals("A,b,C", merged("a,b,c", "A,b,c", "a,b,C"))
    }

    @Test fun identicalEditsAreNotAConflict() {
        assertEquals(0, Merge3.conflictCount(Merge3.merge(l("a,b,c"), l("a,X,c"), l("a,X,c"))))
    }

    @Test fun oneSideOnlyChanges() {
        assertEquals("a,b,c,d", merged("a,b,c", "a,b,c,d", "a,b,c"))
        assertEquals("a,c", merged("a,b,c", "a,b,c", "a,c"))
    }

    @Test fun overlappingEditsConflict() {
        val chunks = Merge3.merge(l("a,b,c"), l("a,X,c"), l("a,Y,c"))
        assertEquals(1, Merge3.conflictCount(chunks))
        val idx = chunks.indexOfFirst { it is Merge3.Chunk.Conflict }
        assertEquals("a,X,c", merged("a,b,c", "a,X,c", "a,Y,c", mapOf(idx to Merge3.Choice.OURS)))
        assertEquals("a,Y,c", merged("a,b,c", "a,X,c", "a,Y,c", mapOf(idx to Merge3.Choice.THEIRS)))
        assertEquals("a,X,Y,c", merged("a,b,c", "a,X,c", "a,Y,c", mapOf(idx to Merge3.Choice.BOTH)))
        assertTrue(merged("a,b,c", "a,X,c", "a,Y,c").contains("<<<<<<< o"))
    }

    @Test fun insertionsAtDifferentPlaces() {
        assertEquals("0,a,b,c,z", merged("a,b,c", "0,a,b,c", "a,b,c,z"))
    }
}
