package com.gituploader.app.data

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers which blobs were already uploaded to which repository, on disk, so a commit that failed
 * (no network, app killed) can be retried later without re-uploading the files that made it.
 * GitHub deletes unreferenced blobs eventually, so entries expire after [ttlMs].
 */
class BlobCache(private val file: File?, private val ttlMs: Long = 12L * 3600 * 1000, private val clock: () -> Long = System::currentTimeMillis) {
    private val map = ConcurrentHashMap<String, Long>()   // "repo\tsha" -> uploaded-at
    @Volatile private var loaded = false
    @Volatile private var unsaved = 0

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                file?.takeIf { it.exists() }?.forEachLine { l ->
                    val p = l.split('\t')
                    if (p.size == 3) p[2].toLongOrNull()?.let { t -> if (clock() - t < ttlMs) map[p[0] + "\t" + p[1]] = t }
                }
            }
            loaded = true
        }
    }

    fun contains(repo: String, sha: String): Boolean {
        ensureLoaded()
        val t = map[repo + "\t" + sha] ?: return false
        if (clock() - t >= ttlMs) { map.remove(repo + "\t" + sha); return false }
        return true
    }

    fun add(repo: String, sha: String) {
        ensureLoaded()
        map[repo + "\t" + sha] = clock()
        if (++unsaved >= 25) save()
    }

    /** Forget a repository's entries (e.g. after a successful commit that referenced them). */
    fun clear(repo: String) {
        ensureLoaded()
        map.keys.filter { it.startsWith(repo + "\t") }.forEach { map.remove(it) }
        save()
    }

    @Synchronized fun save() {
        unsaved = 0
        val f = file ?: return
        runCatching {
            val now = clock()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.bufferedWriter().use { w -> map.forEach { (k, t) -> if (now - t < ttlMs) w.write("$k\t$t\n") } }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }
}
