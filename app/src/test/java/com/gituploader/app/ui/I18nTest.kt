package com.gituploader.app.ui

import com.gituploader.app.ui.components.Tr
import org.junit.Assert.assertEquals
import org.junit.Test

class I18nTest {
    @Test fun translatesKnownStringsAndKeepsUnknownOnes() {
        assertEquals("الملفات", Tr.translate("Files"))
        assertEquals("some user text", Tr.translate("some user text"))
    }

    @Test fun translatesPatterns() {
        assertEquals("12 مستودع", Tr.translate("12 repositories"))
        assertEquals("الترتيب: آخر commit", Tr.translate("Sort: Last commit"))
        assertEquals("حفظ 3 تغيير (Commit)", Tr.translate("Commit 3 change(s)"))
    }
}
