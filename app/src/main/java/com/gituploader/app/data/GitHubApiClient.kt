package com.gituploader.app.data

import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import com.gituploader.app.util.GitHash
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Rich error that keeps everything needed to diagnose a failed GitHub call:
 * HTTP status, endpoint, raw response body, request id (for GitHub support),
 * OAuth scopes and rate-limit state, plus a human readable [hint].
 */
class GitHubApiException(
    message: String,
    val code: Int = 0,
    val method: String? = null,
    val url: String? = null,
    val responseBody: String? = null,
    val requestId: String? = null,
    val documentationUrl: String? = null,
    val grantedScopes: String? = null,
    val neededScopes: String? = null,
    val rateLimitRemaining: Int? = null,
    val rateLimitResetEpochSec: Long? = null,
    val hint: String? = null,
    cause: Throwable? = null
) : IOException(message, cause)

@OptIn(ExperimentalSerializationApi::class)
/** Blob ids uploaded in this process, per repo — lets a retried commit skip files that already made it. */
internal var uploadedBlobs = BlobCache(null)
    private set

/** Call once at startup so the cache survives the app being closed. */
fun installBlobCache(file: java.io.File) { uploadedBlobs = BlobCache(file) }

private const val MAX_BLOB_BYTES = 95 * 1024 * 1024
private const val MAX_LFS_BYTES = 2000L * 1024 * 1024

private fun GitHubApiException.withPrefix(prefix: String) = GitHubApiException(
    prefix + (message ?: ""), code, method, url, responseBody, requestId, documentationUrl,
    grantedScopes, neededScopes, rateLimitRemaining, rateLimitResetEpochSec, hint, this
)

class GitHubApiClient(private val apiBase: String = "https://api.github.com") {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val apiJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val treeJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /** Rate-limit state from the most recent GitHub API response. */
    @Volatile
    var lastRateLimit: RateLimitInfo? = null
        private set

    // --- OAuth Device Flow ---

    suspend fun requestDeviceCode(clientId: String): DeviceCodeResponse = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("client_id", clientId.trim())
            .add("scope", "repo delete_repo workflow")
            .build()

