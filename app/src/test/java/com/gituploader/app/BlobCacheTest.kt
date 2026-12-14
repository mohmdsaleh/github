package com.gituploader.app

import com.gituploader.app.data.BlobCache
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BlobCacheTest {
    @Test fun survivesRestartAndExpires() {
        val f = File.createTempFile("blobs", ".tsv")
        var now = 1_000_000L
        val a = BlobCache(f, ttlMs = 1000, clock = { now })
        a.add("o/r", "sha1"); a.add("o/r", "sha2"); a.add("o/other", "sha1")
        a.save()
        val b = BlobCache(f, ttlMs = 1000, clock = { now + 500 })      // "restarted" app
        assertTrue(b.contains("o/r", "sha1")); assertTrue(b.contains("o/other", "sha1"))
        assertFalse(b.contains("o/r", "nope"))
        val c = BlobCache(f, ttlMs = 1000, clock = { now + 2000 })     // too old: ignored
        assertFalse(c.contains("o/r", "sha1"))
        b.clear("o/r"); assertFalse(b.contains("o/r", "sha2")); assertTrue(b.contains("o/other", "sha1"))
        f.delete()
    }
    @Test fun nullFileIsMemoryOnlyAndCorruptFileIsIgnored() {
        val m = BlobCache(null); m.add("a/b", "x"); assertTrue(m.contains("a/b", "x")); m.save()
        val f = File.createTempFile("bad", ".tsv"); f.writeText("garbage\n\t\t\nr\ts\tNaN\n")
        assertFalse(BlobCache(f).contains("r", "s")); f.delete()
    }
}
