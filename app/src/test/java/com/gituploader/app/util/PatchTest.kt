package com.gituploader.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class PatchTest {
    @Test fun numbersLinesFromHunkHeaders() {
        val patch = "@@ -10,3 +20,4 @@ fun x\n ctx\n-old\n+new1\n+new2\n tail"
        val l = DiffUtil.parsePatch(patch)
        assertEquals(DiffType.HUNK, l[0].type)
        assertEquals(10 to 20, l[1].oldNo to l[1].newNo)          // context
        assertEquals(11 to null, l[2].oldNo to l[2].newNo)        // deleted
        assertEquals(null to 21, l[3].oldNo to l[3].newNo)        // added
        assertEquals(null to 22, l[4].oldNo to l[4].newNo)
        assertEquals(12 to 23, l[5].oldNo to l[5].newNo)
    }
}