        val request = Request.Builder()
            .url("https://github.com/login/device/code")
            .header("Accept", "application/json")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw GitHubApiException("Device code request failed (${response.code}): $raw", response.code)
            }
            apiJson.decodeFromString(raw)
        }
    }

    suspend fun pollDeviceToken(clientId: String, deviceCode: String): OAuthTokenResponse =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("device_code", deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .build()

            val request = Request.Builder()
                .url("https://github.com/login/oauth/access_token")
                .header("Accept", "application/json")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw GitHubApiException("Authorization polling failed (${response.code})", response.code)
                }
                apiJson.decodeFromString(raw)
            }
        }

    // --- User & Repositories ---

    suspend fun getCurrentUser(token: String): GitHubUser = withContext(Dispatchers.IO) {
        val raw = executeAuthorized(token, "GET", "$apiBase/user")
        apiJson.decodeFromString(raw)
    }

    suspend fun listRepositories(token: String): List<GitHubRepo> = withContext(Dispatchers.IO) {
        val all = mutableListOf<GitHubRepo>()
        for (page in 1..10) {
            val raw = executeAuthorized(
                token,
                "GET",
                "$apiBase/user/repos?per_page=100&page=$page&sort=updated&affiliation=owner,collaborator,organization_member"
            )
            val batch = apiJson.decodeFromString<List<GitHubRepo>>(raw)
            all += batch
            if (batch.size < 100) break
        }
        all
    }

    suspend fun createRepository(
        token: String,
        name: String,
        description: String?,
        isPrivate: Boolean,
        autoInit: Boolean
    ): GitHubRepo = withContext(Dispatchers.IO) {
        val payload = CreateRepoRequest(
            name = name.trim(),
            description = description?.trim()?.takeIf { it.isNotEmpty() },
            private = isPrivate,
            autoInit = autoInit
        )
        val raw = executeAuthorized(token, "POST", "$apiBase/user/repos", apiJson.encodeToString(payload))
        apiJson.decodeFromString(raw)
    }

    suspend fun deleteRepository(
        token: String,
        owner: String,
        repo: String
    ) = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}"
        executeAuthorized(token, "DELETE", url)
    }

    // --- Branches & Commits ---

    suspend fun listBranches(token: String, owner: String, repo: String): List<GitHubBranch> =
        withContext(Dispatchers.IO) {
            val raw = executeAuthorized(
                token,
                "GET",
                "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/branches?per_page=100"
            )
            apiJson.decodeFromString(raw)
        }

    suspend fun createBranch(
        token: String,
        owner: String,
        repo: String,
        newBranchName: String,
        sourceBranchName: String
    ) = withContext(Dispatchers.IO) {
        val sourceSha = getBranchHeadSha(token, owner, repo, sourceBranchName)
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/refs"
        val payload = CreateRefRequest(ref = "refs/heads/${newBranchName.trim()}", sha = sourceSha)
        executeAuthorized(token, "POST", url, apiJson.encodeToString(payload))
    }

    suspend fun listCommits(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        path: String? = null,
        page: Int = 1,
        perPage: Int = 30
    ): List<GitHubCommitSummary> = withContext(Dispatchers.IO) {
        val pathQuery = if (path.isNullOrBlank()) "" else "&path=${Uri.encode(path.trim('/'))}"
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/commits" +
            "?sha=${Uri.encode(branch)}&per_page=$perPage&page=$page$pathQuery"
        try {
            apiJson.decodeFromString(executeAuthorized(token, "GET", url))
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 409) emptyList() else throw e
        }
    }

    /** Full commit including changed files and unified-diff patches. */
    suspend fun getCommit(token: String, owner: String, repo: String, sha: String): FullCommit =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/commits/${Uri.encode(sha)}?per_page=300"
            apiJson.decodeFromString(executeAuthorized(token, "GET", url))
        }

    suspend fun getBranchHead(token: String, owner: String, repo: String, branch: String): String =
        withContext(Dispatchers.IO) { getBranchHeadSha(token, owner, repo, branch) }

    // --- Repository Browsing & File Reading ---

    suspend fun listContents(
        token: String,
        owner: String,
        repo: String,
        path: String,
        branch: String
    ): List<GitHubContentItem> = withContext(Dispatchers.IO) {
        val encodedPath = encodeRepoPath(path)
        val pathSegment = if (encodedPath.isEmpty()) "" else "/$encodedPath"
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/contents$pathSegment?ref=${Uri.encode(branch)}"
        try {
            val raw = executeAuthorized(token, "GET", url)
            val trimmed = raw.trim()
            if (trimmed.startsWith("[")) {
                apiJson.decodeFromString<List<GitHubContentItem>>(trimmed)
            } else {
                listOf(apiJson.decodeFromString<GitHubContentItem>(trimmed))
            }
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 409) emptyList() else throw e
        }
    }

    suspend fun getFileTextContent(
        token: String,
        owner: String,
        repo: String,
        path: String,
        branch: String
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val encodedPath = encodeRepoPath(path)
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/contents/$encodedPath?ref=${Uri.encode(branch)}"
        val item = apiJson.decodeFromString<GitHubContentItem>(executeAuthorized(token, "GET", url))
        val encoded = item.content?.replace("\n", "")?.replace("\r", "").orEmpty()
        val decoded = if (encoded.isNotEmpty()) {
            String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        } else {
            ""
        }
        item.sha to decoded
    }

    /** Opens a file for the viewer/editor: text, image preview or "binary/too large" flags. */
    suspend fun openFile(
        token: String,
        owner: String,
        repo: String,
        path: String,
        branch: String,
        maxViewBytes: Long = 5_000_000L
    ): OpenedFile = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/contents/${encodeRepoPath(path)}?ref=${Uri.encode(branch)}"
        val item = apiJson.decodeFromString<GitHubContentItem>(executeAuthorized(token, "GET", url))
        if (item.type == "dir") throw GitHubApiException("'${item.name}' is a folder.")
        if (item.size > maxViewBytes) {
            return@withContext OpenedFile(item, item.sha, item.size, null, null, isBinary = false, tooLarge = true)
        }
        val inline = item.content?.replace("\n", "")?.replace("\r", "").orEmpty()
        val bytes = when {
            inline.isNotEmpty() -> Base64.decode(inline, Base64.DEFAULT)
            item.size == 0L -> ByteArray(0)
            else -> executeAuthorizedBytes(token, url, "application/vnd.github.raw+json", maxViewBytes.toInt(), false)
        }
        val ext = item.name.substringAfterLast('.', "").lowercase()
        val isImage = ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
        val text = if (isImage) null else decodeTextOrNull(bytes)
        OpenedFile(
            item = item,
            sha = item.sha,
            size = item.size,
            text = text,
            imageBytes = if (isImage) bytes else null,
            isBinary = text == null && !isImage,
            tooLarge = false
        )
    }

    /**
     * ONE commit containing every staged change: edited/new text files, uploaded binaries, deletions and moves.
     * Built on [expectedHeadSha]; GitHub rejects the ref update if the branch moved meanwhile.
     */
    suspend fun commitStagedTree(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        expectedHeadSha: String,
        texts: Map<String, String>,
        binaries: Map<String, ByteArray>,
        deletes: Set<String>,
        moves: Map<String, String>,
        commitMessage: String,
        onProgress: (done: Int, total: Int, path: String) -> Unit = { _, _, _ -> },
        splitAbove: Int = 150
    ): String = withContext(Dispatchers.IO) {
        val baseTreeSha = getCommitTreeSha(token, owner, repo, expectedHeadSha)
        val tree = getRecursiveTree(token, owner, repo, baseTreeSha)
        val structural = deletes.isNotEmpty() || moves.isNotEmpty()
        if (structural && tree.truncated) {
            throw GitHubApiException("This repository is too large for batched delete/move operations (GitHub truncated its file list).")
        }
        val existing = LinkedHashMap<String, GitTreeEntry>()
        for (e in tree.tree) if (e.type == "blob" || e.type == "commit") existing[e.path] = e

        val puts = LinkedHashMap<String, ByteArray>()
        for ((p, t) in texts) puts[p] = t.toByteArray(Charsets.UTF_8)
        for ((p, b) in binaries) puts[p] = b
        // Files identical to what GitHub already has need no upload at all.
        val unchanged = puts.filter { (p, b) -> existing[p]?.sha == GitHash.blobSha(b) }.keys
        unchanged.forEach { puts.remove(it) }
        if (puts.isEmpty() && !structural) {
            throw GitHubApiException("Nothing to commit: every selected file is identical to the version already on GitHub.")
        }

        val blobUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/blobs"
        // Files too big for a normal blob go to Git LFS; the repository stores a small pointer instead.
        puts.entries.firstOrNull { it.value.size > MAX_LFS_BYTES }?.let {
            throw GitHubApiException("'${it.key}' is ${it.value.size / 1_048_576} MB. Git LFS accepts files up to 2 GB.")
        }
        for (e in puts.entries.filter { it.value.size > MAX_BLOB_BYTES }) {
            onProgress(0, puts.size, "${e.key} (Git LFS)")
            try {
                e.setValue(uploadLfsObject(token, owner, repo, e.value).toByteArray(Charsets.UTF_8))
            } catch (ex: GitHubApiException) {
                throw ex.withPrefix("Git LFS upload of '${e.key}': ")
            }
        }
        // Blobs are uploaded 4 at a time; each one is retried on transient errors and failures name the file.
        val repoKey = "$owner/$repo".lowercase()
        val created = java.util.concurrent.ConcurrentHashMap<String, String>()
        val done = AtomicInteger(0)
        val gate = Semaphore(4)
        coroutineScope {
            puts.entries.map { (p, bytes) ->
                async {
                    gate.withPermit {
                        val localSha = GitHash.blobSha(bytes)
                        // Resume support: blobs already uploaded by an earlier (failed) attempt are reused.
                        if (uploadedBlobs.contains(repoKey, localSha)) {
                            created[p] = localSha
                            onProgress(done.incrementAndGet(), puts.size, p)
                            return@withPermit
                        }
                        onProgress(done.get(), puts.size, p)
                        try {
                            val blob = apiJson.decodeFromString<CreateBlobResponse>(
                                executeAuthorized(token, "POST", blobUrl, apiJson.encodeToString(CreateBlobRequest(Base64.encodeToString(bytes, Base64.NO_WRAP), "base64")))
                            )
                            created[p] = blob.sha
                            uploadedBlobs.add(repoKey, blob.sha)
                        } catch (e: GitHubApiException) {
                            throw e.withPrefix("Uploading '$p' (${bytes.size / 1024} KB, file ${done.get() + 1}/${puts.size}): ")
                        }
                        onProgress(done.incrementAndGet(), puts.size, p)
                    }
                }
            }.awaitAll()
        }

        if (!structural) {
            val entries = created.map { (p, sha) -> CreateTreeEntry(p, existing[p]?.mode ?: "100644", "blob", sha) }
            if (entries.size <= splitAbove) {
                return@withContext commitTreeReturningSha(token, owner, repo, branch, expectedHeadSha, baseTreeSha, entries, commitMessage)
            }
            // Very large change sets are split into several sequential commits so no single request is huge.
            val parts = entries.chunked(splitAbove)
            var head = expectedHeadSha
            var base: String? = baseTreeSha
            parts.forEachIndexed { i, part ->
                try {
                    val r = commitTreeReturningShas(token, owner, repo, branch, head, base, part, "$commitMessage (part ${i + 1}/${parts.size})")
                    head = r.first
                    base = r.second
                } catch (e: GitHubApiException) {
                    throw e.withPrefix(if (i == 0) "Commit part 1/${parts.size} failed: " else "Parts 1–$i of ${parts.size} were committed; part ${i + 1} failed: ")
                }
            }
            return@withContext head
        }

        val result = LinkedHashMap<String, CreateTreeEntry>()
        for ((p, e) in existing) result[p] = CreateTreeEntry(p, e.mode, e.type, e.sha)
        for ((to, from) in moves) {
            val e = result.remove(from) ?: throw GitHubApiException("'$from' no longer exists on '$branch', so it cannot be moved.")
            result[to] = e.copy(path = to)
        }
        for (p in deletes) result.remove(p)
        for ((p, sha) in created) result[p] = CreateTreeEntry(p, existing[p]?.mode ?: result[p]?.mode ?: "100644", "blob", sha)
        if (result.isEmpty()) throw GitHubApiException("This commit would remove every file in the repository, which Git cannot represent. Keep at least one file.")
        commitTreeReturningSha(token, owner, repo, branch, expectedHeadSha, null, result.values.toList(), commitMessage)
    }

    /** Whole file tree of a branch (one request, recursive). */
    suspend fun getRepoTree(token: String, owner: String, repo: String, branch: String): GitTreeResponse =
        withContext(Dispatchers.IO) {
            val head = getBranchHeadSha(token, owner, repo, branch)
            getRecursiveTree(token, owner, repo, getCommitTreeSha(token, owner, repo, head))
        }

    /** path -> blob sha for every file at [commitSha]; second value = tree was truncated by GitHub. */
    suspend fun getBlobShas(token: String, owner: String, repo: String, commitSha: String): Pair<Map<String, String>, Boolean> =
        withContext(Dispatchers.IO) {
            val tree = getRecursiveTree(token, owner, repo, getCommitTreeSha(token, owner, repo, commitSha))
            tree.tree.filter { it.type == "blob" && it.sha != null }.associate { it.path to it.sha!! } to tree.truncated
        }

    suspend fun renameBranch(token: String, owner: String, repo: String, branch: String, newName: String) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/branches/${encodeRepoPath(branch)}/rename", apiJson.encodeToString(RenameBranchRequest(newName)))
            Unit
        }

    suspend fun deleteBranch(token: String, owner: String, repo: String, branch: String) =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/refs/heads/${encodeRepoPath(branch)}"
            executeAuthorized(token, "DELETE", url)
            Unit
        }

    /** Extracts "content.sha" (the new blob sha) from a Contents API PUT response. */
    fun extractContentSha(raw: String?): String? = runCatching {
        raw?.let {
            apiJson.parseToJsonElement(it).jsonObject["content"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
        }
    }.getOrNull()

    /** Extracts "commit.sha" from a Contents API PUT/DELETE response. */
    fun extractCommitSha(raw: String?): String? = runCatching {
        raw?.let {
            apiJson.parseToJsonElement(it).jsonObject["commit"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
        }
    }.getOrNull()

    suspend fun listAllDirectoryPaths(
        token: String,
        owner: String,
        repo: String,
        branch: String
    ): List<String> = withContext(Dispatchers.IO) {
        try {
            val headSha = getBranchHeadSha(token, owner, repo, branch)
            val baseTreeSha = getCommitTreeSha(token, owner, repo, headSha)
            val tree = getRecursiveTree(token, owner, repo, baseTreeSha)
            tree.tree
                .filter { it.type == "tree" }
                .map { it.path }
                .sorted()
        } catch (_: Exception) {
            emptyList()
        }
    }

    // --- Single File Upload / Edit / Delete ---

    suspend fun uploadOrReplaceFile(
        token: String,
        owner: String,
        repo: String,
        branch: String?,
        repoPath: String,
        bytes: ByteArray,
        commitMessage: String,
        knownSha: String? = null
    ) = withContext(Dispatchers.IO) {
        val cleanPath = repoPath.trimStart('/')
        val existingSha = knownSha ?: if (!branch.isNullOrBlank()) {
            getFileShaOrNull(token, owner, repo, cleanPath, branch)
        } else {
            getFileShaOrNull(token, owner, repo, cleanPath, null)
        }
        val base64Content = Base64.encodeToString(bytes, Base64.NO_WRAP)

        val payload = PutContentRequest(
            message = commitMessage,
            content = base64Content,
            branch = branch?.takeIf { it.isNotBlank() },
            sha = existingSha
        )
        val encodedPath = encodeRepoPath(cleanPath)
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/contents/$encodedPath"
        executeAuthorized(token, "PUT", url, apiJson.encodeToString(payload))
    }

    suspend fun deleteFile(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        repoPath: String,
        sha: String,
        commitMessage: String
    ) = withContext(Dispatchers.IO) {
        val encodedPath = encodeRepoPath(repoPath.trimStart('/'))
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/contents/$encodedPath"
        val payload = DeleteContentRequest(message = commitMessage, sha = sha, branch = branch)
        executeAuthorized(token, "DELETE", url, apiJson.encodeToString(payload))
    }

    // --- Atomic Batch Upload (Multiple Folders + Multiple Files in ONE Commit) ---

    suspend fun uploadStagedBatchAtomic(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        currentRepoPath: String,
        stagedItems: List<StagedUploadItem>,
        keepFolderNames: Boolean,
        fullReplaceTargetFolders: Boolean,
        commitMessage: String,
        onProgress: (completed: Int, total: Int, currentFile: String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val basePrefix = currentRepoPath.trim('/')

        val flattened = mutableListOf<Pair<String, ByteArray>>()
        val replaceScopes = mutableSetOf<String>()

        for (item in stagedItems) {
            when (item) {
                is StagedUploadItem.SingleFile -> {
                    val destPath = joinRepoPath(basePrefix, item.file.relativePath)
                    flattened.add(destPath to item.file.bytes)
                }
                is StagedUploadItem.Folder -> {
                    val folderPrefix = if (keepFolderNames) {
                        joinRepoPath(basePrefix, item.folderName)
                    } else {
                        basePrefix
                    }
                    if (fullReplaceTargetFolders) {
                        replaceScopes.add(folderPrefix)
                    }
                    for (file in item.files) {
                        val destPath = joinRepoPath(folderPrefix, file.relativePath)
                        flattened.add(destPath to file.bytes)
                    }
                }
            }
        }

        if (flattened.isEmpty()) {
            throw GitHubApiException("No files found in the selected items to upload.")
        }

        val dedupedMap = LinkedHashMap<String, ByteArray>()
        for ((path, bytes) in flattened) {
            dedupedMap[path] = bytes
        }
        val finalFiles = dedupedMap.entries.toList()

        // 1. Check if branch/commit exists; if repository is empty, fall back to Contents API (branch = null)
        val headCommitSha = try {
            getBranchHeadSha(token, owner, repo, branch)
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 409) {
                finalFiles.forEachIndexed { index, (destPath, bytes) ->
                    onProgress(index + 1, finalFiles.size, destPath)
                    uploadOrReplaceFile(
                        token = token,
                        owner = owner,
                        repo = repo,
                        branch = null,
                        repoPath = destPath,
                        bytes = bytes,
                        commitMessage = "$commitMessage ($destPath)"
                    )
                }
                return@withContext
            }
            throw e
        }

        val baseTreeSha = getCommitTreeSha(token, owner, repo, headCommitSha)

        // 2. Upload blobs for all staged files
        val uploadedEntries = mutableListOf<CreateTreeEntry>()
        val uploadedPaths = dedupedMap.keys

        finalFiles.forEachIndexed { index, (destPath, bytes) ->
            onProgress(index + 1, finalFiles.size, destPath)
            val blobPayload = CreateBlobRequest(
                content = Base64.encodeToString(bytes, Base64.NO_WRAP),
                encoding = "base64"
            )
            val blobUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/blobs"
            val blobResp = apiJson.decodeFromString<CreateBlobResponse>(
                executeAuthorized(token, "POST", blobUrl, apiJson.encodeToString(blobPayload))
            )
            uploadedEntries.add(
                CreateTreeEntry(
                    path = destPath,
                    mode = "100644",
                    type = "blob",
                    sha = blobResp.sha
                )
            )
        }

        // 3. Build tree without using sha=null (rebuild full blob list for Full Replace, or delta on baseTree for Merge)
        try {
            if (fullReplaceTargetFolders && replaceScopes.isNotEmpty()) {
                val existingTree = getRecursiveTree(token, owner, repo, baseTreeSha)
                val keptBlobs = existingTree.tree
                    .filter { entry ->
                        if (entry.type != "blob" || entry.sha.isNullOrBlank()) return@filter false
                        if (entry.path in uploadedPaths) return@filter false
                        val insideReplacedScope = replaceScopes.any { scope ->
                            if (scope.isEmpty()) true else entry.path.startsWith("$scope/")
                        }
                        !insideReplacedScope
                    }
                    .map { entry ->
                        CreateTreeEntry(
                            path = entry.path,
                            mode = entry.mode,
                            type = "blob",
                            sha = entry.sha
                        )
                    }

                commitTreeAndUpdateBranch(
                    token = token,
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    headCommitSha = headCommitSha,
                    baseTreeSha = null,
                    entries = keptBlobs + uploadedEntries,
                    commitMessage = commitMessage
                )
            } else {
                commitTreeAndUpdateBranch(
                    token = token,
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    headCommitSha = headCommitSha,
                    baseTreeSha = baseTreeSha,
                    entries = uploadedEntries,
                    commitMessage = commitMessage
                )
            }
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 422) {
                // Automatic fallback to Contents API if Git Trees API fails
                finalFiles.forEachIndexed { index, (destPath, bytes) ->
                    onProgress(index + 1, finalFiles.size, destPath)
                    uploadOrReplaceFile(
                        token = token,
                        owner = owner,
                        repo = repo,
                        branch = branch,
                        repoPath = destPath,
                        bytes = bytes,
                        commitMessage = "$commitMessage ($destPath)"
                    )
                }
            } else {
                throw e
            }
        }
    }

    // --- Atomic Delete Multiple Files and/or Folders in ONE Commit (NO sha=null!) ---

    suspend fun deleteItemsAtomic(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        items: List<GitHubContentItem>,
        commitMessage: String
    ) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext

        val headCommitSha = getBranchHeadSha(token, owner, repo, branch)
        val baseTreeSha = getCommitTreeSha(token, owner, repo, headCommitSha)
        val existingTree = getRecursiveTree(token, owner, repo, baseTreeSha)

        val dirPrefixes = items.filter { it.type == "dir" }.map { "${it.path.trim('/')}/" }
        val exactFilePaths = items.filter { it.type != "dir" }.map { it.path.trim('/') }.toSet()

        val allBlobs = existingTree.tree.filter { it.type == "blob" && !it.sha.isNullOrBlank() }
        val toDelete = allBlobs.filter { entry ->
            entry.path in exactFilePaths || dirPrefixes.any { prefix -> entry.path.startsWith(prefix) }
        }

        if (toDelete.isEmpty()) {
            throw GitHubApiException("Selected item(s) could not be found in branch $branch.")
        }

        val toDeletePaths = toDelete.map { it.path }.toSet()
        val keptBlobs = allBlobs
            .filter { it.path !in toDeletePaths }
            .map { entry ->
                CreateTreeEntry(
                    path = entry.path,
                    mode = entry.mode,
                    type = "blob",
                    sha = entry.sha
                )
            }

        // If deleting all files in the repo (keptBlobs empty) or tree is truncated, delete via Contents API
        if (keptBlobs.isEmpty() || existingTree.truncated) {
            for (blob in toDelete) {
                deleteFile(
                    token = token,
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    repoPath = blob.path,
                    sha = blob.sha!!,
                    commitMessage = "$commitMessage (${blob.path})"
                )
            }
            return@withContext
        }

        try {
            // Rebuild tree from keptBlobs WITHOUT base_tree and WITHOUT sha=null
            commitTreeAndUpdateBranch(
                token = token,
                owner = owner,
                repo = repo,
                branch = branch,
                headCommitSha = headCommitSha,
                baseTreeSha = null,
                entries = keptBlobs,
                commitMessage = commitMessage
            )
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 422) {
                // Automatic fallback to Contents API DELETE per file
                for (blob in toDelete) {
                    deleteFile(
                        token = token,
                        owner = owner,
                        repo = repo,
                        branch = branch,
                        repoPath = blob.path,
                        sha = blob.sha!!,
                        commitMessage = "$commitMessage (${blob.path})"
                    )
                }
            } else {
                throw e
            }
        }
    }

    // --- Atomic Move / Rename Files and/or Folders in ONE Commit (NO sha=null!) ---

    suspend fun moveItemsAtomic(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        items: List<GitHubContentItem>,
        destinationFolder: String,
        singleRenameName: String?,
        commitMessage: String
    ) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext

        val destPrefix = destinationFolder.trim('/')
        val headCommitSha = getBranchHeadSha(token, owner, repo, branch)
        val baseTreeSha = getCommitTreeSha(token, owner, repo, headCommitSha)
        val existingTree = getRecursiveTree(token, owner, repo, baseTreeSha)

        val allBlobs = existingTree.tree.filter { it.type == "blob" && !it.sha.isNullOrBlank() }
        val resultMap = LinkedHashMap<String, CreateTreeEntry>()
        for (blob in allBlobs) {
            resultMap[blob.path] = CreateTreeEntry(
                path = blob.path,
                mode = blob.mode,
                type = "blob",
                sha = blob.sha
            )
        }

        var changed = false
        for (item in items) {
            val cleanSource = item.path.trim('/')
            val targetName = if (items.size == 1 && !singleRenameName.isNullOrBlank()) {
                singleRenameName.trim().trim('/')
            } else {
                item.name
            }
            val newBasePath = joinRepoPath(destPrefix, targetName)
            if (newBasePath == cleanSource) continue

            if (item.type == "dir") {
                val oldPrefix = "$cleanSource/"
                if (newBasePath.startsWith(oldPrefix)) {
                    throw GitHubApiException("Cannot move folder '${item.name}' inside itself.")
                }
                val matchingBlobs = allBlobs.filter { it.path.startsWith(oldPrefix) }
                for (blob in matchingBlobs) {
                    val suffix = blob.path.removePrefix(oldPrefix)
                    val newPath = "$newBasePath/$suffix"
                    resultMap.remove(blob.path)
                    resultMap[newPath] = CreateTreeEntry(
                        path = newPath,
                        mode = blob.mode,
                        type = "blob",
                        sha = blob.sha
                    )
                    changed = true
                }
            } else {
                val matchingBlob = allBlobs.firstOrNull { it.path == cleanSource }
                    ?: throw GitHubApiException("File '$cleanSource' not found in repository tree.")
                resultMap.remove(matchingBlob.path)
                resultMap[newBasePath] = CreateTreeEntry(
                    path = newBasePath,
                    mode = matchingBlob.mode,
                    type = "blob",
                    sha = matchingBlob.sha
                )
                changed = true
            }
        }

        if (!changed) {
            throw GitHubApiException("Destination is identical to the current location.")
        }

        // Rebuild tree from resultMap WITHOUT base_tree and WITHOUT sha=null
        commitTreeAndUpdateBranch(
            token = token,
            owner = owner,
            repo = repo,
            branch = branch,
            headCommitSha = headCommitSha,
            baseTreeSha = null,
            entries = resultMap.values.toList(),
            commitMessage = commitMessage
        )
    }

    // --- GitHub Actions (Workflow Runs & Artifacts) ---

    suspend fun listWorkflowRuns(
        token: String,
        owner: String,
        repo: String,
        status: String? = null,
        branch: String? = null,
        headSha: String? = null,
        perPage: Int = 30
    ): List<WorkflowRun> = withContext(Dispatchers.IO) {
        val q = StringBuilder("per_page=$perPage")
        if (!status.isNullOrBlank()) q.append("&status=").append(Uri.encode(status))
        if (!branch.isNullOrBlank()) q.append("&branch=").append(Uri.encode(branch))
        if (!headSha.isNullOrBlank()) q.append("&head_sha=").append(Uri.encode(headSha))
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs?$q"
        val raw = executeAuthorized(token, "GET", url)
        apiJson.decodeFromString<WorkflowRunsResponse>(raw).workflowRuns
    }

    suspend fun getWorkflowRun(token: String, owner: String, repo: String, runId: Long): WorkflowRun =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId"
            apiJson.decodeFromString(executeAuthorized(token, "GET", url))
        }

    suspend fun listRunJobs(token: String, owner: String, repo: String, runId: Long): List<WorkflowJob> =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId/jobs?per_page=100&filter=latest"
            apiJson.decodeFromString<JobsResponse>(executeAuthorized(token, "GET", url)).jobs
        }

    /** Error/warning annotations (compiler errors, test failures …) emitted by a job. */
    suspend fun listJobAnnotations(token: String, owner: String, repo: String, jobId: Long): List<CheckAnnotation> =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/check-runs/$jobId/annotations?per_page=100"
            try {
                apiJson.decodeFromString(executeAuthorized(token, "GET", url))
            } catch (e: GitHubApiException) {
                if (e.code == 404) emptyList() else throw e
            }
        }

    /** Plain-text log of one job. Large logs are truncated to the last [maxBytes]. */
    suspend fun getJobLog(
        token: String,
        owner: String,
        repo: String,
        jobId: Long,
        maxBytes: Int = 6_000_000
    ): String = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/jobs/$jobId/logs"
        val bytes = executeAuthorizedBytes(token, url, "application/vnd.github+json", maxBytes, keepTail = true)
        String(bytes, Charsets.UTF_8)
    }

    suspend fun downloadRunLogsZip(token: String, owner: String, repo: String, runId: Long, out: OutputStream) =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId/logs"
            streamAuthorized(token, url, "application/vnd.github+json") { it.copyTo(out) }
        }

    suspend fun cancelRun(token: String, owner: String, repo: String, runId: Long) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "POST", "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId/cancel", "{}")
            Unit
        }

    suspend fun rerunFailedJobs(token: String, owner: String, repo: String, runId: Long) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "POST", "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId/rerun-failed-jobs", "{}")
            Unit
        }

    suspend fun deleteRun(token: String, owner: String, repo: String, runId: Long) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "DELETE", "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId")
            Unit
        }

    suspend fun listWorkflows(token: String, owner: String, repo: String): List<WorkflowDef> =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/workflows?per_page=100"
            apiJson.decodeFromString<WorkflowsResponse>(executeAuthorized(token, "GET", url)).workflows
        }

    suspend fun dispatchWorkflow(token: String, owner: String, repo: String, workflowId: Long, ref: String) =
        withContext(Dispatchers.IO) {
            val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/workflows/$workflowId/dispatches"
            executeAuthorized(token, "POST", url, apiJson.encodeToString(DispatchRequest(ref)))
            Unit
        }

    suspend fun listRunArtifacts(
        token: String,
        owner: String,
        repo: String,
        runId: Long
    ): List<WorkflowArtifact> = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId/artifacts"
        val raw = executeAuthorized(token, "GET", url)
        apiJson.decodeFromString<ArtifactsResponse>(raw).artifacts
    }

    suspend fun rerunWorkflow(
        token: String,
        owner: String,
        repo: String,
        runId: Long
    ) = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/runs/$runId/rerun"
        executeAuthorized(token, "POST", url, "{}")
    }

    /** Streams an artifact ZIP straight into [out] (artifacts can be hundreds of MB). */
    suspend fun downloadArtifactZip(
        token: String,
        owner: String,
        repo: String,
        artifactId: Long,
        out: OutputStream
    ) = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/actions/artifacts/$artifactId/zip"
        streamAuthorized(token, url, "application/vnd.github+json") { it.copyTo(out) }
    }

    // --- Pull requests ---

    /** Null while GitHub is still computing the statistics (it answers 202 with an empty body). */
    private fun lfsBase(owner: String, repo: String): String =
        if (apiBase == "https://api.github.com") "https://github.com/${Uri.encode(owner)}/${Uri.encode(repo)}.git/info/lfs"
        else "$apiBase/lfs/${Uri.encode(owner)}/${Uri.encode(repo)}.git/info/lfs"

    /**
     * Uploads [bytes] to Git LFS storage (batch API, basic transfer) and returns the pointer file text
     * to commit in its place. Objects the server already has are not sent again.
     */
    suspend fun uploadLfsObject(token: String, owner: String, repo: String, bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val oid = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val pointer = "version https://git-lfs.github.com/spec/v1\noid sha256:$oid\nsize ${bytes.size}\n"
        val auth = okhttp3.Credentials.basic(owner, token)
        val lfsType = "application/vnd.git-lfs+json".toMediaType()
        val batchBody = "{\"operation\":\"upload\",\"transfers\":[\"basic\"],\"objects\":[{\"oid\":\"$oid\",\"size\":${bytes.size}}]}"
        val batchReq = Request.Builder().url(lfsBase(owner, repo) + "/objects/batch")
            .header("Authorization", auth).header("Accept", "application/vnd.git-lfs+json")
            .post(batchBody.toRequestBody(lfsType)).build()
        val batchRaw = client.newCall(batchReq).execute().use { r ->
            val b = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw GitHubApiException("LFS batch request failed (${r.code}): ${b.take(200)}", code = r.code)
            b
        }
        val obj = (apiJson.parseToJsonElement(batchRaw).jsonObject["objects"] as? JsonArray)?.firstOrNull()?.jsonObject
            ?: throw GitHubApiException("LFS server returned no object entry.")
        obj["error"]?.jsonObject?.let { throw GitHubApiException("LFS error: " + (it["message"]?.jsonPrimitive?.contentOrNull ?: "unknown")) }
        val actions = obj["actions"]?.jsonObject ?: return@withContext pointer // already stored
        fun send(action: JsonObject, body: okhttp3.RequestBody, method: String) {
            val href = action["href"]!!.jsonPrimitive.content
            val rb = Request.Builder().url(href)
            val headers = action["header"]?.jsonObject
            headers?.forEach { (k, v) -> rb.header(k, v.jsonPrimitive.content) }
            if (headers?.containsKey("Authorization") != true && href.startsWith(lfsBase(owner, repo).substringBefore("/info/lfs"))) rb.header("Authorization", auth)
            rb.method(method, body)
            client.newCall(rb.build()).execute().use { r ->
                if (!r.isSuccessful) throw GitHubApiException("LFS storage answered ${r.code}", code = r.code)
            }
        }
        actions["upload"]?.jsonObject?.let { send(it, bytes.toRequestBody("application/octet-stream".toMediaType()), "PUT") }
        actions["verify"]?.jsonObject?.let { send(it, ("{\"oid\":\"$oid\",\"size\":${bytes.size}}").toRequestBody(lfsType), "POST") }
        pointer
    }

    /** Creates or updates Actions secrets: each value is sealed with the repository's public key first. */
    suspend fun putActionsSecrets(token: String, owner: String, repo: String, secrets: Map<String, String>) = withContext(Dispatchers.IO) {
        val pk = apiJson.decodeFromString<SecretPublicKey>(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/actions/secrets/public-key"))
        val keyBytes = Base64.decode(pk.key, Base64.DEFAULT)
        for ((name, value) in secrets) {
            val sealed = com.gituploader.app.util.SealedBox.seal(value.toByteArray(Charsets.UTF_8), keyBytes)
            val body = apiJson.encodeToString(PutSecretRequest(Base64.encodeToString(sealed, Base64.NO_WRAP), pk.keyId))
            try {
                executeAuthorized(token, "PUT", "${repoUrl(owner, repo)}/actions/secrets/${Uri.encode(name)}", body)
            } catch (e: GitHubApiException) {
                throw e.withPrefix("Secret $name: ")
            }
        }
    }

    suspend fun getContributorStats(token: String, owner: String, repo: String): List<ContributorStat>? = withContext(Dispatchers.IO) {
        val raw = executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/stats/contributors").trim()
        if (!raw.startsWith("[")) null else apiJson.decodeFromString<List<ContributorStat>>(raw)
    }

    suspend fun getCommitActivity(token: String, owner: String, repo: String): List<WeekActivity>? = withContext(Dispatchers.IO) {
        val raw = executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/stats/commit_activity").trim()
        if (!raw.startsWith("[")) null else apiJson.decodeFromString<List<WeekActivity>>(raw)
    }

    private fun repoUrl(owner: String, repo: String) = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}"

    suspend fun listPulls(token: String, owner: String, repo: String, state: String, page: Int = 1): List<PullSummary> =
        withContext(Dispatchers.IO) {
            apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/pulls?state=$state&per_page=30&page=$page&sort=updated&direction=desc"))
        }

    suspend fun getPull(token: String, owner: String, repo: String, number: Int): PullSummary =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/pulls/$number")) }

    suspend fun listPullFiles(token: String, owner: String, repo: String, number: Int): List<CommitFile> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/pulls/$number/files?per_page=100")) }

    suspend fun listPullCommits(token: String, owner: String, repo: String, number: Int): List<GitHubCommitSummary> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/pulls/$number/commits?per_page=100")) }

    suspend fun listPullReviews(token: String, owner: String, repo: String, number: Int): List<PullReview> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/pulls/$number/reviews?per_page=100")) }

    suspend fun createPull(token: String, owner: String, repo: String, req: CreatePullRequest): PullSummary =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/pulls", apiJson.encodeToString(req))) }

    suspend fun mergePull(token: String, owner: String, repo: String, number: Int, method: String, title: String?) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "PUT", "${repoUrl(owner, repo)}/pulls/$number/merge", apiJson.encodeToString(MergeRequest(method, title)))
            Unit
        }

    suspend fun updatePull(token: String, owner: String, repo: String, number: Int, req: UpdateStateRequest) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "PATCH", "${repoUrl(owner, repo)}/pulls/$number", apiJson.encodeToString(req))
            Unit
        }

    // --- Issues & comments ---

    suspend fun listIssues(token: String, owner: String, repo: String, state: String, page: Int = 1): List<IssueItem> =
        withContext(Dispatchers.IO) {
            apiJson.decodeFromString<List<IssueItem>>(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/issues?state=$state&per_page=50&page=$page&sort=updated&direction=desc"))
                .filter { it.pullRequest == null }
        }

    suspend fun getIssue(token: String, owner: String, repo: String, number: Int): IssueItem =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/issues/$number")) }

    suspend fun listIssueComments(token: String, owner: String, repo: String, number: Int): List<IssueComment> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/issues/$number/comments?per_page=100")) }

    suspend fun createIssueComment(token: String, owner: String, repo: String, number: Int, body: String) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/issues/$number/comments", apiJson.encodeToString(CommentRequest(body)))
            Unit
        }

    suspend fun createIssue(token: String, owner: String, repo: String, req: CreateIssueRequest): IssueItem =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/issues", apiJson.encodeToString(req))) }

    suspend fun updateIssue(token: String, owner: String, repo: String, number: Int, req: UpdateStateRequest) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "PATCH", "${repoUrl(owner, repo)}/issues/$number", apiJson.encodeToString(req))
            Unit
        }

    suspend fun listPullReviewComments(token: String, owner: String, repo: String, number: Int): List<ReviewComment> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/pulls/$number/comments?per_page=100")) }

    suspend fun createPullReviewComment(token: String, owner: String, repo: String, number: Int, req: ReviewCommentRequest) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/pulls/$number/comments", apiJson.encodeToString(req)); Unit
        }

    suspend fun submitPullReview(token: String, owner: String, repo: String, number: Int, req: SubmitReviewRequest) =
        withContext(Dispatchers.IO) {
            executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/pulls/$number/reviews", apiJson.encodeToString(req)); Unit
        }

    /** Who last changed every line of [path] on [branch] (git blame). */
    suspend fun blame(token: String, owner: String, repo: String, branch: String, path: String): List<BlameRange> {
        val query = "query { repository(owner: ${q(owner)}, name: ${q(repo)}) { ref(qualifiedName: ${q("refs/heads/$branch")}) { target { ... on Commit { " +
            "blame(path: ${q(path)}) { ranges { startingLine endingLine commit { $commitFields } } } } } } } }"
        val data = graphql(token, query)
        val target = (((data["repository"] as? JsonObject)?.get("ref") as? JsonObject)?.get("target") as? JsonObject)
        val ranges = ((target?.get("blame") as? JsonObject)?.get("ranges") as? JsonArray) ?: return emptyList()
        return ranges.mapNotNull { r ->
            val o = r as? JsonObject ?: return@mapNotNull null
            val c = commitFrom(o["commit"] as? JsonObject) ?: return@mapNotNull null
            BlameRange((o["startingLine"] as? JsonPrimitive)?.intOrNull ?: 1, (o["endingLine"] as? JsonPrimitive)?.intOrNull ?: 1, c)
        }
    }

    /** Recursive tree of any commit. */
    suspend fun getTreeAt(token: String, owner: String, repo: String, commitSha: String): GitTreeResponse =
        withContext(Dispatchers.IO) { getRecursiveTree(token, owner, repo, getCommitTreeSha(token, owner, repo, commitSha)) }

    /** Creates a MERGE commit (several parents) from a complete tree and moves [branch] to it. */
    suspend fun createMergeCommit(
        token: String, owner: String, repo: String, branch: String,
        parents: List<String>, entries: List<CreateTreeEntry>, message: String,
        blobs: Map<String, String>
    ): String = withContext(Dispatchers.IO) {
        val blobUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/blobs"
        val all = ArrayList<CreateTreeEntry>(entries)
        for ((path, text) in blobs) {
            val b = apiJson.decodeFromString<CreateBlobResponse>(
                executeAuthorized(token, "POST", blobUrl, apiJson.encodeToString(CreateBlobRequest(Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP), "base64")))
            )
            val idx = all.indexOfFirst { it.path == path }
            val mode = if (idx >= 0) all[idx].mode else "100644"
            if (idx >= 0) all.removeAt(idx)
            all += CreateTreeEntry(path, mode, "blob", b.sha)
        }
        commitTreeReturningSha(token, owner, repo, branch, parents.first(), null, all, message, parents.drop(1))
    }

    // --- Compare, releases, tags ---

    suspend fun compare(token: String, owner: String, repo: String, base: String, head: String): CompareResult =
        withContext(Dispatchers.IO) {
            apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/compare/${Uri.encode(base)}...${Uri.encode(head)}?per_page=100"))
        }

    suspend fun listReleases(token: String, owner: String, repo: String): List<ReleaseItem> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/releases?per_page=30")) }

    suspend fun createRelease(token: String, owner: String, repo: String, req: CreateReleaseRequest): ReleaseItem =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/releases", apiJson.encodeToString(req))) }

    suspend fun deleteRelease(token: String, owner: String, repo: String, id: Long) =
        withContext(Dispatchers.IO) { executeAuthorized(token, "DELETE", "${repoUrl(owner, repo)}/releases/$id"); Unit }

    suspend fun listTags(token: String, owner: String, repo: String): List<TagItem> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/tags?per_page=50")) }

    suspend fun deleteTag(token: String, owner: String, repo: String, name: String) =
        withContext(Dispatchers.IO) { executeAuthorized(token, "DELETE", "${repoUrl(owner, repo)}/git/refs/tags/${encodeRepoPath(name)}"); Unit }

    // --- Repository info & settings ---

    suspend fun getRepoDetail(token: String, owner: String, repo: String): RepoDetail =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", repoUrl(owner, repo))) }

    suspend fun updateRepo(token: String, owner: String, repo: String, req: UpdateRepoRequest): RepoDetail =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "PATCH", repoUrl(owner, repo), apiJson.encodeToString(req))) }

    suspend fun transferRepo(token: String, owner: String, repo: String, newOwner: String) =
        withContext(Dispatchers.IO) { executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/transfer", apiJson.encodeToString(TransferRequest(newOwner))); Unit }

    suspend fun getActionsEnabled(token: String, owner: String, repo: String): Boolean =
        withContext(Dispatchers.IO) { apiJson.decodeFromString<ActionsPermission>(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/actions/permissions")).enabled }

    suspend fun setActionsEnabled(token: String, owner: String, repo: String, enabled: Boolean) =
        withContext(Dispatchers.IO) { executeAuthorized(token, "PUT", "${repoUrl(owner, repo)}/actions/permissions", apiJson.encodeToString(ActionsPermission(enabled))); Unit }

    /** Turns on GitHub Pages for [branch] (root folder); returns the site URL. A 409 means Pages was already on. */
    suspend fun enablePages(token: String, owner: String, repo: String, branch: String): String = withContext(Dispatchers.IO) {
        try {
            val body = apiJson.encodeToString(CreatePagesRequest(PagesSource(branch)))
            apiJson.decodeFromString<PagesInfo>(executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/pages", body)).htmlUrl
        } catch (e: GitHubApiException) {
            if (e.code != 409) throw e
            null
        } ?: apiJson.decodeFromString<PagesInfo>(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/pages")).htmlUrl
            ?: "https://${owner.lowercase()}.github.io/$repo/"
    }

    suspend fun setTopics(token: String, owner: String, repo: String, topics: List<String>) =
        withContext(Dispatchers.IO) { executeAuthorized(token, "PUT", "${repoUrl(owner, repo)}/topics", apiJson.encodeToString(TopicsRequest(topics))); Unit }

    suspend fun getLanguages(token: String, owner: String, repo: String): Map<String, Long> =
        withContext(Dispatchers.IO) { apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/languages")) }

    suspend fun listContributors(token: String, owner: String, repo: String): List<Contributor> =
        withContext(Dispatchers.IO) {
            try {
                apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/contributors?per_page=12"))
            } catch (e: GitHubApiException) {
                if (e.code == 204 || e.code == 404) emptyList() else throw e
            }
        }

    /** README as plain text, or null when the repository has none. */
    suspend fun getReadme(token: String, owner: String, repo: String, ref: String?): String? =
        withContext(Dispatchers.IO) {
            try {
                val q = if (ref.isNullOrBlank()) "" else "?ref=${Uri.encode(ref)}"
                val bytes = executeAuthorizedBytes(token, "${repoUrl(owner, repo)}/readme$q", "application/vnd.github.raw+json", 2_000_000, false)
                String(bytes, Charsets.UTF_8)
            } catch (e: GitHubApiException) {
                if (e.code == 404) null else throw e
            }
        }

    suspend fun isStarred(token: String, owner: String, repo: String): Boolean = withContext(Dispatchers.IO) {
        try {
            executeAuthorized(token, "GET", "$apiBase/user/starred/${Uri.encode(owner)}/${Uri.encode(repo)}")
            true
        } catch (e: GitHubApiException) {
            if (e.code == 404) false else throw e
        }
    }

    suspend fun setStarred(token: String, owner: String, repo: String, star: Boolean) = withContext(Dispatchers.IO) {
        executeAuthorized(token, if (star) "PUT" else "DELETE", "$apiBase/user/starred/${Uri.encode(owner)}/${Uri.encode(repo)}")
        Unit
    }

    suspend fun forkRepo(token: String, owner: String, repo: String): RepoDetail = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/forks", "{}"))
    }

    // --- GraphQL: last commit of many repositories / paths in ONE request ---

    private fun q(text: String): String = JsonPrimitive(text).toString()

    private suspend fun graphql(token: String, query: String): JsonObject = withContext(Dispatchers.IO) {
        val body = buildString { append("{\"query\":").append(q(query)).append("}") }
        val raw = executeAuthorized(token, "POST", "$apiBase/graphql", body)
        val root = apiJson.parseToJsonElement(raw).jsonObject
        val data = root["data"] as? JsonObject
        if (data == null) {
            val msg = ((root["errors"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
            throw GitHubApiException("GraphQL: ${msg ?: "no data returned"}", 200, "POST", "$apiBase/graphql", raw.take(2000))
        }
        data
    }

    private fun commitFrom(node: JsonObject?): CommitBrief? {
        node ?: return null
        val sha = (node["oid"] as? JsonPrimitive)?.contentOrNull ?: return null
        val author = node["author"] as? JsonObject
        return CommitBrief(
            sha = sha,
            message = (node["messageHeadline"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            date = (node["committedDate"] as? JsonPrimitive)?.contentOrNull,
            author = ((author?.get("user") as? JsonObject)?.get("login") as? JsonPrimitive)?.contentOrNull
                ?: (author?.get("name") as? JsonPrimitive)?.contentOrNull
        )
    }

    private val commitFields = "oid messageHeadline committedDate author { name user { login } }"

    /** fullName -> newest commit on the default branch. Repositories without commits are omitted. */
    suspend fun latestCommits(token: String, repos: List<Pair<String, String>>): Map<String, CommitBrief> {
        val out = HashMap<String, CommitBrief>()
        for (chunk in repos.chunked(40)) {
            val query = buildString {
                append("query {")
                chunk.forEachIndexed { i, (owner, name) ->
                    append(" r$i: repository(owner: ${q(owner)}, name: ${q(name)}) { defaultBranchRef { target { ... on Commit { $commitFields } } } }")
                }
                append(" }")
            }
            val data = graphql(token, query)
            chunk.forEachIndexed { i, (owner, name) ->
                val repo = data["r$i"] as? JsonObject
                val target = ((repo?.get("defaultBranchRef") as? JsonObject)?.get("target") as? JsonObject)
                commitFrom(target)?.let { out["$owner/$name"] = it }
            }
        }
        return out
    }

    /**
     * path -> last commit that touched it on [branch] (what GitHub shows next to every file).
     * An empty path means "the newest commit of the branch".
     */
    suspend fun pathCommits(token: String, owner: String, repo: String, branch: String, paths: List<String>): Map<String, CommitBrief> {
        val out = HashMap<String, CommitBrief>()
        for (chunk in paths.chunked(25)) {
            val query = buildString {
                append("query { repository(owner: ${q(owner)}, name: ${q(repo)}) { ref(qualifiedName: ${q("refs/heads/$branch")}) { target { ... on Commit {")
                chunk.forEachIndexed { i, p ->
                    val args = if (p.isEmpty()) "first: 1" else "first: 1, path: ${q(p)}"
                    append(" p$i: history($args) { nodes { $commitFields } }")
                }
                append(" } } } } }")
            }
            val data = graphql(token, query)
            val target = (((data["repository"] as? JsonObject)?.get("ref") as? JsonObject)?.get("target") as? JsonObject)
            chunk.forEachIndexed { i, p ->
                val node = (((target?.get("p$i") as? JsonObject)?.get("nodes") as? JsonArray)?.firstOrNull() as? JsonObject)
                commitFrom(node)?.let { out[p] = it }
            }
        }
        return out
    }

    // --- Notifications, organisations, gists ---

    suspend fun listNotifications(token: String, all: Boolean = false): List<NotificationItem> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "$apiBase/notifications?per_page=50" + if (all) "&all=true" else ""))
    }

    suspend fun markNotificationRead(token: String, id: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "PATCH", "$apiBase/notifications/threads/${Uri.encode(id)}", "{}"); Unit
    }

    suspend fun markAllNotificationsRead(token: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "PUT", "$apiBase/notifications", "{}"); Unit
    }

    suspend fun listOrgs(token: String): List<OrgItem> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "$apiBase/user/orgs?per_page=100"))
    }

    suspend fun listOrgRepos(token: String, org: String): List<GitHubRepo> = withContext(Dispatchers.IO) {
        val all = mutableListOf<GitHubRepo>()
        for (page in 1..5) {
            val batch = apiJson.decodeFromString<List<GitHubRepo>>(
                executeAuthorized(token, "GET", "$apiBase/orgs/${Uri.encode(org)}/repos?per_page=100&page=$page&sort=pushed&type=all")
            )
            all += batch
            if (batch.size < 100) break
        }
        all
    }

    suspend fun listGists(token: String): List<GistItem> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "$apiBase/gists?per_page=50"))
    }

    suspend fun getGist(token: String, id: String): GistItem = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "$apiBase/gists/${Uri.encode(id)}"))
    }

    suspend fun createGist(token: String, req: CreateGistRequest): GistItem = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "POST", "$apiBase/gists", apiJson.encodeToString(req)))
    }

    suspend fun updateGistFile(token: String, id: String, filename: String, content: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "PATCH", "$apiBase/gists/${Uri.encode(id)}", apiJson.encodeToString(mapOf("files" to mapOf(filename to GistFileContent(content))))); Unit
    }

    suspend fun deleteGist(token: String, id: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "DELETE", "$apiBase/gists/${Uri.encode(id)}"); Unit
    }

    // --- Repository management: labels, milestones, collaborators, security, secrets ---

    suspend fun listLabels(token: String, owner: String, repo: String): List<LabelFull> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/labels?per_page=100"))
    }

    suspend fun createLabel(token: String, owner: String, repo: String, req: CreateLabelRequest) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/labels", apiJson.encodeToString(req)); Unit
    }

    suspend fun deleteLabel(token: String, owner: String, repo: String, name: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "DELETE", "${repoUrl(owner, repo)}/labels/${Uri.encode(name)}"); Unit
    }

    suspend fun listMilestones(token: String, owner: String, repo: String): List<Milestone> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/milestones?state=all&per_page=50"))
    }

    suspend fun createMilestone(token: String, owner: String, repo: String, req: CreateMilestoneRequest) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "POST", "${repoUrl(owner, repo)}/milestones", apiJson.encodeToString(req)); Unit
    }

    suspend fun setMilestoneState(token: String, owner: String, repo: String, number: Int, open: Boolean) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "PATCH", "${repoUrl(owner, repo)}/milestones/$number", apiJson.encodeToString(UpdateStateRequest(state = if (open) "open" else "closed"))); Unit
    }

    suspend fun deleteMilestone(token: String, owner: String, repo: String, number: Int) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "DELETE", "${repoUrl(owner, repo)}/milestones/$number"); Unit
    }

    suspend fun listCollaborators(token: String, owner: String, repo: String): List<Collaborator> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/collaborators?per_page=100"))
    }

    suspend fun addCollaborator(token: String, owner: String, repo: String, user: String, permission: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "PUT", "${repoUrl(owner, repo)}/collaborators/${Uri.encode(user)}", apiJson.encodeToString(CollaboratorRequest(permission))); Unit
    }

    suspend fun removeCollaborator(token: String, owner: String, repo: String, user: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "DELETE", "${repoUrl(owner, repo)}/collaborators/${Uri.encode(user)}"); Unit
    }

    suspend fun listSecurityAlerts(token: String, owner: String, repo: String): List<SecurityAlert> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/dependabot/alerts?state=open&per_page=50"))
    }

    suspend fun listSecretNames(token: String, owner: String, repo: String): List<SecretName> = withContext(Dispatchers.IO) {
        apiJson.decodeFromString<SecretsResponse>(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/actions/secrets?per_page=100")).secrets
    }

    suspend fun deleteSecret(token: String, owner: String, repo: String, name: String) = withContext(Dispatchers.IO) {
        executeAuthorized(token, "DELETE", "${repoUrl(owner, repo)}/actions/secrets/${Uri.encode(name)}"); Unit
    }

    /** Raw JSON of a branch protection rule, or null when the branch is not protected / not visible. */
    suspend fun getBranchProtection(token: String, owner: String, repo: String, branch: String): ProtectionInfo? = withContext(Dispatchers.IO) {
        try {
            apiJson.decodeFromString<ProtectionInfo>(executeAuthorized(token, "GET", "${repoUrl(owner, repo)}/branches/${encodeRepoPath(branch)}/protection"))
        } catch (e: GitHubApiException) {
            if (e.code == 404) null else throw e
        }
    }

    // --- Downloads (single file, folders, whole repository) ---

    /** Raw bytes of a single file (works for files up to 100 MB). */
    suspend fun downloadFile(
        token: String,
        owner: String,
        repo: String,
        path: String,
        ref: String,
        maxBytes: Int = 100_000_000
    ): ByteArray = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/contents/${encodeRepoPath(path)}?ref=${Uri.encode(ref)}"
        executeAuthorizedBytes(token, url, "application/vnd.github.raw+json", maxBytes, keepTail = false)
    }

    /** Selection used to build a ZIP out of repository paths. */
    data class ZipSelection(val path: String, val isDir: Boolean)

    /** Streams every file of [ref] to [onFile] (path without the archive's top folder). Files above [maxFileBytes] are skipped. */
    suspend fun readArchive(
        token: String, owner: String, repo: String, ref: String,
        maxFileBytes: Int = 25_000_000,
        onFile: (path: String, bytes: ByteArray) -> Unit
    ) = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/zipball/${encodeRepoPath(ref)}"
        streamAuthorized(token, url, "application/vnd.github+json") { input ->
            val zip = ZipInputStream(input)
            val buffer = ByteArray(32 * 1024)
            var entry = zip.nextEntry
            while (entry != null) {
                val rel = entry.name.substringAfter('/', "")
                if (!entry.isDirectory && rel.isNotEmpty()) {
                    val bos = ByteArrayOutputStream()
                    var tooBig = false
                    var n = zip.read(buffer)
                    while (n >= 0) {
                        if (!tooBig) { bos.write(buffer, 0, n); if (bos.size() > maxFileBytes) { tooBig = true; bos.reset() } }
                        n = zip.read(buffer)
                    }
                    if (!tooBig) onFile(rel, bos.toByteArray())
                }
                entry = zip.nextEntry
            }
        }
    }

    /**
     * Streams the repository archive at [ref] into [out]. With [selections] empty the
     * original GitHub archive is copied as-is; otherwise a new ZIP containing only the
     * selected files/folders (keeping their names) is produced.
     */
    suspend fun exportZip(
        token: String,
        owner: String,
        repo: String,
        ref: String,
        selections: List<ZipSelection>,
        out: OutputStream,
        onEntry: (String) -> Unit = {}
    ): Int = withContext(Dispatchers.IO) {
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/zipball/${encodeRepoPath(ref)}"
        var count = 0
        streamAuthorized(token, url, "application/vnd.github+json") { input ->
            if (selections.isEmpty()) {
                input.copyTo(out)
                count = 1
            } else {
                val zipIn = ZipInputStream(input)
                val zipOut = ZipOutputStream(out)
                val cleaned = selections.map { ZipSelection(it.path.trim('/'), it.isDir) }
                val buffer = ByteArray(16 * 1024)
                var entry = zipIn.nextEntry
                while (entry != null) {
                    val rel = entry.name.substringAfter('/', "")
                    if (!entry.isDirectory && rel.isNotEmpty()) {
                        val match = cleaned.firstOrNull { sel ->
                            if (sel.isDir) rel.startsWith(sel.path + "/") else rel == sel.path
                        }
                        if (match != null) {
                            val parent = match.path.substringBeforeLast('/', "")
                            val outName = if (parent.isEmpty()) rel else rel.removePrefix("$parent/")
                            zipOut.putNextEntry(ZipEntry(outName))
                            var n = zipIn.read(buffer)
                            while (n >= 0) {
                                zipOut.write(buffer, 0, n)
                                n = zipIn.read(buffer)
                            }
                            zipOut.closeEntry()
                            onEntry(rel)
                            count++
                        }
                    }
                    entry = zipIn.nextEntry
                }
                zipOut.finish()
                zipOut.flush()
            }
        }
        if (selections.isNotEmpty() && count == 0) {
            throw GitHubApiException("Nothing to download: the selected paths were not found on '$ref'.")
        }
        count
    }

    // --- Repository snapshot (powers file-name search, content search and replace) ---

    /**
     * Downloads the branch as one archive and keeps all text files in memory. A single request
     * is far cheaper than fetching blobs one by one and gives consistent results for a given commit.
     */
    suspend fun loadSnapshot(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        maxFileBytes: Int = 1_000_000,
        maxTotalBytes: Long = 80_000_000L,
        onProgress: (filesRead: Int) -> Unit = {}
    ): RepoSnapshot = withContext(Dispatchers.IO) {
        val headSha = try {
            getBranchHeadSha(token, owner, repo, branch)
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 409) {
                throw GitHubApiException("Branch '$branch' has no commits yet, nothing to search.", e.code)
            }
            throw e
        }
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/zipball/$headSha"
        val files = ArrayList<SnapshotFile>()
        var skippedBinary = 0
        var skippedLarge = 0
        var total = 0L
        streamAuthorized(token, url, "application/vnd.github+json") { input ->
            val zip = ZipInputStream(input)
            val buffer = ByteArray(32 * 1024)
            var entry = zip.nextEntry
            while (entry != null) {
                val rel = entry.name.substringAfter('/', "")
                if (!entry.isDirectory && rel.isNotEmpty()) {
                    val bos = ByteArrayOutputStream()
                    var size = 0L
                    var tooLarge = false
                    var n = zip.read(buffer)
                    while (n >= 0) {
                        size += n
                        if (!tooLarge) {
                            if (size > maxFileBytes || total + size > maxTotalBytes) {
                                tooLarge = true
                                bos.reset()
                            } else {
                                bos.write(buffer, 0, n)
                            }
                        }
                        n = zip.read(buffer)
                    }
                    var text: String? = null
                    if (tooLarge) {
                        skippedLarge++
                    } else {
                        val bytes = bos.toByteArray()
                        text = decodeTextOrNull(bytes)
                        if (text == null) skippedBinary++ else total += bytes.size
                    }
                    files += SnapshotFile(path = rel, size = size, text = text)
                    if (files.size % 50 == 0) onProgress(files.size)
                }
                entry = zip.nextEntry
            }
        }
        onProgress(files.size)
        RepoSnapshot(
            repoFullName = "$owner/$repo",
            branch = branch,
            headSha = headSha,
            files = files.sortedBy { it.path.lowercase() },
            skippedBinary = skippedBinary,
            skippedLarge = skippedLarge
        )
    }

    /**
     * Commits [changes] (path -> new full text) as ONE commit on [branch]. The commit is built on
     * [expectedHeadSha]; if the branch moved in the meantime GitHub rejects the update instead of
     * silently overwriting newer work.
     */
    suspend fun commitTextChanges(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        expectedHeadSha: String,
        changes: Map<String, String>,
        commitMessage: String,
        onProgress: (done: Int, total: Int, path: String) -> Unit = { _, _, _ -> }
    ): String = withContext(Dispatchers.IO) {
        if (changes.isEmpty()) throw GitHubApiException("There are no changes to commit.")
        val baseTreeSha = getCommitTreeSha(token, owner, repo, expectedHeadSha)
        val modes = runCatching {
            getRecursiveTree(token, owner, repo, baseTreeSha).tree
                .filter { it.type == "blob" }
                .associate { it.path to it.mode }
        }.getOrDefault(emptyMap())

        val entries = ArrayList<CreateTreeEntry>(changes.size)
        var done = 0
        for ((path, text) in changes) {
            onProgress(done, changes.size, path)
            val blobUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/blobs"
            val blob = apiJson.decodeFromString<CreateBlobResponse>(
                executeAuthorized(
                    token, "POST", blobUrl,
                    apiJson.encodeToString(
                        CreateBlobRequest(
                            content = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP),
                            encoding = "base64"
                        )
                    )
                )
            )
            entries += CreateTreeEntry(path = path, mode = modes[path] ?: "100644", type = "blob", sha = blob.sha)
            done++
            onProgress(done, changes.size, path)
        }
        commitTreeReturningSha(token, owner, repo, branch, expectedHeadSha, baseTreeSha, entries, commitMessage)
    }

    // --- Git Data Low-Level Helpers ---

    private fun getBranchHeadSha(
        token: String,
        owner: String,
        repo: String,
        branch: String
    ): String {
        val encodedBranch = encodeRepoPath(branch)
        val getRefUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/ref/heads/$encodedBranch"
        return apiJson.decodeFromString<GitRefResponse>(
            executeAuthorized(token, "GET", getRefUrl)
        ).objectRef.sha
    }

    private fun getCommitTreeSha(
        token: String,
        owner: String,
        repo: String,
        commitSha: String
    ): String {
        val commitUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/commits/$commitSha"
        return apiJson.decodeFromString<GitCommitResponse>(
            executeAuthorized(token, "GET", commitUrl)
        ).tree.sha
    }

    private fun getRecursiveTree(
        token: String,
        owner: String,
        repo: String,
        treeSha: String
    ): GitTreeResponse {
        val treeUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/trees/$treeSha?recursive=1"
        return apiJson.decodeFromString(executeAuthorized(token, "GET", treeUrl))
    }

    private fun commitTreeAndUpdateBranch(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        headCommitSha: String,
        baseTreeSha: String?,
        entries: List<CreateTreeEntry>,
        commitMessage: String
    ) {
        commitTreeReturningSha(token, owner, repo, branch, headCommitSha, baseTreeSha, entries, commitMessage)
    }

    private fun commitTreeReturningSha(
        token: String, owner: String, repo: String, branch: String, headCommitSha: String, baseTreeSha: String?,
        entries: List<CreateTreeEntry>, commitMessage: String, extraParents: List<String> = emptyList()
    ): String = commitTreeReturningShas(token, owner, repo, branch, headCommitSha, baseTreeSha, entries, commitMessage, extraParents).first

    /** Returns (new commit sha, new tree sha). */
    private fun commitTreeReturningShas(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        headCommitSha: String,
        baseTreeSha: String?,
        entries: List<CreateTreeEntry>,
        commitMessage: String,
        extraParents: List<String> = emptyList()
    ): Pair<String, String> {
        val createTreeUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/trees"
        val newTreeResp = apiJson.decodeFromString<GitTreeResponse>(
            executeAuthorized(
                token,
                "POST",
                createTreeUrl,
                apiJson.encodeToString(CreateTreeRequest(baseTree = baseTreeSha, tree = entries))
            )
        )

        val createCommitUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/commits"
        val newCommitResp = apiJson.decodeFromString<GitCommitResponse>(
            executeAuthorized(
                token,
                "POST",
                createCommitUrl,
                apiJson.encodeToString(
                    CreateCommitRequest(
                        message = commitMessage,
                        tree = newTreeResp.sha,
                        parents = listOf(headCommitSha) + extraParents
                    )
                )
            )
        )

        // IMPORTANT: GitHub Update Reference endpoint uses PLURAL "/git/refs/heads/..."
        val encodedBranch = encodeRepoPath(branch)
        val patchRefUrl = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/git/refs/heads/$encodedBranch"
        executeAuthorized(
            token,
            "PATCH",
            patchRefUrl,
            apiJson.encodeToString(UpdateRefRequest(sha = newCommitResp.sha, force = false))
        )
        return newCommitResp.sha to newTreeResp.sha
    }

    private fun getFileShaOrNull(
        token: String,
        owner: String,
        repo: String,
        path: String,
        branch: String?
    ): String? {
        val encodedPath = encodeRepoPath(path)
        val refQuery = if (!branch.isNullOrBlank()) "?ref=${Uri.encode(branch)}" else ""
        val url = "$apiBase/repos/${Uri.encode(owner)}/${Uri.encode(repo)}/contents/$encodedPath$refQuery"
        return try {
            val raw = executeAuthorized(token, "GET", url)
            if (raw.trim().startsWith("{")) {
                apiJson.decodeFromString<GitHubContentItem>(raw).sha
            } else {
                null
            }
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 409) null else throw e
        }
    }

    private fun baseRequest(token: String, url: String, accept: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "GitUploader-Android/3.0")

    private inline fun <T> guardNetwork(method: String, url: String, block: () -> T): T {
        try {
            return block()
        } catch (e: GitHubApiException) {
            throw e
        } catch (e: IOException) {
            throw GitHubApiException(
                message = "Network error [$method ${url.removePrefix(apiBase).substringBefore("?")}]: ${e.message ?: e.javaClass.simpleName}",
                code = 0,
                method = method,
                url = url,
                hint = "Check your internet connection and try again.",
                cause = e
            )
        }
    }

    private fun trackRateLimit(response: Response) {
        val limit = response.header("x-ratelimit-limit")?.toIntOrNull()
        val remaining = response.header("x-ratelimit-remaining")?.toIntOrNull()
        val reset = response.header("x-ratelimit-reset")?.toLongOrNull()
        if (limit != null && remaining != null && reset != null) {
            lastRateLimit = RateLimitInfo(limit, remaining, reset)
        }
    }

    private fun isRetryable(method: String, url: String) =
        method == "GET" || url.endsWith("/git/blobs") || url.endsWith("/git/trees") || url.endsWith("/git/commits")

    /**
     * Runs the request and transparently retries transient failures (5xx, dropped connections, secondary rate
     * limits, and edge-proxy "malformed request" 400s that carry no JSON body). Only idempotent calls are retried.
     */
    private fun executeAuthorized(
        token: String,
        method: String,
        url: String,
        jsonBody: String? = null
    ): String {
        var attempt = 0
        while (true) {
            try {
                return executeOnce(token, method, url, jsonBody)
            } catch (e: GitHubApiException) {
                val body = e.responseBody.orEmpty()
                val malformed = e.code == 400 && !body.trimStart().startsWith("{")
                val secondary = (e.code == 403 || e.code == 429) && (body.contains("secondary", true) || body.contains("abuse", true) || e.code == 429)
                val transient = e.code in 500..599 || e.code == 0 || malformed || secondary
                if (!transient || attempt >= 3 || !isRetryable(method, url)) throw e
                attempt++
                client.connectionPool.evictAll()
                try { Thread.sleep(if (secondary) 8_000L * attempt else 700L * (1L shl attempt)) } catch (_: InterruptedException) { throw e }
            }
        }
    }

    private fun executeOnce(
        token: String,
        method: String,
        url: String,
        jsonBody: String? = null
    ): String = guardNetwork(method, url) {
        val builder = baseRequest(token, url, "application/vnd.github+json")

        val body = jsonBody?.toRequestBody(jsonMediaType)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(body ?: "".toRequestBody(jsonMediaType))
            "PUT" -> builder.put(body ?: "".toRequestBody(jsonMediaType))
            "PATCH" -> builder.patch(body ?: "".toRequestBody(jsonMediaType))
            "DELETE" -> if (body != null) builder.delete(body) else builder.delete()
        }

        client.newCall(builder.build()).execute().use { response ->
            trackRateLimit(response)
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw buildFailure(response, raw, method, url)
            raw
        }
    }

    /** GET returning bytes (follows redirects). Keeps the first or last [maxBytes] when larger. */
    private fun executeAuthorizedBytes(
        token: String,
        url: String,
        accept: String,
        maxBytes: Int,
        keepTail: Boolean
    ): ByteArray = guardNetwork("GET", url) {
        val request = baseRequest(token, url, accept).get().build()
        client.newCall(request).execute().use { response ->
            trackRateLimit(response)
            if (!response.isSuccessful) {
                throw buildFailure(response, response.body?.string().orEmpty(), "GET", url)
            }
            val input = response.body?.byteStream() ?: return@use ByteArray(0)
            readLimited(input, maxBytes, keepTail)
        }
    }

    /** Streams a successful GET body to [consume] (redirects are followed by OkHttp). */
    private fun streamAuthorized(
        token: String,
        url: String,
        accept: String,
        consume: (InputStream) -> Unit
    ) {
        guardNetwork("GET", url) {
            val request = baseRequest(token, url, accept).get().build()
            val streamClient = client.newBuilder().readTimeout(180, TimeUnit.SECONDS).build()
            streamClient.newCall(request).execute().use { response ->
                trackRateLimit(response)
                if (!response.isSuccessful) {
                    throw buildFailure(response, response.body?.string().orEmpty(), "GET", url)
                }
                val input = response.body?.byteStream()
                    ?: throw GitHubApiException("Empty response body.", response.code, "GET", url)
                consume(input)
            }
        }
    }

    private fun readLimited(input: InputStream, max: Int, keepTail: Boolean): ByteArray {
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var n = input.read(buf)
        while (n >= 0) {
            bos.write(buf, 0, n)
            if (bos.size() > max * 2) {
                // Compact so memory stays bounded for huge logs.
                val all = bos.toByteArray()
                bos.reset()
                if (keepTail) bos.write(all, all.size - max, max) else {
                    bos.write(all, 0, max)
                    return bos.toByteArray()
                }
            }
            n = input.read(buf)
        }
        val all = bos.toByteArray()
        return when {
            all.size <= max -> all
            keepTail -> all.copyOfRange(all.size - max, all.size)
            else -> all.copyOfRange(0, max)
        }
    }

    private fun decodeTextOrNull(bytes: ByteArray): String? {
        val probe = minOf(bytes.size, 8000)
        for (i in 0 until probe) if (bytes[i] == 0.toByte()) return null
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun buildFailure(response: Response, raw: String, method: String, url: String): GitHubApiException {
        val code = response.code
        val json: JsonObject? = runCatching { apiJson.parseToJsonElement(raw).jsonObject }.getOrNull()
        val extracted = (json?.get("message") as? JsonPrimitive)?.contentOrNull
        val doc = (json?.get("documentation_url") as? JsonPrimitive)?.contentOrNull
        val errorsText = (json?.get("errors") as? JsonArray)?.mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull
                is JsonObject -> (el["message"] as? JsonPrimitive)?.contentOrNull
                    ?: listOfNotNull(
                        (el["resource"] as? JsonPrimitive)?.contentOrNull,
                        (el["field"] as? JsonPrimitive)?.contentOrNull,
                        (el["code"] as? JsonPrimitive)?.contentOrNull
                    ).joinToString(" ")
                else -> null
            }
        }?.filter { it.isNotBlank() }?.joinToString("; ")

        val remaining = response.header("x-ratelimit-remaining")?.toIntOrNull()
        val reset = response.header("x-ratelimit-reset")?.toLongOrNull()
        val granted = response.header("x-oauth-scopes")
        val needed = response.header("x-accepted-oauth-scopes")
        val requestId = response.header("x-github-request-id")

        val endpoint = url.removePrefix(apiBase).substringBefore("?")
        val msg = buildString {
            append("GitHub API ($code) [$method $endpoint]")
            if (!extracted.isNullOrBlank()) append(": ").append(extracted)
            if (!errorsText.isNullOrBlank()) append(" — ").append(errorsText)
        }

        val rateLimited = code == 429 || (code == 403 && remaining == 0) ||
            (extracted?.contains("rate limit", ignoreCase = true) == true)
        val hint = when {
            rateLimited -> {
                val mins = reset?.let { ((it - System.currentTimeMillis() / 1000) / 60).coerceAtLeast(0) }
                "GitHub rate limit reached." + (mins?.let { " It resets in about $it min." } ?: " Wait a moment and retry.")
            }
            code == 400 && !raw.trimStart().startsWith("{") ->
                "The request was rejected by GitHub's front-end before reaching the API (very large file, huge payload or an unstable connection). It was retried automatically. Try again on Wi‑Fi, or commit fewer / smaller files at a time."
            code == 401 -> "The token is invalid, expired or revoked. Sign out and sign in again with a valid token."
            code == 403 -> "The token is not allowed to do this." +
                (if (!needed.isNullOrBlank()) " Required scope: $needed." else "") +
                (if (!granted.isNullOrBlank()) " Granted scopes: $granted." else "") +
                " For GitHub Actions use the 'repo' and 'workflow' scopes (fine-grained tokens: grant Actions/Contents access)."
            code == 404 -> if (method == "GET") {
                "Not found. The path/branch may not exist, or the token cannot see this private repository (needs the 'repo' scope)."
            } else {
                "Not found. Ensure the token has write access (repo/workflow scope) and that the repository/branch exists."
            }
            code == 409 -> "Conflict. The repository may be empty, or the file changed since you opened it. Refresh and try again."
            code == 410 -> "This resource is gone (for example expired logs or a disabled feature)."
            code == 422 -> "Validation failed. Common causes: the name already exists, the branch moved (not a fast-forward) or invalid input."
            code >= 500 -> "GitHub is having problems. Try again in a few minutes."
            else -> null
        }
        return GitHubApiException(
            message = msg,
            code = code,
            method = method,
            url = url,
            responseBody = raw.take(8000).ifBlank { null },
            requestId = requestId,
            documentationUrl = doc,
            grantedScopes = granted,
            neededScopes = needed,
            rateLimitRemaining = remaining,
            rateLimitResetEpochSec = reset,
            hint = hint
        )
    }

    private fun encodeRepoPath(path: String): String {
        return path.split("/")
            .filter { it.isNotEmpty() }
            .joinToString("/") { Uri.encode(it) }
    }

    private fun joinRepoPath(prefix: String, relative: String): String {
        val cleanPrefix = prefix.trim('/')
        val cleanRel = relative.trim('/')
        return when {
            cleanPrefix.isEmpty() -> cleanRel
            cleanRel.isEmpty() -> cleanPrefix
            else -> "$cleanPrefix/$cleanRel"
        }
    }

}
