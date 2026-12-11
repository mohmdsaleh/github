package com.gituploader.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiffAndLogTest {

    @Test fun diffCountsAddedAndRemovedLines() {
        val d = DiffUtil.diff("a\nb\nc\nd", "a\nB\nc\nd\ne")
        assertEquals(2, d.added)
        assertEquals(1, d.removed)
    }

    @Test fun identicalTextHasEmptyDiff() {
        assertTrue(DiffUtil.diff("x\ny", "x\ny").lines.isEmpty())
    }

    @Test fun logParserStripsTimestampsAndAnsiAndRanksErrors() {
        val log = "2024-01-01T00:00:00.1234567Z ##[group]Run build\n" +
            "2024-01-01T00:00:01.0000000Z e: file:///a.kt:3:4 Unresolved reference: x\n" +
            "2024-01-01T00:00:02.0000000Z ##[error]Process completed with exit code 1.\n" +
            "2024-01-01T00:00:03.0000000Z \u001B[31mFAILURE: Build failed\u001B[0m\n"
        val lines = LogParser.parse(log)
        assertEquals(LogLevel.GROUP, lines[0].level)
        assertEquals("▸ Run build", lines[0].text)
        val issues = LogParser.issues(lines)
        assertTrue(issues.first().text.startsWith("e: file"))
        assertTrue(issues.last().text.startsWith("Process completed"))
        assertEquals("FAILURE: Build failed", lines.last { it.text.isNotBlank() }.text)
    }

    @Test fun durationAndSizeFormatting() {
        assertEquals("2m 14s", TimeUtil.duration("2024-01-01T00:00:00Z", "2024-01-01T00:02:14Z"))
        assertEquals("1 KB", formatFileSize(1536))
        assertEquals("12 B", formatFileSize(12))
    }
}
