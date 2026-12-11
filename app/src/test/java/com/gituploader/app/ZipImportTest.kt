package com.gituploader.app

import com.gituploader.app.util.ZipImport
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipImportTest {
    private fun zip(vararg e: Pair<String, String>): ByteArrayInputStream {
        val b = ByteArrayOutputStream()
        ZipOutputStream(b).use { z -> for ((n, c) in e) { z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
        return ByteArrayInputStream(b.toByteArray())
    }
    @Test fun stripsSingleRoot() {
        val r = ZipImport.extract(zip("proj/a.txt" to "1", "proj/src/b.kt" to "2"))
        assertEquals("proj", r.rootName)
        assertEquals(listOf("a.txt", "src/b.kt"), r.files.map { it.first })
    }
    @Test fun keepsMultipleRoots() {
        val r = ZipImport.extract(zip("a.txt" to "1", "d/b.txt" to "2"))
        assertNull(r.rootName); assertEquals(2, r.files.size)
    }
    @Test fun rejectsTraversalAndJunk() {
        val r = ZipImport.extract(zip("../evil.sh" to "x", "/abs.txt" to "y", "__MACOSX/._a" to "j", ".DS_Store" to "j", "ok.txt" to "z"))
        assertEquals(listOf("abs.txt", "ok.txt"), r.files.map { it.first })
    }
    @Test fun enforcesLimits() {
        try { ZipImport.extract(zip("a" to "1", "b" to "2"), maxFiles = 1); fail() } catch (e: IllegalStateException) {}
        try { ZipImport.extract(zip("a" to "12345"), maxTotalBytes = 3); fail() } catch (e: IllegalStateException) {}
    }
}
