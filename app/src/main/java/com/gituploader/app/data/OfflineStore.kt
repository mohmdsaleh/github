package com.gituploader.app.data

import android.content.Context
import com.gituploader.app.util.GitHash
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class OfflineFile(val path: String, val size: Long, val sha: String)

@Serializable
data class OfflineMeta(
    val repo: GitHubRepo,
    val branch: String,
    val headSha: String,
    val savedAt: Long,
    val branches: List<String> = emptyList(),
    val files: List<OfflineFile> = emptyList()
)

/**
 * Local copies of repositories so they can be browsed, searched and edited without a connection.
 * Layout: files/offline/<owner_repo>/<branch>/{meta.json, tree/<path>}
 */
class OfflineStore(context: Context) {
    private val root = File(context.filesDir, "offline").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    private fun dir(fullName: String, branch: String) =
        File(File(root, fullName.replace('/', '_')), branch.replace('/', '~'))

    fun list(): List<OfflineMeta> = root.listFiles().orEmpty().flatMap { repoDir ->
        repoDir.listFiles().orEmpty().mapNotNull { b ->
            try { json.decodeFromString<OfflineMeta>(File(b, "meta.json").readText()) } catch (_: Exception) { null }
        }
    }.sortedByDescending { it.savedAt }

    fun get(fullName: String, branch: String): OfflineMeta? = try {
        json.decodeFromString<OfflineMeta>(File(dir(fullName, branch), "meta.json").readText())
    } catch (_: Exception) { null }

    fun anyFor(fullName: String): OfflineMeta? = list().firstOrNull { it.repo.fullName.equals(fullName, ignoreCase = true) }

    fun readBytes(fullName: String, branch: String, path: String): ByteArray? {
        val treeRoot = File(dir(fullName, branch), "tree")
        val f = File(treeRoot, path).canonicalFile
        return if (f.path.startsWith(treeRoot.canonicalPath) && f.isFile) f.readBytes() else null
    }

    fun delete(fullName: String, branch: String) {
        dir(fullName, branch).deleteRecursively()
        File(root, fullName.replace('/', '_')).takeIf { it.listFiles().isNullOrEmpty() }?.delete()
    }

    fun sizeBytes(fullName: String, branch: String): Long = File(dir(fullName, branch), "tree").walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Writes [entries] (path -> bytes provider) as the new local copy. */
    suspend fun save(repo: GitHubRepo, branch: String, headSha: String, branches: List<String>, writer: suspend ((String, ByteArray) -> Unit) -> Unit): OfflineMeta {
        val target = dir(repo.fullName, branch)
        val tmp = File(target.parentFile, target.name + ".tmp").apply { deleteRecursively(); mkdirs() }
        val treeRoot = File(tmp, "tree").apply { mkdirs() }
        val files = ArrayList<OfflineFile>()
        writer { path, bytes ->
            val out = File(treeRoot, path).canonicalFile
            if (out.path.startsWith(treeRoot.canonicalPath)) {
                out.parentFile?.mkdirs()
                out.writeBytes(bytes)
                files += OfflineFile(path, bytes.size.toLong(), GitHash.blobSha(bytes))
            }
        }
        val meta = OfflineMeta(repo, branch, headSha, System.currentTimeMillis(), branches, files.sortedBy { it.path })
        File(tmp, "meta.json").writeText(json.encodeToString(meta))
        target.deleteRecursively()
        tmp.renameTo(target)
        return meta
    }

    /** All text files ≤ 1 MB of a local copy, for offline search & replace. */
    fun snapshot(meta: OfflineMeta): RepoSnapshot {
        var binary = 0
        var large = 0
        val files = meta.files.map { f ->
            if (f.size > 1_000_000) { large++; SnapshotFile(f.path, f.size, null) }
            else {
                val bytes = readBytes(meta.repo.fullName, meta.branch, f.path)
                val text = bytes?.let { b ->
                    if (b.take(8000).any { it == 0.toByte() }) null
                    else try {
                        Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(b)).toString()
                    } catch (_: Exception) { null }
                }
                if (text == null) binary++
                SnapshotFile(f.path, f.size, text)
            }
        }
        return RepoSnapshot(meta.repo.fullName, meta.branch, meta.headSha, files, binary, large)
    }
}
