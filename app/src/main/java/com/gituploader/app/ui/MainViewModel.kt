package com.gituploader.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gituploader.app.data.DeviceCodeResponse
import com.gituploader.app.data.GitHubApiClient
import com.gituploader.app.data.GitHubApiException
import com.gituploader.app.data.GitHubCommitSummary
import com.gituploader.app.data.GitHubContentItem
import com.gituploader.app.data.GitHubRepo
import com.gituploader.app.data.CreateIssueRequest
import com.gituploader.app.data.CreatePullRequest
import com.gituploader.app.data.CreateReleaseRequest
import com.gituploader.app.data.UpdateRepoRequest
import com.gituploader.app.data.UpdateStateRequest
import com.gituploader.app.data.LocalFileReader
import com.gituploader.app.data.GitTreeResponse
import com.gituploader.app.data.OpenedFile
import com.gituploader.app.data.SettingsStore
import com.gituploader.app.data.EditorSettings
import com.gituploader.app.ui.editor.DocKind
import com.gituploader.app.ui.editor.PendingDelete
import com.gituploader.app.ui.editor.PendingMove
import com.gituploader.app.ui.editor.TabDoc
import com.gituploader.app.ui.editor.effectiveTree
import com.gituploader.app.ui.editor.Workspace
import com.gituploader.app.data.AppSettings
import com.gituploader.app.data.CommitBrief
import com.gituploader.app.util.AppUpdater
import com.gituploader.app.util.TimeUtil
import com.gituploader.app.data.CreateTreeEntry
import com.gituploader.app.data.GitTreeEntry
import com.gituploader.app.data.ReviewCommentRequest
import com.gituploader.app.data.ReviewDraftComment
import com.gituploader.app.data.SubmitReviewRequest
import com.gituploader.app.data.CreateGistRequest
import com.gituploader.app.data.GitHubBranch
import com.gituploader.app.data.BranchCommitRef
import com.gituploader.app.data.OfflineMeta
import com.gituploader.app.data.OfflineStore
import com.gituploader.app.data.GitHubUser
import com.gituploader.app.data.CreateLabelRequest
import com.gituploader.app.data.CreateMilestoneRequest
import com.gituploader.app.data.GistFileContent
import com.gituploader.app.data.GistItem
import com.gituploader.app.data.NotificationItem
import com.gituploader.app.data.RepoDetail
import com.gituploader.app.data.RepoOwner
import com.gituploader.app.util.GhLink
import com.gituploader.app.util.GitHubLinks
import com.gituploader.app.util.Merge3
import com.gituploader.app.util.EditorOps
import com.gituploader.app.util.GitHash
import com.gituploader.app.util.CommitMessage
import com.gituploader.app.util.RepoHealth
import com.gituploader.app.util.ImportFix
import com.gituploader.app.util.HistoryScan
import com.gituploader.app.util.BuildWatch
import com.gituploader.app.util.Definitions
import com.gituploader.app.util.formatFileSize
import com.gituploader.app.util.ProjectCheck
import com.gituploader.app.util.SecretScanner
import com.gituploader.app.util.SigningSetup
import com.gituploader.app.data.RepoSnapshot
import com.gituploader.app.data.SavedFile
import com.gituploader.app.data.SearchOptions
import com.gituploader.app.data.SnapshotFile
import com.gituploader.app.data.StagedUploadItem
import com.gituploader.app.data.TokenStore
import com.gituploader.app.data.WorkflowArtifact
import com.gituploader.app.data.WorkflowDef
import com.gituploader.app.data.WorkflowRun
import com.gituploader.app.util.FileSaver
import com.gituploader.app.util.SearchEngine
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

@Serializable
private data class DraftDoc(val path: String, val isNew: Boolean, val sha: String? = null, val original: String = "", val text: String = "", val originPath: String? = null, val caret: Int = 0)

@Serializable
private data class DraftDelete(val path: String, val sha: String, val size: Long = 0)

@Serializable
private data class DraftMove(val to: String, val from: String, val sha: String, val size: Long = 0)

@Serializable
private data class DraftFile(
    val repo: String, val branch: String, val docs: List<DraftDoc>,
    val adds: Map<String, String> = emptyMap(), val deletes: List<DraftDelete> = emptyList(), val moves: List<DraftMove> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val tokenStore = TokenStore(application)
    private val settingsStore = SettingsStore(application)
    private val offlineStore = OfflineStore(application)

    /** Open editor tabs. Lives outside the StateFlow so typing stays fast. */
    val workspace = Workspace()
    private var workspaceRepo: String? = null
    private val api = GitHubApiClient().also { com.gituploader.app.data.installBlobCache(File(getApplication<Application>().filesDir, "blob-cache.tsv")) }

    private val _uiState = MutableStateFlow(AppUiState(savedClientId = tokenStore.getClientId(), settings = settingsStore.load(), appSettings = settingsStore.loadApp().also { }, offlineList = offlineStore.list(), locked = settingsStore.loadApp().appLock, accounts = tokenStore.accounts()))
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private var cachedToken: String? = null
    private var oauthPollJob: Job? = null
    private var searchJob: Job? = null
    private var commitJob: Job? = null
    private var nextId = 1L

    /** Full repository archive kept in memory for search & replace (not part of UI state: it is big). */
    private var snapshot: RepoSnapshot? = null
    private var postOpen: (() -> Unit)? = null
    private var pendingLink: String? = null
    private var pendingShare: Pair<String?, List<Uri>>? = null

    init {
        restoreSession()
        if (_uiState.value.appSettings.notifications) try { com.gituploader.app.util.NotifyScheduler.schedule(application) } catch (_: Exception) { }
    }

    // ---------------------------------------------------------------------------------------------
    // Infrastructure: token, ids, activity log, error reporting
    // ---------------------------------------------------------------------------------------------

    private fun token(): String? = cachedToken ?: tokenStore.getToken().also { cachedToken = it }

    private fun newId(): Long = nextId++

    private class Ctx(val token: String, val repo: GitHubRepo, val branch: String, val state: AppUiState) {
        val owner: String get() = repo.owner.login
        val name: String get() = repo.name
    }

    private fun ctx(): Ctx? {
        val t = token() ?: return null
        val s = _uiState.value
        val r = s.selectedRepo ?: return null
        return Ctx(t, r, s.selectedBranch, s)
    }

    private fun prependActivity(entry: ActivityEntry) {
        _uiState.update { it.copy(activity = (listOf(entry) + it.activity).take(300)) }
    }

    /** Records a success in the activity log and shows [snackText] (defaults to [title]). */
    private fun success(
        title: String,
        detail: String? = null,
        commitSha: String? = null,
        saved: SavedFile? = null,
        snackText: String = title
    ) {
        val s = _uiState.value
        val url = if (commitSha != null && s.selectedRepo != null) {
            "https://github.com/${s.selectedRepo.fullName}/commit/$commitSha"
        } else null
        val entry = ActivityEntry(
            id = newId(),
            timeMillis = System.currentTimeMillis(),
            kind = ActivityKind.SUCCESS,
            title = title,
            detail = detail,
            repo = s.selectedRepo?.fullName,
            branch = if (s.selectedRepo != null) s.selectedBranch else null,
            commitSha = commitSha,
            url = url
        )
        _uiState.update {
            it.copy(
                activity = (listOf(entry) + it.activity).take(300),
                snack = SnackEvent(entry.id, snackText, isError = false, saved = saved)
            )
        }
    }

    fun showMessage(text: String) = info(text)

    private fun info(text: String) {
        _uiState.update { it.copy(snack = SnackEvent(newId(), text, isError = false)) }
    }

    /** Logs a failure with every detail we have and shows a snackbar with a "Details" action. */
    private fun reportError(title: String, e: Throwable, authFailure: Boolean = false) {
        if (e is CancellationException) throw e
        val s = _uiState.value
        val api = e as? GitHubApiException
        val err = AppError(
            id = newId(),
            timeMillis = System.currentTimeMillis(),
            title = title,
            message = e.message ?: e.javaClass.simpleName,
            exceptionType = e.javaClass.name,
            code = api?.code ?: 0,
            method = api?.method,
            url = api?.url,
            requestId = api?.requestId,
            hint = api?.hint,
            responseBody = api?.responseBody,
            documentationUrl = api?.documentationUrl,
            grantedScopes = api?.grantedScopes,
            neededScopes = api?.neededScopes,
            rateLimitRemaining = api?.rateLimitRemaining,
            rateLimitResetEpochSec = api?.rateLimitResetEpochSec,
            stackTop = e.stackTrace.take(8).joinToString("\n") { "  at $it" }.ifBlank { null },
            repo = s.selectedRepo?.fullName,
            branch = if (s.selectedRepo != null) s.selectedBranch else null
        )
        val entry = ActivityEntry(
            id = err.id,
            timeMillis = err.timeMillis,
            kind = ActivityKind.ERROR,
            title = title,
            detail = err.message,
            repo = err.repo,
            branch = err.branch,
            error = err
        )
        val shortText = (title + ": " + err.message).let { if (it.length > 180) it.take(177) + "…" else it }
        _uiState.update {
            it.copy(
                activity = (listOf(entry) + it.activity).take(300),
                unreadErrors = it.unreadErrors + 1,
                snack = SnackEvent(err.id, shortText, isError = true, errorId = err.id),
                authError = if (authFailure) err.message else it.authError
            )
        }
    }

    fun consumeSnack(id: Long) {
        _uiState.update { if (it.snack?.id == id) it.copy(snack = null) else it }
    }

    fun showErrorDetail(errorId: Long) {
        val err = _uiState.value.activity.firstOrNull { it.error?.id == errorId }?.error ?: return
        _uiState.update { it.copy(errorDetail = err) }
    }

    fun showErrorDetail(err: AppError) {
        _uiState.update { it.copy(errorDetail = err) }
    }

    fun dismissErrorDetail() {
        _uiState.update { it.copy(errorDetail = null) }
    }

    fun openActivityLog() {
        _uiState.update { it.copy(showActivityLog = true, unreadErrors = 0, rateLimit = api.lastRateLimit) }
    }

    fun closeActivityLog() {
        _uiState.update { it.copy(showActivityLog = false) }
    }

    fun clearActivityLog() {
        _uiState.update { it.copy(activity = emptyList(), unreadErrors = 0) }
    }

    // ---------------------------------------------------------------------------------------------
    // Authentication
    // ---------------------------------------------------------------------------------------------

    private fun restoreSession() {
        val token = token()
        if (token == null) {
            _uiState.update { it.copy(isCheckingAuth = false) }
            return
        }
        viewModelScope.launch {
            try {
                val user = api.getCurrentUser(token)
                val repos = api.listRepositories(token)
                _uiState.update {
                    it.copy(isCheckingAuth = false, user = user, repos = repos, authError = null, hasSavedSession = false, offlineSession = false, offlineMode = false)
                }
                loadRepoCommits(); loadOrgs(); loadNotifications(all = false, silent = true); afterAuth()
            } catch (e: Exception) {
                val unauthorized = (e as? GitHubApiException)?.code == 401
                if (unauthorized) {
                    tokenStore.clearToken()
                    cachedToken = null
                }
                _uiState.update {
                    it.copy(isCheckingAuth = false, user = null, hasSavedSession = !unauthorized)
                }
                reportError(
                    if (unauthorized) "Session expired" else "Could not restore session",
                    e,
                    authFailure = true
                )
            }
        }
    }

    /** Retry restoring the saved session (e.g. after being offline at start-up). */
    fun retrySession() {
        _uiState.update { it.copy(isCheckingAuth = true, authError = null) }
        restoreSession()
    }

    fun loginWithToken(tokenInput: String) {
        val clean = tokenInput.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(authError = "Please enter your GitHub Personal Access Token.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, authError = null) }
            try {
                val user = api.getCurrentUser(clean)
                tokenStore.saveAccount(user.login, clean)
                cachedToken = clean
                _uiState.update { it.copy(accounts = tokenStore.accounts(), addingAccount = false) }
                val repos = api.listRepositories(clean)
                _uiState.update { it.copy(isLoading = false, user = user, repos = repos, hasSavedSession = false) }
                success("Signed in as @${user.login}")
                loadRepoCommits(); loadOrgs(); loadNotifications(all = false, silent = true); afterAuth()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Sign-in failed", e, authFailure = true)
            }
        }
    }

    fun startOAuthDeviceFlow(clientIdInput: String) {
        val clientId = clientIdInput.trim()
        if (clientId.isEmpty()) {
            _uiState.update { it.copy(authError = "Please enter your GitHub OAuth App Client ID.") }
            return
        }
        tokenStore.saveClientId(clientId)
        oauthPollJob?.cancel()

        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, savedClientId = clientId, deviceCode = null, authError = null)
            }
            try {
                val dc = api.requestDeviceCode(clientId)
                _uiState.update { it.copy(isLoading = false, deviceCode = dc, isPollingOAuth = true) }
                startPollingForToken(clientId, dc)
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, isPollingOAuth = false) }
                reportError("Could not start GitHub sign-in", e, authFailure = true)
            }
        }
    }

    private fun oauthStopped(message: String) {
        _uiState.update { it.copy(deviceCode = null, isPollingOAuth = false, authError = message) }
    }

    private fun startPollingForToken(clientId: String, dc: DeviceCodeResponse) {
        oauthPollJob = viewModelScope.launch {
            var intervalSec = dc.interval.coerceAtLeast(5)
            val deadline = System.currentTimeMillis() + dc.expiresIn * 1000L

            while (System.currentTimeMillis() < deadline) {
                delay(intervalSec * 1000L)
                try {
                    val tokenResp = api.pollDeviceToken(clientId, dc.deviceCode)
                    val accessToken = tokenResp.accessToken
                    if (!accessToken.isNullOrBlank()) {
                        val user = api.getCurrentUser(accessToken)
                        tokenStore.saveAccount(user.login, accessToken)
                        cachedToken = accessToken
                        val repos = api.listRepositories(accessToken)
                        _uiState.update {
                            it.copy(user = user, repos = repos, deviceCode = null, isPollingOAuth = false, hasSavedSession = false, accounts = tokenStore.accounts(), addingAccount = false)
                        }
                        success("Connected to @${user.login}")
                        return@launch
                    }
                    when (tokenResp.error) {
                        "authorization_pending" -> continue
                        "slow_down" -> intervalSec += 5
                        "expired_token" -> {
                            oauthStopped("Verification code expired. Please try again.")
                            return@launch
                        }
                        "access_denied" -> {
                            oauthStopped("Authorization was denied.")
                            return@launch
                        }
                        else -> {
                            oauthStopped(tokenResp.errorDescription ?: tokenResp.error ?: "Authorization failed.")
                            return@launch
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    _uiState.update { it.copy(deviceCode = null, isPollingOAuth = false) }
                    reportError("Error while waiting for authorization", e, authFailure = true)
                    return@launch
                }
            }
            oauthStopped("Authorization timed out.")
        }
    }

    fun cancelOAuthFlow() {
        oauthPollJob?.cancel()
        _uiState.update { it.copy(deviceCode = null, isPollingOAuth = false) }
    }

    private fun resetSession(checkAuth: Boolean) {
        oauthPollJob?.cancel()
        searchJob?.cancel()
        cachedToken = null
        snapshot = null
        workspace.clear()
        workspaceRepo = null
        _uiState.value = AppUiState(
            isCheckingAuth = checkAuth, savedClientId = tokenStore.getClientId(), settings = settingsStore.load(),
            appSettings = settingsStore.loadApp(), offlineList = offlineStore.list(), accounts = tokenStore.accounts()
        )
    }

    /** Signs out the active account. If another account is saved it becomes active. */
    fun logout() {
        tokenStore.clearToken()
        val hasNext = tokenStore.getToken() != null
        resetSession(checkAuth = hasNext)
        if (hasNext) restoreSession()
    }

    fun switchAccount(login: String) {
        if (login == tokenStore.activeAccount()) return
        persistDrafts()
        tokenStore.switchTo(login)
        resetSession(checkAuth = true)
        restoreSession()
    }

    /** Shows the sign-in screen so another account can be added (the current one stays saved). */
    fun beginAddAccount() {
        persistDrafts()
        val keep = _uiState.value
        _uiState.update { it.copy(user = null, selectedRepo = null, showSettingsScreen = false, addingAccount = true, authError = null, isCheckingAuth = false, hasSavedSession = false) }
        cachedToken = null
        if (keep.user == null) return
    }

    fun cancelAddAccount() {
        _uiState.update { it.copy(addingAccount = false) }
        resetSession(checkAuth = true)
        restoreSession()
    }

    // ---------------------------------------------------------------------------------------------
    // Repository list: last commits, sorting, favourites, app settings
    // ---------------------------------------------------------------------------------------------

    private val pathInflight = HashSet<String>()

    /** One GraphQL request per 40 repositories gives every repo its newest commit (message + date). */
    fun loadRepoCommits() {
        val token = token() ?: return
        val repos = _uiState.value.repos
        if (repos.isEmpty()) return
        viewModelScope.launch {
            try {
                val map = api.latestCommits(token, repos.map { it.owner.login to it.name })
                _uiState.update { it.copy(repoCommits = it.repoCommits + map) }
                val top = repos.mapNotNull { r -> map[r.fullName]?.let { r to it } }.sortedByDescending { it.second.date.orEmpty() }.take(3)
                com.gituploader.app.util.WidgetCache.save(getApplication(), top.map { (r, c) -> "${r.name} — ${c.message} (${TimeUtil.relative(c.date)})" })
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Optional decoration: the list falls back to the "pushed at" date.
            }
        }
    }

    /** Last commit per file/folder (like GitHub's file list). Requests only what is missing. */
    fun loadPathCommits(paths: List<String>) {
        val c = ctx() ?: return
        val prefix = c.branch + "\n"
        val missing = paths.filter { p -> (prefix + p) !in c.state.pathCommits && (prefix + p) !in pathInflight }.take(80)
        if (missing.isEmpty()) return
        pathInflight += missing.map { prefix + it }
        viewModelScope.launch {
            try {
                val result = api.pathCommits(c.token, c.owner, c.name, c.branch, missing)
                _uiState.update { it.copy(pathCommits = it.pathCommits + result.mapKeys { (k, _) -> prefix + k }) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            }
        }
    }

    private fun updateApp(transform: (AppSettings) -> AppSettings) {
        val next = transform(_uiState.value.appSettings)
        settingsStore.saveApp(next)
        _uiState.update { it.copy(appSettings = next) }
    }

    fun setRepoSort(sort: String) = updateApp { it.copy(repoSort = sort) }
    fun setRepoFilter(filter: String) = updateApp { it.copy(repoFilter = filter) }
    fun setFileSort(sort: String) = updateApp { it.copy(fileSort = sort) }
    fun setAppTheme(theme: String) = updateApp { it.copy(appTheme = theme) }
    fun unlock() { _uiState.update { it.copy(locked = false) } }
    fun lockIfEnabled() { if (_uiState.value.appSettings.appLock) _uiState.update { it.copy(locked = true) } }

    // --- Deep links (github.com URLs) and the Android "Share to" menu ---

    private fun afterAuth() {
        pendingLink?.let { l -> pendingLink = null; handleLink(l) }
    }

    private fun RepoDetail.toRepo() = GitHubRepo(
        id = id, name = name, fullName = fullName, private = private, description = description, defaultBranch = defaultBranch,
        language = language, stargazersCount = stars, htmlUrl = htmlUrl, forksCount = forks, openIssuesCount = openIssues,
        fork = fork, archived = archived, size = size, owner = RepoOwner(fullName.substringBefore('/'))
    )

    /** Opens the repository / file / pull request / issue / commit a github.com URL points to. */
    fun handleLink(url: String) {
        val link = GitHubLinks.parse(url) ?: run { info("Not a GitHub repository link."); return }
        if (_uiState.value.user == null || _uiState.value.offlineSession) { pendingLink = url; info("Sign in first — the link will open afterwards."); return }
        val token = token() ?: return
        viewModelScope.launch {
            try {
                val full = "${link.owner}/${link.repo}"
                val repo = _uiState.value.repos.firstOrNull { it.fullName.equals(full, ignoreCase = true) }
                    ?: api.getRepoDetail(token, link.owner, link.repo).toRepo()
                postOpen = {
                    when (link) {
                        is GhLink.PullLink -> { _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 1) }; openPull(link.number) }
                        is GhLink.IssueLink -> { _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 2) }; openIssue(link.number) }
                        is GhLink.CommitLink -> { _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 0) }; openCommit(link.sha) }
                        is GhLink.RunLink -> setRepoTab(RepoTab.ACTIONS)
                        is GhLink.FileLink -> {
                            val (branch, path) = GitHubLinks.splitRef(link.rest, _uiState.value.branches.map { it.name }, _uiState.value.selectedBranch)
                            if (branch != _uiState.value.selectedBranch && _uiState.value.branches.any { it.name == branch }) switchBranch(branch)
                            if (link.isDir) navigateToPath(path) else openDoc(path, link.line)
                        }
                        is GhLink.RepoLink -> {}
                    }
                }
                openRepository(repo)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                reportError("Could not open the link", e)
            }
        }
    }

    /** Text or files shared from another app: a new file in the editor, or staged uploads. */
    fun handleShare(text: String?, uris: List<Uri>) {
        if (text.isNullOrBlank() && uris.isEmpty()) return
        pendingShare = text to uris
        if (_uiState.value.selectedRepo != null) applyPendingShare()
        else info("Open a repository — the shared ${if (uris.isNotEmpty()) "files" else "text"} will be added to it.")
    }

    private fun applyPendingShare() {
        val (text, uris) = pendingShare ?: return
        if (_uiState.value.selectedRepo == null) return
        pendingShare = null
        if (uris.isNotEmpty()) stageFiles(uris)
        else if (!text.isNullOrBlank()) {
            val name = "shared-" + java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date()) + ".txt"
            newFile(name, text)
        }
    }

    fun setLanguage(lang: String) = updateApp { it.copy(language = lang) }
    fun setAppLock(on: Boolean) = updateApp { it.copy(appLock = on) }

    /** Turns background GitHub notifications (checked about every 15 minutes) on or off. */
    fun setNotificationsEnabled(on: Boolean) {
        updateApp { it.copy(notifications = on) }
        val app = getApplication<Application>()
        try { if (on) com.gituploader.app.util.NotifyScheduler.schedule(app) else com.gituploader.app.util.NotifyScheduler.cancel(app) } catch (_: Exception) { }
    }
    fun toggleFavorite(repoId: Long) = updateApp { it.copy(favorites = if (repoId in it.favorites) it.favorites - repoId else it.favorites + repoId) }

    fun openSettingsScreen() { _uiState.update { it.copy(showSettingsScreen = true) } }
    fun closeSettingsScreen() { _uiState.update { it.copy(showSettingsScreen = false) } }

    // --- In-app updates: install the latest GitHub Actions build over the current app ---

    /** The repository that builds this app: the saved one, else the first repo whose name contains "GitUploader". */
    fun suggestedUpdateRepo(): String {
        val s = _uiState.value
        return s.appSettings.updateRepo.ifBlank { s.repos.firstOrNull { it.name.contains("gituploader", ignoreCase = true) }?.fullName.orEmpty() }
    }

    fun checkForUpdates(repoFullName: String) {
        val token = token() ?: return
        val full = repoFullName.trim()
        val owner = full.substringBefore('/', "")
        val name = full.substringAfter('/', "")
        if (owner.isBlank() || name.isBlank()) {
            _uiState.update { it.copy(updates = it.updates.copy(error = "Enter the repository as owner/name, e.g. mona/GitUploader.")) }
            return
        }
        updateApp { it.copy(updateRepo = full) }
        _uiState.update { it.copy(updates = UpdateState(repo = full, loading = true)) }
        viewModelScope.launch {
            try {
                val runs = api.listWorkflowRuns(token, owner, name, status = "success", perPage = 10)
                val found = coroutineScope {
                    runs.take(6).map { run ->
                        async {
                            val arts = try { api.listRunArtifacts(token, owner, name, run.id) } catch (e: Exception) { if (e is CancellationException) throw e; emptyList() }
                            arts.firstOrNull { !it.expired && it.name.contains("apk", ignoreCase = true) }?.let { UpdateCandidate(run, it) }
                        }
                    }.mapNotNull { it.await() }
                }
                _uiState.update { it.copy(updates = UpdateState(repo = full, checked = true, candidates = found)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(updates = UpdateState(repo = full, checked = true, error = e.message)) }
                reportError("Could not check for updates", e)
            }
        }
    }

    /** Downloads the APK artifact, unzips it and hands it to Android's installer (it replaces the app in place). */
    fun installUpdate(candidate: UpdateCandidate) {
        val token = token() ?: return
        val app = getApplication<Application>()
        val full = _uiState.value.updates.repo
        val owner = full.substringBefore('/')
        val name = full.substringAfter('/')
        _uiState.update { it.copy(updates = it.updates.copy(busyArtifactId = candidate.artifact.id, progress = "Downloading build #${candidate.run.runNumber}…", error = null)) }
        viewModelScope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    val dir = AppUpdater.updatesDir(app)
                    dir.listFiles()?.forEach { it.delete() }
                    val zip = File(dir, "artifact.zip")
                    zip.outputStream().use { out -> api.downloadArtifactZip(token, owner, name, candidate.artifact.id, out) }
                    _uiState.update { it.copy(updates = it.updates.copy(progress = "Unpacking…")) }
                    AppUpdater.extractApk(zip, dir, "GitUploader-build-${candidate.run.runNumber}.apk").also { zip.delete() }
                }
                _uiState.update { it.copy(updates = it.updates.copy(busyArtifactId = null, progress = null)) }
                if (!AppUpdater.canInstall(app)) {
                    info("Allow \"Install unknown apps\" for GitUploader, then press Install again.")
                    AppUpdater.openInstallPermissionSettings(app)
                    _uiState.update { it.copy(updates = it.updates.copy(progress = "Permission needed — press Install again after allowing it.")) }
                } else {
                    AppUpdater.install(app, apk)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(updates = it.updates.copy(busyArtifactId = null, progress = null, error = e.message)) }
                reportError("Update failed", e)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Repositories
    // ---------------------------------------------------------------------------------------------

    fun refreshRepos() {
        if (_uiState.value.offlineSession) { _uiState.update { it.copy(offlineSession = false, user = null) }; retrySession(); return }
        val token = token() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val repos = api.listRepositories(token)
                _uiState.update { it.copy(isLoading = false, repos = repos) }
                loadRepoCommits()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not load repositories", e)
            }
        }
    }

    fun createRepository(name: String, description: String, isPrivate: Boolean, autoInit: Boolean) {
        val token = token() ?: return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            info("Repository name is required.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val created = api.createRepository(token, cleanName, description, isPrivate, autoInit)
                val repos = api.listRepositories(token)
                _uiState.update { it.copy(isLoading = false, repos = repos) }
                success("Created repository '${created.name}'", detail = created.htmlUrl)
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not create repository", e)
            }
        }
    }

    fun deleteRepository(repo: GitHubRepo) {
        val token = token() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                api.deleteRepository(token, repo.owner.login, repo.name)
                val repos = api.listRepositories(token)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        repos = repos,
                        selectedRepo = if (it.selectedRepo?.id == repo.id) null else it.selectedRepo
                    )
                }
                success("Deleted repository '${repo.name}'")
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not delete repository (needs the 'delete_repo' scope)", e)
            }
        }
    }

    fun openRepository(repo: GitHubRepo) {
        val token = token() ?: return
        searchJob?.cancel()
        snapshot = null
        if (workspaceRepo != repo.fullName) workspace.clear()
        workspaceRepo = repo.fullName
        if (workspace.docs.isEmpty()) restoreDrafts(repo.fullName)
        refreshStashCount(repo.fullName)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedRepo = repo,
                    selectedBranch = repo.defaultBranch,
                    repoTab = 0,
                    currentPath = "",
                    contents = emptyList(),
                    branches = emptyList(),
                    selectedPaths = emptySet(),
                    stagedUploads = emptyList(),
                    showStagingDialog = false,
                    explorer = ExplorerState(),
                    changes = ChangesState(),
                    githubSub = 0,
                    manage = ManageState(),
                    pulls = PullsState(), issues = IssuesState(), releases = ReleasesState(), about = AboutState(),
                    prDetail = null, issueDetail = null, compare = null,
                    commits = CommitsState(),
                    commitDetail = null,
                    actions = ActionsState(),
                    search = SearchState(),
                    offlineMode = false,
                    isLoading = true
                )
            }
            try {
                val branches = try {
                    api.listBranches(token, repo.owner.login, repo.name)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    emptyList()
                }
                val activeBranch = branches.firstOrNull { it.name == repo.defaultBranch }?.name
                    ?: branches.firstOrNull()?.name
                    ?: repo.defaultBranch

                val contents = api.listContents(token, repo.owner.login, repo.name, "", activeBranch)
                _uiState.update {
                    it.copy(
                        branches = branches,
                        selectedBranch = activeBranch,
                        contents = sortContents(contents),
                        isLoading = false
                    )
                }
                postOpen?.let { f -> postOpen = null; f() }
                applyPendingShare()
            } catch (e: Exception) {
                postOpen = null
                val meta = if (e is GitHubApiException && e.code == 0) offlineStore.get(repo.fullName, repo.defaultBranch) ?: offlineStore.anyFor(repo.fullName) else null
                if (meta != null) {
                    _uiState.update {
                        it.copy(
                            branches = meta.branches.ifEmpty { listOf(meta.branch) }.map { b -> GitHubBranch(b, BranchCommitRef(meta.headSha)) },
                            selectedBranch = meta.branch, contents = sortContents(localListing(meta, "")),
                            isLoading = false, offlineMode = true
                        )
                    }
                    info("Offline: showing the copy saved ${TimeUtil.relative(isoOf(meta.savedAt))}")
                    return@launch
                }
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not open '${repo.name}'", e)
            }
        }
    }

    fun closeRepository() {
        searchJob?.cancel()
        snapshot = null
        _uiState.update {
            it.copy(
                selectedRepo = null,
                branches = emptyList(),
                currentPath = "",
                contents = emptyList(),
                selectedPaths = emptySet(),
                stagedUploads = emptyList(),
                showStagingDialog = false,
                moveTargets = null,
                commitDetail = null,
                commits = CommitsState(),
                actions = ActionsState(),
                search = SearchState(),
                repoTab = 0
            )
        }
    }

    fun setRepoTab(tab: Int) {
        _uiState.update { it.copy(repoTab = tab, selectedPaths = if (tab != RepoTab.FILES) emptySet() else it.selectedPaths) }
        val s = _uiState.value
        when (tab) {
            RepoTab.GITHUB -> ensureGithubSubLoaded()
            RepoTab.ACTIONS -> if (!s.actions.loaded && !s.actions.loading) loadWorkflowRuns()
        }
    }

    fun setGithubSub(sub: Int) {
        _uiState.update { it.copy(githubSub = sub) }
        ensureGithubSubLoaded()
    }

    private fun ensureGithubSubLoaded() {
        val s = _uiState.value
        when (s.githubSub) {
            0 -> if (!s.commits.loaded && !s.commits.loading) loadCommits(reset = true)
            1 -> if (!s.pulls.loaded && !s.pulls.loading) loadPulls()
            2 -> if (!s.issues.loaded && !s.issues.loading) loadIssues()
            4 -> if (!s.releases.loaded && !s.releases.loading) loadReleases()
            5 -> if (!s.about.loaded && !s.about.loading) loadAbout()
            6 -> loadManage()
        }
    }

    fun refreshGithub() {
        when (_uiState.value.githubSub) {
            0 -> loadCommits(reset = true)
            1 -> loadPulls()
            2 -> loadIssues()
            3 -> refreshBranches()
            4 -> loadReleases()
            5 -> loadAbout()
            6 -> loadManage(force = true)
        }
    }

    private fun refreshBranches() {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val b = api.listBranches(c.token, c.owner, c.name)
                _uiState.update { it.copy(branches = b) }
            } catch (e: Exception) { reportError("Could not load branches", e) }
        }
    }

    /** Runs [block] with the current repository context and reports failures with [title]. */
    private fun run(title: String, onFail: () -> Unit = {}, block: suspend (Ctx) -> Unit) {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                block(c)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onFail()
                reportError(title, e)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Pull requests
    // ---------------------------------------------------------------------------------------------

    fun setPullFilter(filter: String) {
        _uiState.update { it.copy(pulls = it.pulls.copy(filter = filter)) }
        loadPulls()
    }

    fun loadPulls() {
        val filter = _uiState.value.pulls.filter
        _uiState.update { it.copy(pulls = it.pulls.copy(loading = true)) }
        run("Could not load pull requests", onFail = { _uiState.update { it.copy(pulls = it.pulls.copy(loading = false, loaded = true)) } }) { c ->
            val items = api.listPulls(c.token, c.owner, c.name, filter)
            _uiState.update { it.copy(pulls = it.pulls.copy(items = items, loading = false, loaded = true)) }
        }
    }

    fun openPull(number: Int) {
        _uiState.update { it.copy(prDetail = PrDetailState(number)) }
        loadPullDetail(number)
    }

    fun closePull() {
        _uiState.update { it.copy(prDetail = null) }
    }

    private fun loadPullDetail(number: Int) {
        run("Could not load pull request #$number", onFail = { _uiState.update { it.copy(prDetail = it.prDetail?.copy(loading = false)) } }) { c ->
            val rcomments = try { api.listPullReviewComments(c.token, c.owner, c.name, number) } catch (e: Exception) { if (e is CancellationException) throw e; emptyList() }
            val (pull, files, commits, comments, reviews) = coroutineScope {
                val p = async { api.getPull(c.token, c.owner, c.name, number) }
                val f = async { api.listPullFiles(c.token, c.owner, c.name, number) }
                val cm = async { api.listPullCommits(c.token, c.owner, c.name, number) }
                val co = async { api.listIssueComments(c.token, c.owner, c.name, number) }
                val rv = async { try { api.listPullReviews(c.token, c.owner, c.name, number) } catch (e: Exception) { if (e is CancellationException) throw e; emptyList() } }
                PullBundle(p.await(), f.await(), cm.await(), co.await(), rv.await())
            }
            _uiState.update { s ->
                if (s.prDetail?.number == number) s.copy(prDetail = PrDetailState(number, pull, files, commits, comments, reviews, rcomments, s.prDetail.pendingComments, loading = false)) else s
            }
        }
    }

    private data class PullBundle(
        val pull: com.gituploader.app.data.PullSummary,
        val files: List<com.gituploader.app.data.CommitFile>,
        val commits: List<GitHubCommitSummary>,
        val comments: List<com.gituploader.app.data.IssueComment>,
        val reviews: List<com.gituploader.app.data.PullReview>
    )

    fun commentOnPull(number: Int, body: String) {
        if (body.isBlank()) return
        _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = "Posting comment…")) }
        run("Could not post the comment", onFail = { _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = null)) } }) { c ->
            api.createIssueComment(c.token, c.owner, c.name, number, body.trim())
            loadPullDetail(number)
            info("Comment posted")
        }
    }

    fun mergePull(number: Int, method: String, title: String?) {
        _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = "Merging…")) }
        run("Merge failed", onFail = { _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = null)) } }) { c ->
            api.mergePull(c.token, c.owner, c.name, number, method, title)
            success("Merged pull request #$number ($method)")
            _uiState.update { it.copy(commits = CommitsState(), explorer = ExplorerState()) }
            loadPullDetail(number); loadPulls(); refreshCurrentPath()
        }
    }

    fun setPullOpen(number: Int, open: Boolean) {
        _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = if (open) "Reopening…" else "Closing…")) }
        run("Could not update the pull request", onFail = { _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = null)) } }) { c ->
            api.updatePull(c.token, c.owner, c.name, number, UpdateStateRequest(state = if (open) "open" else "closed"))
            success(if (open) "Reopened #$number" else "Closed #$number")
            loadPullDetail(number); loadPulls()
        }
    }

    /** Opens the "new pull request" form for [head] into the default branch. */
    fun startPullRequest(head: String = _uiState.value.selectedBranch) {
        val s = _uiState.value
        val base = s.selectedRepo?.defaultBranch ?: "main"
        _uiState.update { it.copy(prDraft = PrDraft(head = head, base = if (head == base) s.branches.firstOrNull { b -> b.name != head }?.name ?: base else base)) }
    }

    fun createPullRequest(head: String, base: String, title: String, body: String, draft: Boolean) {
        _uiState.update { it.copy(prDraft = null) }
        run("Could not create the pull request") { c ->
            val pr = api.createPull(c.token, c.owner, c.name, CreatePullRequest(title.trim(), head, base, body.ifBlank { null }, draft))
            success("Opened pull request #${pr.number}", detail = title, snackText = "Pull request #${pr.number} created")
            _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 1) }
            loadPulls()
            openPull(pr.number)
        }
    }

    // --- Inline code review ---

    fun addPendingReviewComment(path: String, line: Int, side: String, body: String) {
        if (body.isBlank()) return
        _uiState.update { it.copy(prDetail = it.prDetail?.copy(pendingComments = it.prDetail.pendingComments + ReviewDraftComment(path, body.trim(), line, side))) }
    }

    fun removePendingReviewComment(index: Int) {
        _uiState.update { it.copy(prDetail = it.prDetail?.let { d -> d.copy(pendingComments = d.pendingComments.filterIndexed { i, _ -> i != index }) }) }
    }

    /** Posts one line comment immediately. */
    fun postReviewCommentNow(number: Int, path: String, line: Int, side: String, body: String) {
        val sha = _uiState.value.prDetail?.pull?.head?.sha ?: return
        if (body.isBlank()) return
        run("Could not post the line comment") { c ->
            api.createPullReviewComment(c.token, c.owner, c.name, number, ReviewCommentRequest(body.trim(), sha, path, line, side))
            info("Comment added")
            loadPullDetail(number)
        }
    }

    /** event: APPROVE, REQUEST_CHANGES or COMMENT. Sends every pending line comment together. */
    fun submitReview(number: Int, event: String, body: String) {
        val d = _uiState.value.prDetail ?: return
        _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = "Submitting review…")) }
        run("Could not submit the review", onFail = { _uiState.update { it.copy(prDetail = it.prDetail?.copy(busy = null)) } }) { c ->
            api.submitPullReview(c.token, c.owner, c.name, number, SubmitReviewRequest(d.pull?.head?.sha, body.ifBlank { null }, event, d.pendingComments.ifEmpty { null }))
            _uiState.update { it.copy(prDetail = it.prDetail?.copy(pendingComments = emptyList())) }
            success(when (event) { "APPROVE" -> "Approved #$number"; "REQUEST_CHANGES" -> "Requested changes on #$number"; else -> "Review submitted on #$number" })
            loadPullDetail(number)
        }
    }

    // --- Merge-conflict resolution (merge the base branch into the PR branch) ---

    private class ConflictCtx(
        val headSha: String, val baseSha: String,
        val merged: LinkedHashMap<String, GitTreeEntry>,
        val autoTexts: Map<String, String>,
        val headEntries: Map<String, GitTreeEntry>, val baseEntries: Map<String, GitTreeEntry>
    )
    private var conflictCtx: ConflictCtx? = null

    fun closeConflicts() { conflictCtx = null; _uiState.update { it.copy(conflicts = null) } }

    fun startConflictResolution() {
        val pr = _uiState.value.prDetail?.pull ?: return
        val c0 = ctx() ?: return
        if (!pr.head.label.substringBefore(':').equals(c0.owner, ignoreCase = true)) {
            info("This pull request comes from a fork. Resolve its conflicts on GitHub.")
            return
        }
        _uiState.update { it.copy(conflicts = ConflictState(pr.number, pr.base.ref, pr.head.ref, progress = "Comparing branches…")) }
        run("Could not prepare the conflict resolution", onFail = { closeConflicts() }) { c ->
            fun progress(t: String) = _uiState.update { it.copy(conflicts = it.conflicts?.copy(progress = t)) }
            val baseSha = api.getBranchHead(c.token, c.owner, c.name, pr.base.ref)
            val headSha = api.getBranchHead(c.token, c.owner, c.name, pr.head.ref)
            val mb = api.compare(c.token, c.owner, c.name, pr.base.ref, pr.head.ref).mergeBase?.sha
                ?: throw GitHubApiException("GitHub did not return a merge base for these branches.")
            progress("Reading the three versions of the repository…")
            val (tm, th, tb) = coroutineScope {
                val a = async { api.getTreeAt(c.token, c.owner, c.name, mb) }
                val b = async { api.getTreeAt(c.token, c.owner, c.name, headSha) }
                val d = async { api.getTreeAt(c.token, c.owner, c.name, baseSha) }
                Triple(a.await(), b.await(), d.await())
            }
            if (tm.truncated || th.truncated || tb.truncated) throw GitHubApiException("The repository is too large to resolve conflicts here. Use GitHub.")
            fun entries(t: com.gituploader.app.data.GitTreeResponse) = t.tree.filter { it.type == "blob" || it.type == "commit" }.associateBy { it.path }
            val m = entries(tm); val h = entries(th); val b = entries(tb)
            val merged = LinkedHashMap<String, GitTreeEntry>(h)
            val conflictPaths = ArrayList<String>()
            for (path in (m.keys + h.keys + b.keys).toSortedSet()) {
                val sm = m[path]?.sha; val sh = h[path]?.sha; val sb = b[path]?.sha
                when {
                    sh == sb -> {}
                    sh == sm -> if (sb == null) merged.remove(path) else merged[path] = b[path]!!
                    sb == sm -> {}
                    else -> conflictPaths += path
                }
            }
            val files = ArrayList<ConflictFileState>()
            val auto = HashMap<String, String>()
            var autoMerged = 0
            for ((i, path) in conflictPaths.withIndex()) {
                progress("Merging ${i + 1}/${conflictPaths.size}: $path")
                val bytesH = if (path in h) api.downloadFile(c.token, c.owner, c.name, path, headSha) else null
                val bytesB = if (path in b) api.downloadFile(c.token, c.owner, c.name, path, baseSha) else null
                val bytesM = if (path in m) api.downloadFile(c.token, c.owner, c.name, path, mb) else null
                fun text(x: ByteArray?): String? = x?.let { decodeUtf8OrNull(it) }
                val tH = text(bytesH); val tB = text(bytesB); val tM = if (bytesM == null) "" else text(bytesM)
                if (bytesH == null || bytesB == null || tH == null || tB == null || tM == null) {
                    files += ConflictFileState(path, binary = true, headMissing = bytesH == null, baseMissing = bytesB == null)
                } else {
                    val chunks = Merge3.merge(tM.split("\n"), tH.split("\n"), tB.split("\n"))
                    if (Merge3.conflictCount(chunks) == 0) {
                        auto[path] = Merge3.render(chunks, emptyMap(), "", "").joinToString("\n"); autoMerged++
                    } else files += ConflictFileState(path, binary = false, chunks = chunks)
                }
            }
            conflictCtx = ConflictCtx(headSha, baseSha, merged, auto, h, b)
            _uiState.update { it.copy(conflicts = it.conflicts?.copy(loading = false, progress = null, files = files, autoMerged = autoMerged + (merged.size.let { 0 }))) }
            if (files.isEmpty()) info("No manual conflicts — you can finish the merge.")
        }
    }

    private fun decodeUtf8OrNull(bytes: ByteArray): String? {
        if (bytes.take(8000).any { it == 0.toByte() }) return null
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) { null }
    }

    private fun updateConflictFile(index: Int, transform: (ConflictFileState) -> ConflictFileState) {
        _uiState.update { s ->
            val cs = s.conflicts ?: return@update s
            s.copy(conflicts = cs.copy(files = cs.files.mapIndexed { i, f -> if (i == index) transform(f) else f }))
        }
    }

    fun resolveChunk(fileIndex: Int, chunkIndex: Int, choice: Merge3.Choice?) =
        updateConflictFile(fileIndex) { f -> f.copy(choices = if (choice == null) f.choices - chunkIndex else f.choices + (chunkIndex to choice)) }

    fun resolveAllChunks(fileIndex: Int, choice: Merge3.Choice) =
        updateConflictFile(fileIndex) { f -> f.copy(choices = f.chunks.indices.filter { f.chunks[it] is Merge3.Chunk.Conflict }.associateWith { choice }) }

    fun resolveWholeFile(fileIndex: Int, choice: Merge3.Choice) = updateConflictFile(fileIndex) { it.copy(whole = choice) }

    fun finishConflictResolution() {
        val cs = _uiState.value.conflicts ?: return
        val ctx = conflictCtx ?: return
        if (cs.files.any { !it.resolved }) { info("Resolve every conflict first."); return }
        val pr = _uiState.value.prDetail?.pull
        _uiState.update { it.copy(conflicts = it.conflicts?.copy(finishing = true, progress = "Creating the merge commit…")) }
        run("Could not create the merge commit", onFail = { _uiState.update { it.copy(conflicts = it.conflicts?.copy(finishing = false, progress = null)) } }) { c ->
            val merged = LinkedHashMap(ctx.merged)
            val texts = HashMap<String, String>(ctx.autoTexts)
            for (f in cs.files) {
                if (f.binary) {
                    val src = if (f.whole == Merge3.Choice.THEIRS) ctx.baseEntries[f.path] else ctx.headEntries[f.path]
                    if (src == null) merged.remove(f.path) else merged[f.path] = src
                } else {
                    texts[f.path] = Merge3.render(f.chunks, f.choices, cs.headBranch, cs.baseBranch).joinToString("\n")
                    if (f.path !in merged) merged[f.path] = ctx.headEntries[f.path] ?: ctx.baseEntries[f.path]!!
                }
            }
            val entries = merged.values.filter { it.path !in texts }.map { CreateTreeEntry(it.path, it.mode, it.type, it.sha) }
            val sha = api.createMergeCommit(
                c.token, c.owner, c.name, cs.headBranch, listOf(ctx.headSha, ctx.baseSha), entries,
                "Merge branch '${cs.baseBranch}' into ${cs.headBranch}", texts
            )
            conflictCtx = null
            _uiState.update { it.copy(conflicts = null, commits = CommitsState()) }
            success("Conflicts resolved — merge commit created on '${cs.headBranch}'", commitSha = sha)
            pr?.let { loadPullDetail(it.number) }
        }
    }

    // --- Revert / cherry-pick / restore (staged, reviewed in Changes) ---

    private suspend fun fileBytesAt(c: Ctx, path: String, ref: String): ByteArray = api.downloadFile(c.token, c.owner, c.name, path, ref)

    private fun stageAdd(path: String, bytes: ByteArray) {
        workspace.pending.deletes.remove(path)
        workspace.find(path)?.let { workspace.close(it) }
        workspace.pending.adds[path] = bytes
    }

    private fun existsInTree(tree: List<TreeFile>, path: String) =
        effectiveTree(tree, workspace.pending, workspace.docs).entries.any { it.path == path && !it.isDir }

    /** Stages the INVERSE of [sha] on the current branch. Review it in Changes, then commit. */
    fun stageRevert(sha: String) = run("Could not stage the revert") { c ->
        val commit = api.getCommit(c.token, c.owner, c.name, sha)
        val parent = commit.parents.firstOrNull()?.sha ?: throw GitHubApiException("The first commit of a repository cannot be reverted.")
        val tree = treeEntries(c)
        var n = 0
        for (f in commit.files) {
            when (f.status) {
                "added" -> if (existsInTree(tree, f.filename)) { stageDeletePath(f.filename, tree); n++ }
                "renamed" -> {
                    if (existsInTree(tree, f.filename)) stageDeletePath(f.filename, tree)
                    f.previousFilename?.let { stageAdd(it, fileBytesAt(c, it, parent)) }; n++
                }
                else -> { stageAdd(f.filename, fileBytesAt(c, f.filename, parent)); n++ }
            }
        }
        _uiState.update { it.copy(commitDetail = null, repoTab = RepoTab.CHANGES) }
        info("Staged the revert of ${sha.take(7)} ($n file(s)) — review and commit in Changes")
    }

    /** Stages the changes introduced by [sha] on top of the current branch. */
    fun stageCherryPick(sha: String) = run("Could not stage the cherry-pick") { c ->
        val commit = api.getCommit(c.token, c.owner, c.name, sha)
        val tree = treeEntries(c)
        var n = 0
        for (f in commit.files) {
            when (f.status) {
                "removed" -> if (existsInTree(tree, f.filename)) { stageDeletePath(f.filename, tree); n++ }
                "renamed" -> {
                    f.previousFilename?.let { if (existsInTree(tree, it)) stageDeletePath(it, tree) }
                    stageAdd(f.filename, fileBytesAt(c, f.filename, sha)); n++
                }
                else -> { stageAdd(f.filename, fileBytesAt(c, f.filename, sha)); n++ }
            }
        }
        _uiState.update { it.copy(commitDetail = null, repoTab = RepoTab.CHANGES) }
        info("Staged the cherry-pick of ${sha.take(7)} onto ${c.branch} ($n file(s)) — review and commit in Changes")
    }

    /** Puts the content a file had at [ref] back (staged). */
    fun stageRestore(path: String, ref: String) = run("Could not restore the file") { c ->
        stageAdd(path, fileBytesAt(c, path, ref))
        _uiState.update { it.copy(commitDetail = null, repoTab = RepoTab.CHANGES) }
        info("Staged '$path' as it was at ${ref.take(7)} — commit it from Changes")
    }

    // --- Compare the open file with another branch / commit ---

    fun closeFileCompare() { _uiState.update { it.copy(fileCompare = null) } }

    fun compareFile(path: String, ref: String) {
        val r = ref.trim()
        if (r.isEmpty()) return
        _uiState.update { it.copy(fileCompare = FileCompareState(path, r)) }
        run("Could not read '$path' at $r", onFail = { closeFileCompare() }) { c ->
            val bytes = fileBytesAt(c, path, r)
            val text = decodeUtf8OrNull(bytes) ?: throw GitHubApiException("That version is a binary file.")
            _uiState.update { it.copy(fileCompare = FileCompareState(path, r, loading = false, remote = text)) }
        }
    }

    // --- Blame ---

    fun closeBlame() { _uiState.update { it.copy(blame = null) } }

    fun openBlame(path: String) {
        _uiState.update { it.copy(blame = BlameState(path)) }
        run("Could not load blame", onFail = { closeBlame() }) { c ->
            val (ranges, bytes) = coroutineScope {
                val r = async { api.blame(c.token, c.owner, c.name, c.branch, path) }
                val b = async { api.downloadFile(c.token, c.owner, c.name, path, c.branch) }
                r.await() to b.await()
            }
            val text = decodeUtf8OrNull(bytes) ?: throw GitHubApiException("Binary files have no blame.")
            _uiState.update { it.copy(blame = BlameState(path, loading = false, ranges = ranges, lines = text.split("\n"))) }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Notifications, organisations, gists (account level)
    // ---------------------------------------------------------------------------------------------

    private fun runGlobal(title: String, onFail: () -> Unit = {}, block: suspend (String) -> Unit) {
        val token = token() ?: return
        viewModelScope.launch {
            try { block(token) } catch (e: Exception) { if (e is CancellationException) throw e; onFail(); reportError(title, e) }
        }
    }

    fun loadOrgs() = runGlobal("Could not load organisations") { t ->
        val orgs = api.listOrgs(t)
        _uiState.update { it.copy(orgs = orgs) }
    }

    /** "" = my repositories, otherwise an organisation login. */
    fun setRepoScope(scope: String) {
        _uiState.update { it.copy(repoScope = scope, isLoading = true) }
        runGlobal("Could not load repositories", onFail = { _uiState.update { it.copy(isLoading = false) } }) { t ->
            val repos = if (scope.isEmpty()) api.listRepositories(t) else api.listOrgRepos(t, scope)
            _uiState.update { it.copy(repos = repos, isLoading = false) }
            loadRepoCommits()
        }
    }

    fun openNotifications() {
        _uiState.update { it.copy(notifications = it.notifications.copy(show = true)) }
        loadNotifications()
    }

    fun closeNotifications() { _uiState.update { it.copy(notifications = it.notifications.copy(show = false)) } }

    fun loadNotifications(all: Boolean = _uiState.value.notifications.showAll, silent: Boolean = false) {
        if (!silent) _uiState.update { it.copy(notifications = it.notifications.copy(loading = true, showAll = all)) }
        runGlobal("Could not load notifications", onFail = { _uiState.update { it.copy(notifications = it.notifications.copy(loading = false)) } }) { t ->
            val items = api.listNotifications(t, all)
            _uiState.update { it.copy(notifications = it.notifications.copy(items = items, loading = false, showAll = all, unread = items.count { n -> n.unread })) }
        }
    }

    fun markNotificationRead(id: String) {
        _uiState.update { s -> s.copy(notifications = s.notifications.copy(
            items = s.notifications.items.map { if (it.id == id) it.copy(unread = false) else it },
            unread = (s.notifications.unread - 1).coerceAtLeast(0))) }
        runGlobal("Could not mark as read") { t -> api.markNotificationRead(t, id) }
    }

    fun markAllNotificationsRead() {
        _uiState.update { s -> s.copy(notifications = s.notifications.copy(items = s.notifications.items.map { it.copy(unread = false) }, unread = 0)) }
        runGlobal("Could not mark all as read") { t -> api.markAllNotificationsRead(t); info("All notifications marked as read") }
    }

    /** Opens the repository (and the pull request / issue / commit) a notification is about. */
    fun openNotification(n: NotificationItem) {
        markNotificationRead(n.id)
        val repo = _uiState.value.repos.firstOrNull { it.fullName.equals(n.repository.fullName, ignoreCase = true) }
        if (repo == null) { info("Repository ${n.repository.fullName} is not in your list."); return }
        val url = n.subject.url.orEmpty()
        val number = url.substringAfterLast('/').toIntOrNull()
        closeNotifications()
        postOpen = {
            when {
                "/pulls/" in url && number != null -> { _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 1) }; openPull(number) }
                "/issues/" in url && number != null -> { _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 2) }; openIssue(number) }
                "/commits/" in url -> { _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 0) }; openCommit(url.substringAfterLast('/')) }
                n.subject.type == "CheckSuite" -> setRepoTab(RepoTab.ACTIONS)
            }
        }
        openRepository(repo)
    }

    fun openGists() {
        _uiState.update { it.copy(gists = it.gists.copy(show = true, loading = true)) }
        runGlobal("Could not load gists", onFail = { _uiState.update { it.copy(gists = it.gists.copy(loading = false)) } }) { t ->
            val items = api.listGists(t)
            _uiState.update { it.copy(gists = it.gists.copy(items = items, loading = false)) }
        }
    }

    fun closeGists() { _uiState.update { it.copy(gists = GistsState()) } }
    fun closeGist() { _uiState.update { it.copy(gists = it.gists.copy(open = null)) } }

    fun openGist(id: String) {
        _uiState.update { it.copy(gists = it.gists.copy(opening = true)) }
        runGlobal("Could not open the gist", onFail = { _uiState.update { it.copy(gists = it.gists.copy(opening = false)) } }) { t ->
            val g = api.getGist(t, id)
            _uiState.update { it.copy(gists = it.gists.copy(open = g, opening = false)) }
        }
    }

    fun createGist(description: String, fileName: String, content: String, public: Boolean) =
        runGlobal("Could not create the gist") { t ->
            val g = api.createGist(t, CreateGistRequest(description, public, mapOf(fileName.ifBlank { "snippet.txt" } to GistFileContent(content.ifEmpty { " " }))))
            success("Created gist ${g.id.take(8)}", detail = g.htmlUrl)
            if (_uiState.value.gists.show) openGists()
        }

    fun saveGistFile(id: String, fileName: String, content: String) =
        runGlobal("Could not save the gist") { t ->
            api.updateGistFile(t, id, fileName, content)
            success("Saved '$fileName' in the gist")
            openGist(id)
        }

    fun deleteGist(id: String) = runGlobal("Could not delete the gist") { t ->
        api.deleteGist(t, id)
        success("Gist deleted")
        _uiState.update { it.copy(gists = it.gists.copy(open = null)) }
        openGists()
    }

    // ---------------------------------------------------------------------------------------------
    // Repository management: labels, milestones, collaborators, security, secrets, protection
    // ---------------------------------------------------------------------------------------------

    fun loadInsights(force: Boolean = false) {
        if (!force && _uiState.value.insights.let { it.loaded && !it.computing }) return
        _uiState.update { it.copy(insights = it.insights.copy(loading = true)) }
        run("Could not load insights", onFail = { _uiState.update { it.copy(insights = it.insights.copy(loading = false)) } }) { c ->
            val (langs, contrib, weekly) = coroutineScope {
                val l = async { api.getLanguages(c.token, c.owner, c.name) }
                val k = async { api.getContributorStats(c.token, c.owner, c.name) }
                val w = async { api.getCommitActivity(c.token, c.owner, c.name) }
                Triple(l.await(), k.await(), w.await())
            }
            _uiState.update {
                it.copy(insights = InsightsState(
                    loading = false, loaded = true, languages = langs,
                    contributors = contrib.orEmpty().mapNotNull { s -> s.author?.let { a -> a.login to s.total } }.sortedByDescending { it.second }.take(10),
                    weekly = weekly.orEmpty().map { w -> w.total },
                    computing = contrib == null || weekly == null
                ))
            }
        }
    }

    fun loadManage(force: Boolean = false) {
        val m = _uiState.value.manage
        if (!force && m.labels != null) return
        _uiState.update { it.copy(manage = it.manage.copy(busy = true)) }
        run("Could not load repository settings", onFail = { _uiState.update { it.copy(manage = it.manage.copy(busy = false)) } }) { c ->
            val (labels, milestones) = coroutineScope {
                val l = async { api.listLabels(c.token, c.owner, c.name) }
                val ms = async { api.listMilestones(c.token, c.owner, c.name) }
                l.await() to ms.await()
            }
            _uiState.update { it.copy(manage = it.manage.copy(labels = labels, milestones = milestones, busy = false)) }
        }
    }

    fun loadCollaborators() = run("Could not load collaborators (needs push access)") { c ->
        val list = api.listCollaborators(c.token, c.owner, c.name)
        _uiState.update { it.copy(manage = it.manage.copy(collaborators = list)) }
    }

    fun loadSecurity() {
        run("Could not load security alerts") { c ->
            val result = try { api.listSecurityAlerts(c.token, c.owner, c.name) to null } catch (e: GitHubApiException) {
                if (e.code == 403 || e.code == 404) emptyList<com.gituploader.app.data.SecurityAlert>() to (e.hint ?: e.message) else throw e
            }
            _uiState.update { it.copy(manage = it.manage.copy(alerts = result.first, alertsError = result.second)) }
        }
    }

    fun loadSecrets() {
        run("Could not load secrets") { c ->
            val result = try { api.listSecretNames(c.token, c.owner, c.name) to null } catch (e: GitHubApiException) {
                if (e.code == 403 || e.code == 404) emptyList<com.gituploader.app.data.SecretName>() to (e.hint ?: e.message) else throw e
            }
            _uiState.update { it.copy(manage = it.manage.copy(secrets = result.first, secretsError = result.second)) }
        }
    }

    fun loadProtection(branch: String) = run("Could not read branch protection") { c ->
        val p = api.getBranchProtection(c.token, c.owner, c.name, branch)
        _uiState.update { it.copy(manage = it.manage.copy(protection = it.manage.protection + (branch to p))) }
    }

    fun createLabel(name: String, color: String, description: String) = run("Could not create the label") { c ->
        api.createLabel(c.token, c.owner, c.name, CreateLabelRequest(name.trim(), color.trim().removePrefix("#").ifBlank { "ededed" }, description.ifBlank { null }))
        info("Label '$name' created"); loadManage(force = true)
    }

    fun deleteLabel(name: String) = run("Could not delete the label") { c ->
        api.deleteLabel(c.token, c.owner, c.name, name); info("Label deleted"); loadManage(force = true)
    }

    fun createMilestone(title: String, description: String, due: String) = run("Could not create the milestone") { c ->
        val dueIso = due.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }?.let { "${it}T00:00:00Z" }
        api.createMilestone(c.token, c.owner, c.name, CreateMilestoneRequest(title.trim(), description.ifBlank { null }, dueIso))
        info("Milestone created"); loadManage(force = true)
    }

    fun setMilestoneOpen(number: Int, open: Boolean) = run("Could not update the milestone") { c ->
        api.setMilestoneState(c.token, c.owner, c.name, number, open); loadManage(force = true)
    }

    fun deleteMilestone(number: Int) = run("Could not delete the milestone") { c ->
        api.deleteMilestone(c.token, c.owner, c.name, number); info("Milestone deleted"); loadManage(force = true)
    }

    fun addCollaborator(user: String, permission: String) = run("Could not invite the collaborator") { c ->
        api.addCollaborator(c.token, c.owner, c.name, user.trim().removePrefix("@"), permission)
        success("Invited @${user.trim().removePrefix("@")} ($permission)"); loadCollaborators()
    }

    fun removeCollaborator(user: String) = run("Could not remove the collaborator") { c ->
        api.removeCollaborator(c.token, c.owner, c.name, user); info("Removed @$user"); loadCollaborators()
    }

    fun deleteSecret(name: String) = run("Could not delete the secret") { c ->
        api.deleteSecret(c.token, c.owner, c.name, name); info("Secret $name deleted"); loadSecrets()
    }

    // ---------------------------------------------------------------------------------------------
    // Issues
    // ---------------------------------------------------------------------------------------------

    fun setIssueFilter(filter: String) {
        _uiState.update { it.copy(issues = it.issues.copy(filter = filter)) }
        loadIssues()
    }

    fun setIssueQuery(q: String) {
        _uiState.update { it.copy(issues = it.issues.copy(query = q)) }
    }

    fun loadIssues() {
        val filter = _uiState.value.issues.filter
        _uiState.update { it.copy(issues = it.issues.copy(loading = true)) }
        run("Could not load issues", onFail = { _uiState.update { it.copy(issues = it.issues.copy(loading = false, loaded = true)) } }) { c ->
            val items = api.listIssues(c.token, c.owner, c.name, filter)
            _uiState.update { it.copy(issues = it.issues.copy(items = items, loading = false, loaded = true)) }
        }
    }

    fun openIssue(number: Int) {
        _uiState.update { it.copy(issueDetail = IssueDetailState(number)) }
        loadIssueDetail(number)
    }

    fun closeIssue() {
        _uiState.update { it.copy(issueDetail = null) }
    }

    private fun loadIssueDetail(number: Int) {
        run("Could not load issue #$number", onFail = { _uiState.update { it.copy(issueDetail = it.issueDetail?.copy(loading = false)) } }) { c ->
            val (issue, comments) = coroutineScope {
                val i = async { api.getIssue(c.token, c.owner, c.name, number) }
                val co = async { api.listIssueComments(c.token, c.owner, c.name, number) }
                i.await() to co.await()
            }
            _uiState.update { s -> if (s.issueDetail?.number == number) s.copy(issueDetail = IssueDetailState(number, issue, comments, loading = false)) else s }
        }
    }

    fun commentOnIssue(number: Int, body: String) {
        if (body.isBlank()) return
        _uiState.update { it.copy(issueDetail = it.issueDetail?.copy(busy = "Posting comment…")) }
        run("Could not post the comment", onFail = { _uiState.update { it.copy(issueDetail = it.issueDetail?.copy(busy = null)) } }) { c ->
            api.createIssueComment(c.token, c.owner, c.name, number, body.trim())
            loadIssueDetail(number)
            info("Comment posted")
        }
    }

    fun setIssueOpen(number: Int, open: Boolean) {
        _uiState.update { it.copy(issueDetail = it.issueDetail?.copy(busy = if (open) "Reopening…" else "Closing…")) }
        run("Could not update the issue", onFail = { _uiState.update { it.copy(issueDetail = it.issueDetail?.copy(busy = null)) } }) { c ->
            api.updateIssue(c.token, c.owner, c.name, number, UpdateStateRequest(state = if (open) "open" else "closed"))
            success(if (open) "Reopened #$number" else "Closed #$number")
            loadIssueDetail(number); loadIssues()
        }
    }

    fun createIssue(title: String, body: String, labels: List<String>) {
        run("Could not create the issue") { c ->
            val issue = api.createIssue(c.token, c.owner, c.name, CreateIssueRequest(title.trim(), body.ifBlank { null }, labels.ifEmpty { null }))
            success("Created issue #${issue.number}", detail = title)
            loadIssues()
            openIssue(issue.number)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Branch compare, releases, tags
    // ---------------------------------------------------------------------------------------------

    fun compareBranches(base: String, head: String) {
        _uiState.update { it.copy(compare = CompareState(base, head)) }
        run("Could not compare $base...$head", onFail = { _uiState.update { it.copy(compare = it.compare?.copy(loading = false)) } }) { c ->
            val r = api.compare(c.token, c.owner, c.name, base, head)
            _uiState.update { it.copy(compare = CompareState(base, head, r, loading = false)) }
        }
    }

    fun closeCompare() {
        _uiState.update { it.copy(compare = null) }
    }

    fun loadReleases() {
        _uiState.update { it.copy(releases = it.releases.copy(loading = true)) }
        run("Could not load releases", onFail = { _uiState.update { it.copy(releases = it.releases.copy(loading = false, loaded = true)) } }) { c ->
            val (rel, tags) = coroutineScope {
                val a = async { api.listReleases(c.token, c.owner, c.name) }
                val b = async { api.listTags(c.token, c.owner, c.name) }
                a.await() to b.await()
            }
            _uiState.update { it.copy(releases = ReleasesState(rel, tags, loading = false, loaded = true)) }
        }
    }

    fun createRelease(tag: String, target: String, name: String, body: String, draft: Boolean, prerelease: Boolean) {
        run("Could not create the release") { c ->
            val r = api.createRelease(c.token, c.owner, c.name, CreateReleaseRequest(tag.trim(), target.ifBlank { null }, name.ifBlank { null }, body.ifBlank { null }, draft, prerelease))
            success("Created release ${r.tagName}", detail = r.htmlUrl)
            loadReleases()
        }
    }

    fun deleteRelease(id: Long, tag: String) {
        run("Could not delete the release") { c ->
            api.deleteRelease(c.token, c.owner, c.name, id)
            success("Deleted release $tag")
            loadReleases()
        }
    }

    fun deleteTag(name: String) {
        run("Could not delete the tag") { c ->
            api.deleteTag(c.token, c.owner, c.name, name)
            success("Deleted tag $name")
            loadReleases()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Repository info & settings
    // ---------------------------------------------------------------------------------------------

    fun loadAbout() {
        _uiState.update { it.copy(about = it.about.copy(loading = true)) }
        run("Could not load repository info", onFail = { _uiState.update { it.copy(about = it.about.copy(loading = false, loaded = true)) } }) { c ->
            val result = coroutineScope {
                val d = async { api.getRepoDetail(c.token, c.owner, c.name) }
                val l = async { try { api.getLanguages(c.token, c.owner, c.name) } catch (e: Exception) { if (e is CancellationException) throw e; emptyMap() } }
                val ct = async { try { api.listContributors(c.token, c.owner, c.name) } catch (e: Exception) { if (e is CancellationException) throw e; emptyList() } }
                val rd = async { try { api.getReadme(c.token, c.owner, c.name, c.branch) } catch (e: Exception) { if (e is CancellationException) throw e; null } }
                val st = async { try { api.isStarred(c.token, c.owner, c.name) } catch (e: Exception) { if (e is CancellationException) throw e; null } }
                AboutState(d.await(), l.await(), ct.await(), rd.await(), st.await(), loading = false, loaded = true)
            }
            _uiState.update { it.copy(about = result) }
        }
    }

    fun toggleStar() {
        val starred = _uiState.value.about.starred ?: false
        run("Could not change the star") { c ->
            api.setStarred(c.token, c.owner, c.name, !starred)
            _uiState.update { it.copy(about = it.about.copy(starred = !starred, detail = it.about.detail?.let { d -> d.copy(stars = d.stars + if (starred) -1 else 1) })) }
        }
    }

    fun forkRepository() {
        run("Could not fork the repository") { c ->
            val f = api.forkRepo(c.token, c.owner, c.name)
            success("Forked to ${f.fullName}", detail = f.htmlUrl)
            val repos = api.listRepositories(c.token)
            _uiState.update { it.copy(repos = repos) }
        }
    }

    /** Applies a partial settings change (features, merge options, …) and refreshes what the screen shows. */
    fun updateRepoFlags(req: UpdateRepoRequest, message: String) {
        run("Could not change the repository settings") { c ->
            api.updateRepo(c.token, c.owner, c.name, req)
            success(message)
            val detail = api.getRepoDetail(c.token, c.owner, c.name)
            _uiState.update { it.copy(about = it.about.copy(detail = detail)) }
        }
    }

    /** Changes visibility of any repository from the list (or the open one). */
    fun setRepoVisibility(repo: GitHubRepo, makePrivate: Boolean) {
        val token = token() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                api.updateRepo(token, repo.owner.login, repo.name, UpdateRepoRequest(private = makePrivate))
                val repos = api.listRepositories(token)
                _uiState.update { st ->
                    st.copy(isLoading = false, repos = repos,
                        about = if (st.selectedRepo?.id == repo.id) AboutState() else st.about)
                }
                success("'${repo.name}' is now ${if (makePrivate) "private" else "public"}")
                if (_uiState.value.selectedRepo?.id == repo.id) loadAbout()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                if (e is CancellationException) throw e
                reportError("Could not change the visibility of '${repo.name}'", e)
            }
        }
    }

    fun renameRepository(repo: GitHubRepo, newName: String) {
        val token = token() ?: return
        val name = newName.trim()
        if (name.isEmpty() || name == repo.name) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                api.updateRepo(token, repo.owner.login, repo.name, UpdateRepoRequest(name = name))
                val repos = api.listRepositories(token)
                _uiState.update { it.copy(isLoading = false, repos = repos) }
                success("Renamed '${repo.name}' to '$name'", detail = "Reopen the repository to continue working in it.")
                if (_uiState.value.selectedRepo?.id == repo.id) closeRepository()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                if (e is CancellationException) throw e
                reportError("Could not rename '${repo.name}'", e)
            }
        }
    }

    fun transferRepository(repo: GitHubRepo, newOwner: String) {
        val token = token() ?: return
        val owner = newOwner.trim().removePrefix("@")
        if (owner.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                api.transferRepo(token, repo.owner.login, repo.name, owner)
                _uiState.update { it.copy(isLoading = false) }
                success("Transfer of '${repo.name}' to @$owner requested", detail = "GitHub may ask the new owner to accept it.")
                if (_uiState.value.selectedRepo?.id == repo.id) closeRepository()
                refreshRepos()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                if (e is CancellationException) throw e
                reportError("Could not transfer '${repo.name}'", e)
            }
        }
    }

    fun loadActionsPermission() = run("Could not read the Actions setting") { c ->
        val on = api.getActionsEnabled(c.token, c.owner, c.name)
        _uiState.update { it.copy(manage = it.manage.copy(actionsEnabled = on)) }
    }

    fun setActionsEnabled(enabled: Boolean) = run("Could not change the Actions setting") { c ->
        api.setActionsEnabled(c.token, c.owner, c.name, enabled)
        _uiState.update { it.copy(manage = it.manage.copy(actionsEnabled = enabled)) }
        success(if (enabled) "GitHub Actions enabled" else "GitHub Actions disabled")
    }

    fun updateRepoInfo(description: String, homepage: String, isPrivate: Boolean, archived: Boolean, defaultBranch: String, topics: List<String>) {
        val detail = _uiState.value.about.detail ?: return
        run("Could not update the repository") { c ->
            val req = UpdateRepoRequest(
                description = description, homepage = homepage,
                private = isPrivate.takeIf { it != detail.private }, archived = archived.takeIf { it != detail.archived },
                defaultBranch = defaultBranch.takeIf { it.isNotBlank() && it != detail.defaultBranch }
            )
            api.updateRepo(c.token, c.owner, c.name, req)
            if (topics != detail.topics) api.setTopics(c.token, c.owner, c.name, topics)
            success("Repository settings saved")
            val repos = api.listRepositories(c.token)
            _uiState.update { it.copy(repos = repos, about = AboutState()) }
            loadAbout()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Navigation & branches
    // ---------------------------------------------------------------------------------------------

    fun switchBranch(branchName: String) {
        val repo = _uiState.value.selectedRepo ?: return
        _uiState.update {
            it.copy(
                selectedBranch = branchName,
                currentPath = "",
                selectedPaths = emptySet(),
                commits = CommitsState(),
                search = it.search.copy(
                    snapshot = null, results = emptyList(), fileHits = emptyList(),
                    hasSearched = false, selectedForReplace = emptySet()
                )
            )
        }
        snapshot = null
        loadPath(repo, branchName, "")
        _uiState.update { it.copy(explorer = ExplorerState()) }
        if (_uiState.value.repoTab == RepoTab.GITHUB && _uiState.value.githubSub == 0) loadCommits(reset = true)
    }

    fun createNewBranch(newBranchName: String) {
        val c = ctx() ?: return
        val clean = newBranchName.trim()
        if (clean.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                api.createBranch(c.token, c.owner, c.name, clean, c.branch)
                val branches = api.listBranches(c.token, c.owner, c.name)
                _uiState.update {
                    it.copy(
                        branches = branches,
                        selectedBranch = clean,
                        currentPath = "",
                        selectedPaths = emptySet(),
                        commits = CommitsState()
                    )
                }
                snapshot = null
                success("Created and switched to branch '$clean'", detail = "from ${c.branch}")
                loadPath(c.repo, clean, "")
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not create branch", e)
            }
        }
    }

    /** After renaming a branch / changing the default: reload repositories + branches and keep the selection valid. */
    private suspend fun refreshAfterBranchChange(c: Ctx, selectBranch: String?) {
        val repos = api.listRepositories(c.token)
        val branches = api.listBranches(c.token, c.owner, c.name)
        _uiState.update { st ->
            val repo = repos.firstOrNull { it.id == st.selectedRepo?.id } ?: st.selectedRepo
            val sel = selectBranch ?: st.selectedBranch
            st.copy(repos = repos, branches = branches, selectedRepo = repo, selectedBranch = sel,
                commits = CommitsState(), explorer = ExplorerState(), about = AboutState())
        }
        snapshot = null
    }

    fun renameBranch(old: String, newName: String) {
        val name = newName.trim()
        if (name.isEmpty() || name == old) return
        run("Could not rename the branch") { c ->
            api.renameBranch(c.token, c.owner, c.name, old, name)
            refreshAfterBranchChange(c, if (c.branch == old) name else null)
            success("Renamed branch '$old' to '$name'", detail = if (old == c.repo.defaultBranch) "It is still the default branch." else null)
        }
    }

    fun setDefaultBranch(name: String) = run("Could not change the default branch") { c ->
        api.updateRepo(c.token, c.owner, c.name, UpdateRepoRequest(defaultBranch = name))
        refreshAfterBranchChange(c, null)
        success("'$name' is now the default branch")
    }

    fun deleteBranch(branchName: String) {
        val c = ctx() ?: return
        if (branchName == c.repo.defaultBranch || branchName == c.branch) {
            info("The default or currently selected branch cannot be deleted.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                api.deleteBranch(c.token, c.owner, c.name, branchName)
                val branches = api.listBranches(c.token, c.owner, c.name)
                _uiState.update { it.copy(isLoading = false, branches = branches) }
                success("Deleted branch '$branchName'")
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not delete branch '$branchName'", e)
            }
        }
    }

    fun navigateToPath(path: String) {
        val repo = _uiState.value.selectedRepo ?: return
        _uiState.update { it.copy(selectedPaths = emptySet()) }
        loadPath(repo, _uiState.value.selectedBranch, path)
    }

    fun navigateUp(): Boolean {
        val current = _uiState.value.currentPath
        if (current.isEmpty()) return false
        val parent = current.substringBeforeLast('/', "")
        navigateToPath(parent)
        return true
    }

    fun refreshCurrentPath() {
        val repo = _uiState.value.selectedRepo ?: return
        _uiState.update { it.copy(pathCommits = emptyMap()) }
        pathInflight.clear()
        reloadExplorerIfLoaded()
        loadPath(repo, _uiState.value.selectedBranch, _uiState.value.currentPath)
    }

    private fun loadPath(repo: GitHubRepo, branch: String, path: String) {
        val token = token() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, currentPath = path) }
            try {
                val items = api.listContents(token, repo.owner.login, repo.name, path, branch)
                _uiState.update { it.copy(isLoading = false, contents = sortContents(items)) }
            } catch (e: Exception) {
                val meta = if (e is GitHubApiException && e.code == 0) offlineStore.get(repo.fullName, branch) else null
                if (meta != null) {
                    _uiState.update { it.copy(isLoading = false, contents = sortContents(localListing(meta, path)), offlineMode = true) }
                    return@launch
                }
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not load /$path", e)
            }
        }
    }

    private fun localListing(meta: OfflineMeta, dir: String): List<GitHubContentItem> {
        val d = dir.trim('/')
        val prefix = if (d.isEmpty()) "" else "$d/"
        val seen = LinkedHashSet<String>()
        val out = ArrayList<GitHubContentItem>()
        for (f in meta.files) {
            if (!f.path.startsWith(prefix)) continue
            val rest = f.path.removePrefix(prefix)
            val seg = rest.substringBefore('/')
            if ('/' in rest) { if (seen.add(seg)) out += GitHubContentItem(seg, prefix + seg, "", 0, "dir") }
            else out += GitHubContentItem(seg, f.path, f.sha, f.size, "file")
        }
        return out
    }

    private fun isoOf(millis: Long): String = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(millis))

    private fun sortContents(items: List<GitHubContentItem>): List<GitHubContentItem> {
        return items.sortedWith(
            compareBy<GitHubContentItem> { if (it.type == "dir") 0 else 1 }
                .thenBy { it.name.lowercase() }
        )
    }

    // --- Multi-select ---

    fun toggleSelectItem(path: String) {
        _uiState.update { state ->
            val updated = state.selectedPaths.toMutableSet()
            if (!updated.add(path)) updated.remove(path)
            state.copy(selectedPaths = updated)
        }
    }

    fun selectAllItems() {
        _uiState.update { it.copy(selectedPaths = it.contents.map { c -> c.path }.toSet()) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    // ---------------------------------------------------------------------------------------------
    // Upload staging queue
    // ---------------------------------------------------------------------------------------------

    fun openStagingDialog() {
        _uiState.update { it.copy(showStagingDialog = true) }
    }

    fun closeStagingDialog() {
        _uiState.update { it.copy(showStagingDialog = false) }
    }

    fun stageFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val newFiles = LocalFileReader.readFiles(getApplication(), uris)
                if (newFiles.isEmpty()) {
                    _uiState.update { it.copy(isLoading = false) }
                    info("No readable files selected.")
                } else {
                    _uiState.update {
                        it.copy(isLoading = false, stagedUploads = it.stagedUploads + newFiles, showStagingDialog = true)
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not read the selected files", e)
            }
        }
    }

    fun stageFolder(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val folder = LocalFileReader.readFolderTree(getApplication(), treeUri)
                if (folder.files.isEmpty()) {
                    _uiState.update { it.copy(isLoading = false) }
                    info("Folder '${folder.folderName}' contains no files.")
                } else {
                    _uiState.update {
                        it.copy(isLoading = false, stagedUploads = it.stagedUploads + folder, showStagingDialog = true)
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not read the selected folder", e)
            }
        }
    }

    fun stageZip(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val folder = LocalFileReader.readZip(getApplication(), uri)
                _uiState.update { it.copy(isLoading = false) }
                if (folder.files.isEmpty()) info("The ZIP contains no files.")
                else _uiState.update { it.copy(stagedUploads = it.stagedUploads + folder, showStagingDialog = true) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                if (e is CancellationException) throw e
                reportError("Could not read the ZIP", e)
            }
        }
    }

    fun removeStagedItem(id: String) {
        _uiState.update { state -> state.copy(stagedUploads = state.stagedUploads.filterNot { it.id == id }) }
    }

    fun clearStagedUploads() {
        _uiState.update { it.copy(stagedUploads = emptyList()) }
    }

    /** Base repository files (explorer data), loading it first when needed. */
    private fun offlineEntries(meta: OfflineMeta): List<TreeFile> {
        val dirs = HashSet<String>()
        for (f in meta.files) {
            var parent = f.path.substringBeforeLast('/', "")
            while (parent.isNotEmpty() && dirs.add(parent)) parent = parent.substringBeforeLast('/', "")
        }
        return meta.files.map { TreeFile(it.path, false, it.size, it.sha) } + dirs.map { TreeFile(it, true) }
    }

    /** The repository tree from GitHub, or from the offline copy when there is no connection. */
    private suspend fun fetchTree(c: Ctx): Pair<List<TreeFile>, Boolean> = try {
        val tree = try {
            api.getRepoTree(c.token, c.owner, c.name, c.branch)
        } catch (e: GitHubApiException) {
            if (e.code == 404 || e.code == 409) GitTreeResponse("", emptyList(), false) else throw e
        }
        if (_uiState.value.offlineMode) _uiState.update { it.copy(offlineMode = false) }
        tree.tree.filter { it.type == "blob" || it.type == "tree" }
            .map { TreeFile(it.path, it.type == "tree", it.size, it.sha.orEmpty()) } to tree.truncated
    } catch (e: GitHubApiException) {
        val meta = if (e.code == 0) offlineStore.get(c.repo.fullName, c.branch) else null
        if (meta == null) throw e
        _uiState.update { it.copy(offlineMode = true) }
        offlineEntries(meta) to false
    }

    private suspend fun treeEntries(c: Ctx): List<TreeFile> {
        val ex = _uiState.value.explorer
        if (ex.loaded) return ex.entries
        val (entries, truncated) = fetchTree(c)
        _uiState.update { it.copy(explorer = it.explorer.copy(entries = entries, loaded = true, truncated = truncated)) }
        return entries
    }

    private fun com.gituploader.app.data.GitTreeEntry.isDirEntry() = type == "tree"

    private fun joinPath(a: String, b: String): String {
        val x = a.trim('/'); val y = b.trim('/')
        return if (x.isEmpty()) y else if (y.isEmpty()) x else "$x/$y"
    }

    /**
     * STAGES the queued uploads (nothing is committed yet). Commit them together with every other
     * change from the Changes tab.
     */
    fun commitStagedUploads(keepFolderNames: Boolean, fullReplaceFolders: Boolean, commitMessage: String) {
        val c = ctx() ?: return
        val items = c.state.stagedUploads
        if (items.isEmpty()) return
        val base = c.state.currentPath.trim('/')
        _uiState.update { it.copy(showStagingDialog = false) }
        viewModelScope.launch {
            try {
                val tree = treeEntries(c)
                val staged = LinkedHashMap<String, ByteArray>()
                val replaceScopes = mutableSetOf<String>()
                for (item in items) when (item) {
                    is StagedUploadItem.SingleFile -> staged[joinPath(base, item.file.relativePath)] = item.file.bytes
                    is StagedUploadItem.Folder -> {
                        val prefix = if (keepFolderNames) joinPath(base, item.folderName) else base
                        if (fullReplaceFolders) replaceScopes += prefix
                        for (f in item.files) staged[joinPath(prefix, f.relativePath)] = f.bytes
                    }
                }
                val pend = workspace.pending
                var removed = 0
                if (fullReplaceFolders && replaceScopes.isNotEmpty()) {
                    val live = effectiveTree(tree, pend, workspace.docs).entries.filter { !it.isDir }
                    for (f in live) {
                        if (f.path in staged) continue
                        if (replaceScopes.any { sc -> sc.isEmpty() || f.path.startsWith("$sc/") }) { stageDeletePath(f.path, tree); removed++ }
                    }
                }
                // Only what really differs from GitHub is staged: identical files are recognised by their Git blob id.
                val remote = tree.filter { !it.isDir }.associate { it.path to it.sha }
                var unchanged = 0; var modified = 0; var added = 0
                val toAdd = LinkedHashMap<String, ByteArray>()
                for ((path, bytes) in staged) {
                    if (remote[path] != null && remote[path] == GitHash.blobSha(bytes)) {
                        unchanged++
                        // uploading the original again undoes an earlier staged edit / deletion of that file
                        pend.adds.remove(path); pend.deletes.remove(path)
                        continue
                    }
                    if (remote.containsKey(path)) modified++ else added++
                    pend.deletes.remove(path)
                    workspace.find(path)?.let { workspace.close(it) }
                    toAdd[path] = bytes
                }
                pend.adds.putAll(toAdd)
                _uiState.update { it.copy(stagedUploads = emptyList()) }
                val parts = listOfNotNull(
                    modified.takeIf { it > 0 }?.let { "$it changed" },
                    added.takeIf { it > 0 }?.let { "$it new" },
                    removed.takeIf { it > 0 }?.let { "$it deleted" }
                ).joinToString(", ").ifEmpty { "nothing" }
                info("Staged: $parts" + (if (unchanged > 0) " • $unchanged identical file(s) skipped" else "") + " — commit from the Changes tab")
            } catch (e: Exception) {
                reportError("Could not stage the upload", e)
            }
        }
    }

    /**
     * Stages the stable-signing setup: the user's keystore + a workflow that re-signs every build with it.
     * Nothing is committed; the files appear in Changes for review.
     */
    fun setupStableSigning(uri: Uri?, storePassword: String, alias: String, keyPassword: String, generated: ByteArray? = null, onDone: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val bytes = generated ?: withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri!!)?.use { it.readBytes() }
                } ?: throw IllegalStateException("Could not read the keystore file.")
                if (bytes.size > 200_000) throw IllegalStateException("That does not look like a keystore (file is too large).")
                val info = SigningSetup.inspect(bytes, storePassword)
                if (info.wrongPassword) { onDone("Wrong keystore password."); return@launch }
                val useAlias = alias.trim().ifEmpty { info.aliases.firstOrNull() ?: "" }
                if (useAlias.isEmpty()) { onDone("Enter the key alias."); return@launch }
                if (info.verified && info.aliases.none { it.equals(useAlias, true) }) { onDone("Alias '$useAlias' not found. Available: ${info.aliases.joinToString()}"); return@launch }
                val kp = keyPassword.ifEmpty { storePassword }
                stageAdd(SigningSetup.KEYSTORE_PATH, bytes)
                stageAdd(SigningSetup.WORKFLOW_PATH, SigningSetup.workflow(useAlias, storePassword, kp).toByteArray(Charsets.UTF_8))
                _uiState.update { it.copy(repoTab = RepoTab.CHANGES) }
                val off = ctx()?.let { runCatching { disableOtherWorkflows(it, SigningSetup.WORKFLOW_PATH) }.getOrDefault(emptyList()) }.orEmpty()
                info("Staged ${SigningSetup.KEYSTORE_PATH} and ${SigningSetup.WORKFLOW_PATH}. ${info.message}" + (if (off.isNotEmpty()) " Switched to manual-only: ${off.joinToString()}." else "") + " Commit them from Changes.")
                onDone("")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onDone(e.message ?: "Failed")
            }
        }
    }

    /**
     * Secrets variant: stages only the workflow (it reads the key from GitHub Secrets) and returns the four
     * name/value pairs the user must create on github.com. Nothing sensitive is written to the repository.
     */
    fun setupSigningSecrets(uri: Uri?, storePassword: String, alias: String, keyPassword: String, generated: ByteArray? = null, onDone: (List<Pair<String, String>>?, String, Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val bytes = generated ?: withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri!!)?.use { it.readBytes() }
                } ?: throw IllegalStateException("Could not read the keystore file.")
                if (bytes.size > 35_000) throw IllegalStateException("GitHub Secrets accept at most 48 KB; this keystore is too large.")
                val info = SigningSetup.inspect(bytes, storePassword)
                if (info.wrongPassword) { onDone(null, "Wrong keystore password.", false); return@launch }
                val useAlias = alias.trim().ifEmpty { info.aliases.firstOrNull() ?: "" }
                if (useAlias.isEmpty()) { onDone(null, "Enter the key alias.", false); return@launch }
                if (info.verified && info.aliases.none { it.equals(useAlias, true) }) { onDone(null, "Alias '$useAlias' not found. Available: ${info.aliases.joinToString()}", false); return@launch }
                val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                workspace.pending.adds.remove(SigningSetup.KEYSTORE_PATH)
                stageAdd(SigningSetup.WORKFLOW_PATH, SigningSetup.workflowFromSecrets().toByteArray(Charsets.UTF_8))
                _uiState.update { it.copy(repoTab = RepoTab.CHANGES) }
                val values = listOf(
                    "KEYSTORE_BASE64" to b64, "KEYSTORE_PASSWORD" to storePassword,
                    "KEY_ALIAS" to useAlias, "KEY_PASSWORD" to keyPassword.ifEmpty { storePassword }
                )
                // Try to create the four secrets directly; if the token may not write secrets, fall back to copy/paste.
                val c = ctx()
                var autoError = ""
                val created = if (c == null) false else try {
                    api.putActionsSecrets(c.token, c.owner, c.name, values.toMap()); true
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    autoError = e.message ?: "unknown error"; false
                }
                val off = c?.let { runCatching { disableOtherWorkflows(it, SigningSetup.WORKFLOW_PATH) }.getOrDefault(emptyList()) }.orEmpty()
                val offNote = if (off.isNotEmpty()) " Switched to manual-only: ${off.joinToString()}." else ""
                if (created) info("The 4 secrets were created on GitHub and the workflow is staged.$offNote Commit it from Changes.")
                else info("Staged ${SigningSetup.WORKFLOW_PATH}. Create the 4 secrets on GitHub, then commit.")
                onDone(values, autoError, created)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onDone(null, e.message ?: "Failed", false)
            }
        }
    }


    // ---- Go to definition ------------------------------------------------------------------------------------

    fun goToDefinition(from: TabDoc) {
        val word = Definitions.wordAt(from.text, from.tfv.selection.start)
        if (word.isEmpty()) { info("Put the caret on a name first."); return }
        val c = ctx()
        viewModelScope.launch {
            try {
                val open = workspace.docs.filter { it.isText }.asSequence().map { it.path to it.text }
                var hits = Definitions.find(word, from.path, open)
                if (hits.isEmpty() && c != null) {
                    val snap = ensureSnapshot(c)
                    hits = Definitions.find(word, from.path, snap.files.asSequence().mapNotNull { f -> f.text?.let { f.path to it } })
                }
                when {
                    hits.isEmpty() -> info("No definition of '$word' found.")
                    hits.size == 1 -> openDefinition(from, hits[0])
                    else -> _uiState.update { it.copy(definitionHits = hits) }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                info("Could not search for '$word': ${e.message}")
            }
        }
    }

    /** Where the caret was before "go to definition", so Alt+Left / "Go back" can return. */
    private val navStack = ArrayList<Pair<String, Int>>()

    fun navigateBack() {
        val (path, offset) = navStack.removeLastOrNull() ?: run { info("Nowhere to go back to."); return }
        val doc = workspace.find(path)
        if (doc != null && doc.isText) { workspace.activate(doc); doc.reveal = offset.coerceIn(0, doc.text.length) }
        else openDoc(path, 0)
    }

    fun openDefinition(from: TabDoc?, hit: Definitions.Hit) {
        _uiState.update { it.copy(definitionHits = null) }
        if (from != null) { navStack += from.path to from.tfv.selection.start; if (navStack.size > 50) navStack.removeAt(0) }
        if (from != null && from.path == hit.path) from.reveal = EditorOps.offsetOfLine(from.text, hit.line)
        else openDoc(hit.path, hit.line)
    }

    fun dismissDefinitions() { _uiState.update { it.copy(definitionHits = null) } }



    // ---- Build & install, compare builds, history scan -------------------------------------------------------

    private var buildJob: Job? = null

    private fun setBuildInstall(v: BuildInstallState?) = _uiState.update { it.copy(actions = it.actions.copy(buildInstall = v)) }

    fun dismissBuildInstall() { buildJob?.cancel(); setBuildInstall(null) }

    /** Starts [workflow], waits for it to finish, then downloads and installs its APK. */
    fun buildAndInstall(workflow: WorkflowDef, ref: String) {
        val c = ctx() ?: return
        buildJob?.cancel()
        buildJob = viewModelScope.launch {
            val started = System.currentTimeMillis()
            fun st(msg: String, runId: Long? = null, finished: Boolean = false, failed: Boolean = false) =
                setBuildInstall(BuildInstallState(workflow.name, msg, runId, finished, failed))
            try {
                st("Starting '${workflow.name}' on $ref…")
                api.dispatchWorkflow(c.token, c.owner, c.name, workflow.id, ref)
                var run: WorkflowRun? = null
                var attempts = 0
                while (run == null && attempts < 20) {
                    delay(4000); attempts++
                    run = runCatching { BuildWatch.pickRun(api.listWorkflowRuns(c.token, c.owner, c.name, branch = ref, perPage = 10), workflow.id, started) }.getOrNull()
                }
                if (run == null) { st("The new run did not appear. Check the Actions list.", finished = true, failed = true); return@launch }
                val deadline = System.currentTimeMillis() + 40L * 60 * 1000
                var failures = 0
                while (!BuildWatch.isFinished(run!!)) {
                    st("Building… run #${run.runNumber} (${run.status.replace('_', ' ')})", run.id)
                    if (System.currentTimeMillis() > deadline) { st("Gave up waiting after 40 minutes. The build may still finish; check Actions.", run.id, finished = true, failed = true); return@launch }
                    delay(8000)
                    try { run = api.getWorkflowRun(c.token, c.owner, c.name, run.id); failures = 0 }
                    catch (e: Exception) { if (e is CancellationException) throw e; if (++failures >= 6) throw e }
                }
                val done = run!!
                if (done.conclusion != "success") {
                    st("The build ${done.conclusion ?: "ended"}. Open the run to see why, fix it, then try again.", done.id, finished = true, failed = true)
                    openRun(done)
                    return@launch
                }
                st("Build succeeded. Looking for the APK…", done.id)
                val artifact = BuildWatch.pickArtifact(api.listRunArtifacts(c.token, c.owner, c.name, done.id))
                if (artifact == null) { st("The build succeeded but produced no downloadable artifact.", done.id, finished = true, failed = true); return@launch }
                st("Downloading and installing '${artifact.name}'…", done.id, finished = true)
                installArtifact(artifact)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                st("Stopped: ${e.message ?: "unknown error"}", finished = true, failed = true)
            }
        }
    }

    fun compareWithLastGood(run: WorkflowRun) {
        val c = ctx() ?: return
        val good = BuildWatch.lastGoodBefore(_uiState.value.actions.runs, run)
        if (good == null) { info("No earlier successful build of this workflow was found in the loaded runs."); return }
        _uiState.update { it.copy(actions = it.actions.copy(compare = BuildCompareState(good, run))) }
        viewModelScope.launch {
            try {
                val r = api.compare(c.token, c.owner, c.name, good.headSha!!, run.headSha ?: run.headBranch.orEmpty())
                _uiState.update { it.copy(actions = it.actions.copy(compare = it.actions.compare?.copy(result = r))) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update { it.copy(actions = it.actions.copy(compare = it.actions.compare?.copy(error = e.message ?: "Could not compare"))) }
            }
        }
    }

    fun closeBuildCompare() = _uiState.update { it.copy(actions = it.actions.copy(compare = null)) }

    private var historyJob: Job? = null

    /** Scans what the last [limit] commits ADDED for credentials (deleted secrets stay visible in history). */
    fun scanHistoryForSecrets(limit: Int = 40) {
        val c = ctx() ?: return
        historyJob?.cancel()
        _uiState.update { it.copy(historyScan = HistoryScanState()) }
        historyJob = viewModelScope.launch {
            try {
                val commits = api.listCommits(c.token, c.owner, c.name, c.branch, perPage = limit)
                val found = ArrayList<HistoryScan.Finding>()
                commits.forEachIndexed { i, cm ->
                    _uiState.update { it.copy(historyScan = it.historyScan?.copy(progress = "Checking commit ${i + 1}/${commits.size}…", checked = i)) }
                    val full = api.getCommit(c.token, c.owner, c.name, cm.sha)
                    full.files.forEach { f -> found += HistoryScan.scanPatch(cm.sha.take(7), f.filename, f.patch) }
                }
                _uiState.update { it.copy(historyScan = HistoryScanState(running = false, checked = commits.size, findings = found.distinct().take(100))) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update { it.copy(historyScan = HistoryScanState(running = false, error = e.message ?: "Scan failed")) }
            }
        }
    }

    fun closeHistoryScan() { historyJob?.cancel(); _uiState.update { it.copy(historyScan = null) } }


    // ---- Repository health, build size history, add import --------------------------------------------------

    fun loadRepoHealth() {
        val c = ctx() ?: return
        _uiState.update { it.copy(repoHealth = RepoHealthState()) }
        viewModelScope.launch {
            try {
                val tree = treeEntries(c)
                val dups = RepoHealth.duplicates(tree)
                _uiState.update { it.copy(repoHealth = RepoHealthState(loading = false, largest = RepoHealth.largest(tree), duplicates = dups.take(30), wasted = RepoHealth.wastedBytes(dups))) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update { it.copy(repoHealth = RepoHealthState(loading = false, error = e.message ?: "Failed")) }
            }
        }
    }

    fun closeRepoHealth() = _uiState.update { it.copy(repoHealth = null) }

    /** Size of the APK of the last successful builds, oldest first, with the change from one build to the next. */
    fun loadSizeTrend() {
        val c = ctx() ?: return
        _uiState.update { it.copy(sizeTrend = SizeTrendState()) }
        viewModelScope.launch {
            try {
                val runs = api.listWorkflowRuns(c.token, c.owner, c.name, status = "success", perPage = 10).sortedBy { it.runNumber }
                val pts = ArrayList<Pair<String, Long>>()
                for (r in runs) {
                    val a = BuildWatch.pickArtifact(runCatching { api.listRunArtifacts(c.token, c.owner, c.name, r.id) }.getOrDefault(emptyList())) ?: continue
                    pts += "#${r.runNumber}" to a.sizeInBytes
                }
                _uiState.update { it.copy(sizeTrend = SizeTrendState(loading = false, points = RepoHealth.sizeTrend(pts))) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update { it.copy(sizeTrend = SizeTrendState(loading = false, error = e.message ?: "Failed")) }
            }
        }
    }

    fun closeSizeTrend() = _uiState.update { it.copy(sizeTrend = null) }

    /** Finds where the name under the caret is declared and offers the matching import line. */
    fun suggestImports(doc: TabDoc) {
        val name = Definitions.wordAt(doc.text, doc.tfv.selection.start)
        if (!(doc.path.endsWith(".kt") || doc.path.endsWith(".java"))) { info("Add import works for Kotlin and Java files."); return }
        if (!Definitions.isIdentifier(name)) { info("Put the caret on a name first."); return }
        val c = ctx()
        viewModelScope.launch {
            try {
                val open = workspace.docs.filter { it.isText && it !== doc }.asSequence().map { it.path to it.text }
                var found = ImportFix.suggest(name, doc.text, open)
                if (found.isEmpty() && c != null) {
                    val snap = ensureSnapshot(c)
                    found = ImportFix.suggest(name, doc.text, snap.files.asSequence().mapNotNull { f -> f.text?.let { f.path to it } })
                }
                when {
                    found.isEmpty() -> info("No declaration of '$name' found in the project.")
                    found.size == 1 -> applyImport(doc, found[0])
                    else -> _uiState.update { it.copy(importChoices = found, importTarget = doc.path) }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                info("Could not search for '$name': ${e.message}")
            }
        }
    }

    fun applyImport(doc: TabDoc, fq: String) {
        _uiState.update { it.copy(importChoices = null, importTarget = null) }
        val updated = ImportFix.apply(doc.text, fq, semicolon = doc.path.endsWith(".java"))
        if (updated == doc.text) info("Already imported: $fq") else { doc.replaceAll(updated); info("Added import $fq") }
    }

    fun dismissImportChoices() = _uiState.update { it.copy(importChoices = null, importTarget = null) }

    // ---- Find usages / rename symbol (through the existing project search) -----------------------------------

    private fun searchFor(word: String, replacement: String?) {
        _uiState.update {
            it.copy(
                repoTab = RepoTab.SEARCH, selectedPaths = emptySet(),
                search = it.search.copy(
                    mode = SearchMode.CONTENT, hasSearched = false, queryError = null,
                    options = it.search.options.copy(query = word, replacement = replacement.orEmpty(), replaceMode = replacement != null, wholeWord = true, caseSensitive = true, useRegex = false, scopePath = "")
                )
            )
        }
        runSearch()
    }

    fun findUsages(from: TabDoc) {
        val word = Definitions.wordAt(from.text, from.tfv.selection.start)
        if (!Definitions.isIdentifier(word)) { info("Put the caret on a name first."); return }
        searchFor(word, null)
    }

    /** Opens the project search prepared to replace every whole-word occurrence of the name under the caret. */
    fun renameSymbol(from: TabDoc, newName: String) {
        val word = Definitions.wordAt(from.text, from.tfv.selection.start)
        if (!Definitions.isIdentifier(word)) { info("Put the caret on a name first."); return }
        if (!Definitions.isIdentifier(newName)) { info("'$newName' is not a valid name."); return }
        if (newName == word) return
        searchFor(word, newName)
        info("Review the matches, untick any you want to keep, then press Replace all. The edits go to Changes.")
    }

    // ---- One-tap fixes & templates ---------------------------------------------------------------------------

    /** Adds include(":module") lines to settings.gradle(.kts) for modules that have a build file but are not listed. */
    fun fixSettingsIncludes() {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val tree = treeEntries(c)
                val live = effectiveTree(tree, workspace.pending, workspace.docs).entries.filter { !it.isDir }.map { it.path }.toSet()
                val settingsPath = listOf("settings.gradle.kts", "settings.gradle").firstOrNull { it in live }
                if (settingsPath == null) { info("No settings.gradle(.kts) found."); return@launch }
                val text = workspace.find(settingsPath)?.takeIf { it.isText }?.text
                    ?: workspace.pending.adds[settingsPath]?.let { String(it, Charsets.UTF_8) }
                    ?: api.openFile(c.token, c.owner, c.name, settingsPath, c.branch).text.orEmpty()
                val missing = ProjectCheck.unlistedModules(live, text)
                if (missing.isEmpty()) { info("Every module is already listed."); return@launch }
                val fixed = ProjectCheck.addIncludes(text, missing, settingsPath.endsWith(".kts"))
                val doc = workspace.find(settingsPath)
                if (doc != null && doc.isText) doc.replaceAll(fixed) else stageAdd(settingsPath, fixed.toByteArray(Charsets.UTF_8))
                info("Added ${missing.size} include line(s) to $settingsPath: ${missing.joinToString()}. Commit it from Changes.")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                reportError("Could not fix settings.gradle", e)
            }
        }
    }

    fun stageAndroidWorkflow() {
        stageAdd(ProjectCheck.templateWorkflowPath, ProjectCheck.androidWorkflowTemplate().toByteArray(Charsets.UTF_8))
        _uiState.update { it.copy(repoTab = RepoTab.CHANGES) }
        info("Staged ${ProjectCheck.templateWorkflowPath}. Commit it to start building the APK on every push.")
    }

    /** Suggested commit message for what is staged right now. */
    fun suggestCommitMessage(): String {
        val pend = workspace.pending
        val dirty = workspace.docs.filter { it.dirty }
        return CommitMessage.suggest(
            modified = dirty.filter { !it.isNew }.map { it.path },
            added = dirty.filter { it.isNew }.map { it.path } + pend.adds.keys,
            deleted = pend.deletes.keys.toList(),
            moved = pend.moves.entries.map { it.value.from to it.key }
        )
    }

    // ---- GitHub Pages ----------------------------------------------------------------------------------------

    fun enablePages() = run("Could not enable GitHub Pages") { c ->
        val url = api.enablePages(c.token, c.owner, c.name, c.branch)
        success("GitHub Pages is on: $url (it can take a minute to appear)")
    }

    // ---- Keep only the signed workflow automatic -------------------------------------------------------------

    /** Stages a manual-only version of every other workflow that triggers on push/PR. Returns the files changed. */
    private suspend fun disableOtherWorkflows(c: Ctx, keep: String): List<String> {
        val tree = treeEntries(c)
        val live = effectiveTree(tree, workspace.pending, workspace.docs).entries.filter { !it.isDir }
        val changed = ArrayList<String>()
        for (f in live) {
            val p = f.path
            if (!p.startsWith(".github/workflows/") || !(p.endsWith(".yml") || p.endsWith(".yaml")) || p == keep) continue
            val text = workspace.find(p)?.takeIf { it.isText }?.text
                ?: workspace.pending.adds[p]?.let { String(it, Charsets.UTF_8) }
                ?: runCatching { api.openFile(c.token, c.owner, c.name, p, c.branch).text }.getOrNull()
                ?: continue
            val off = SigningSetup.disableTriggers(text) ?: continue
            stageAdd(p, off.toByteArray(Charsets.UTF_8))
            changed += p.substringAfterLast('/')
        }
        return changed
    }

    /** Removes staged uploads whose content is identical to what GitHub already has. */
    fun dropUnchangedAdds() {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val remote = treeEntries(c).filter { !it.isDir }.associate { it.path to it.sha }
                val same = workspace.pending.adds.filter { (p, b) -> remote[p] != null && remote[p] == GitHash.blobSha(b) }.keys.toList()
                same.forEach { workspace.pending.adds.remove(it) }
                info(if (same.isEmpty()) "Every staged file really differs from GitHub." else "Removed ${same.size} identical file(s) from the changes.")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                reportError("Could not compare with GitHub", e)
            }
        }
    }

    /** Stages the deletion of ONE file path (file must exist in the working tree). */
    private fun stageDeletePath(path: String, tree: List<TreeFile>) {
        val pend = workspace.pending
        when {
            pend.adds.remove(path) != null -> {}
            pend.moves.containsKey(path) -> { val m = pend.moves.remove(path)!!; pend.deletes[m.from] = PendingDelete(m.sha, m.size) }
            else -> {
                val doc = workspace.find(path)
                if (doc != null && doc.isNew) { /* local-only file: just closed below */ }
                else {
                    val e = tree.firstOrNull { it.path == path && !it.isDir }
                    if (e != null) pend.deletes[path] = PendingDelete(e.sha, e.size)
                }
            }
        }
        workspace.find(path)?.let { workspace.close(it) }
    }

    // ---------------------------------------------------------------------------------------------
    // Create file / folder
    // ---------------------------------------------------------------------------------------------

    fun createNewFileOrFolder(name: String, isFolder: Boolean, initialContent: String) {
        val c = ctx() ?: return
        val cleanName = name.trim().trim('/')
        if (cleanName.isEmpty()) return

        val basePrefix = c.state.currentPath.trim('/')
        val targetPath = if (isFolder) {
            val folderPath = if (basePrefix.isEmpty()) cleanName else "$basePrefix/$cleanName"
            "$folderPath/.gitkeep"
        } else {
            if (basePrefix.isEmpty()) cleanName else "$basePrefix/$cleanName"
        }
        val bytes = if (isFolder) ByteArray(0) else initialContent.toByteArray(Charsets.UTF_8)

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val raw = api.uploadOrReplaceFile(
                    token = c.token,
                    owner = c.owner,
                    repo = c.name,
                    branch = if (c.state.branches.isEmpty()) null else c.branch,
                    repoPath = targetPath,
                    bytes = bytes,
                    commitMessage = if (isFolder) "Create folder $cleanName" else "Create $cleanName"
                )
                _uiState.update { it.copy(isLoading = false, commits = CommitsState()) }
                success(
                    if (isFolder) "Created folder '$cleanName'" else "Created file '$cleanName'",
                    commitSha = api.extractCommitSha(raw)
                )
                refreshCurrentPath()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
                reportError("Could not create '$cleanName'", e)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Editor workspace: tabs, explorer, source control
    // ---------------------------------------------------------------------------------------------

    fun openFile(item: GitHubContentItem) = openDoc(item.path)

    fun openFileByPath(path: String) = openDoc(path)

    fun openDoc(path: String, line: Int? = null) {
        val c = ctx() ?: return
        _uiState.update { it.copy(repoTab = RepoTab.EDITOR, selectedPaths = emptySet()) }
        revealInExplorer(path)
        val existing = workspace.find(path)
        if (existing != null) {
            workspace.activate(existing)
            if (line != null && existing.isText) existing.reveal = EditorOps.offsetOfLine(existing.text, line)
            return
        }
        val doc = TabDoc(path)
        workspace.add(doc)
        viewModelScope.launch {
            try {
                val f = api.openFile(c.token, c.owner, c.name, path, c.branch)
                when {
                    f.tooLarge -> { doc.size = f.size; doc.kind = DocKind.TOO_LARGE }
                    f.imageBytes != null -> { doc.imageBytes = f.imageBytes; doc.size = f.size; doc.sha = f.sha; doc.kind = DocKind.IMAGE }
                    f.isBinary -> { doc.size = f.size; doc.sha = f.sha; doc.kind = DocKind.BINARY }
                    else -> {
                        doc.loadText(f.text ?: "", f.sha, f.size)
                        if (line != null) doc.reveal = EditorOps.offsetOfLine(doc.text, line)
                    }
                }
            } catch (e: Exception) {
                val meta = if (e is GitHubApiException && e.code == 0) offlineStore.get(c.repo.fullName, c.branch) else null
                val bytes = meta?.let { offlineStore.readBytes(c.repo.fullName, c.branch, path) }
                if (meta != null && bytes != null) {
                    val sha = meta.files.firstOrNull { it.path == path }?.sha
                    val ext = path.substringAfterLast('.', "").lowercase()
                    val text = if (ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")) null else decodeUtf8OrNull(bytes)
                    when {
                        text != null -> { doc.loadText(text, sha, bytes.size.toLong()); if (line != null) doc.reveal = EditorOps.offsetOfLine(doc.text, line) }
                        ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp") -> { doc.imageBytes = bytes; doc.size = bytes.size.toLong(); doc.sha = sha; doc.kind = DocKind.IMAGE }
                        else -> { doc.size = bytes.size.toLong(); doc.sha = sha; doc.kind = DocKind.BINARY }
                    }
                    _uiState.update { it.copy(offlineMode = true) }
                } else {
                    workspace.close(doc)
                    reportError("Could not open '${doc.name}'", e)
                }
            }
        }
    }

    /** Throws away local edits and loads the file again from GitHub. */
    fun reloadDoc(doc: TabDoc) {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val f = api.openFile(c.token, c.owner, c.name, doc.path, c.branch)
                if (f.text != null) doc.loadText(f.text, f.sha, f.size)
                info("Reloaded '${doc.name}' from GitHub")
            } catch (e: Exception) {
                reportError("Could not reload '${doc.name}'", e)
            }
        }
    }

    fun newFile(path: String, content: String = "") {
        val clean = path.trim().trim('/')
        if (clean.isEmpty()) return
        val existing = workspace.find(clean)
        if (existing != null || _uiState.value.explorer.entries.any { it.path == clean && !it.isDir }) {
            if (existing != null) workspace.activate(existing)
            _uiState.update { it.copy(repoTab = RepoTab.EDITOR) }
            info("'$clean' already exists.")
            return
        }
        val doc = TabDoc(clean)
        doc.loadText(content, null, 0, isNew = true)
        workspace.add(doc)
        _uiState.update { it.copy(repoTab = RepoTab.EDITOR) }
        revealInExplorer(clean)
    }

    fun closeDoc(doc: TabDoc) = workspace.close(doc)

    fun notify(text: String) = info(text)

    // --- Drafts: unsaved edits survive the app being closed ---

    private val draftJson = Json { ignoreUnknownKeys = true }

    private fun draftFile(fullName: String): File {
        val dir = File(getApplication<Application>().filesDir, "drafts").apply { mkdirs() }
        return File(dir, fullName.replace('/', '_') + ".json")
    }

    /** Saves every uncommitted edit of the open repository to private storage. */
    fun persistDrafts() {
        com.gituploader.app.data.uploadedBlobs.save()
        val repo = _uiState.value.selectedRepo ?: return
        try {
            val dirty = workspace.docs.filter { it.dirty }
            val pend = workspace.pending
            val file = draftFile(repo.fullName)
            if (dirty.isEmpty() && pend.isEmpty) {
                file.delete()
                return
            }
            val payload = DraftFile(
                repo.fullName, _uiState.value.selectedBranch,
                dirty.map { DraftDoc(it.path, it.isNew, it.sha, it.original, it.text, it.originPath, it.tfv.selection.start) },
                adds = pend.adds.mapValues { android.util.Base64.encodeToString(it.value, android.util.Base64.NO_WRAP) },
                deletes = pend.deletes.map { DraftDelete(it.key, it.value.sha, it.value.size) },
                moves = pend.moves.map { DraftMove(it.key, it.value.from, it.value.sha, it.value.size) }
            )
            file.writeText(draftJson.encodeToString(payload))
        } catch (_: Exception) {
            // drafts are best-effort
        }
    }

    private fun restoreDrafts(fullName: String) {
        try {
            val file = draftFile(fullName)
            if (!file.exists()) return
            val draft = draftJson.decodeFromString<DraftFile>(file.readText())
            applyDraft(draft)
            if (workspace.docs.isNotEmpty() || !workspace.pending.isEmpty) {
                workspace.active = if (workspace.docs.isEmpty()) -1 else 0
                info("Restored ${workspace.docs.size} unsaved file(s) and ${workspace.pending.count} staged operation(s) from your last session")
            }
        } catch (_: Exception) {
        }
    }

    private fun applyDraft(draft: DraftFile) {
        draft.adds.forEach { (p, b64) -> workspace.pending.adds[p] = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP) }
        draft.deletes.forEach { workspace.pending.deletes[it.path] = PendingDelete(it.sha, it.size) }
        draft.moves.forEach { workspace.pending.moves[it.to] = PendingMove(it.from, it.sha, it.size) }
        for (d in draft.docs) {
            workspace.docs.firstOrNull { it.path == d.path }?.let { workspace.close(it) }
            val doc = TabDoc(d.path)
            doc.originPath = d.originPath
            doc.loadText(d.original, d.sha, d.text.length.toLong(), d.isNew)
            doc.tfv = androidx.compose.ui.text.input.TextFieldValue(d.text, androidx.compose.ui.text.TextRange(d.caret.coerceIn(0, d.text.length)))
            doc.reveal = d.caret.coerceIn(0, d.text.length)
            doc.pushHistory()
            workspace.docs.add(doc)
        }
    }

    // --- Stash: set the current uncommitted work aside and bring it back later ---

    private fun stashDir(fullName: String): File =
        File(File(getApplication<Application>().filesDir, "stash"), fullName.replace('/', '_')).apply { mkdirs() }

    private fun stashFiles(fullName: String): List<File> =
        stashDir(fullName).listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.name } ?: emptyList()

    fun refreshStashCount(fullName: String? = _uiState.value.selectedRepo?.fullName) {
        _uiState.update { it.copy(stashCount = fullName?.let { n -> stashFiles(n).size } ?: 0) }
    }

    fun stashChanges() {
        val repo = _uiState.value.selectedRepo ?: return
        val dirty = workspace.docs.filter { it.dirty }
        val pend = workspace.pending
        if (dirty.isEmpty() && pend.isEmpty) { info("Nothing to stash."); return }
        try {
            val payload = DraftFile(
                repo.fullName, _uiState.value.selectedBranch,
                dirty.map { DraftDoc(it.path, it.isNew, it.sha, it.original, it.text, it.originPath, it.tfv.selection.start) },
                adds = pend.adds.mapValues { android.util.Base64.encodeToString(it.value, android.util.Base64.NO_WRAP) },
                deletes = pend.deletes.map { DraftDelete(it.key, it.value.sha, it.value.size) },
                moves = pend.moves.map { DraftMove(it.key, it.value.from, it.value.sha, it.value.size) }
            )
            File(stashDir(repo.fullName), "${System.currentTimeMillis()}.json").writeText(draftJson.encodeToString(payload))
        } catch (e: Exception) {
            reportError("Could not stash changes", e); return
        }
        val n = dirty.size + pend.count
        unstageAll()
        dirty.toList().forEach { discardDoc(it) }
        persistDrafts()
        refreshStashCount()
        info("Stashed $n change(s). Bring them back with \"Pop stash\".")
    }

    fun popStash() {
        val repo = _uiState.value.selectedRepo ?: return
        val f = stashFiles(repo.fullName).lastOrNull() ?: run { info("No stash saved for this repository."); return }
        try {
            val draft = draftJson.decodeFromString<DraftFile>(f.readText())
            applyDraft(draft)
            f.delete()
            if (workspace.docs.isNotEmpty()) workspace.active = workspace.docs.size - 1
            refreshStashCount()
            info("Stash applied (${draft.docs.size} file(s), ${draft.adds.size + draft.deletes.size + draft.moves.size} operation(s)).")
        } catch (e: Exception) {
            reportError("Could not apply stash", e)
        }
    }

    /** Git cannot store empty folders, so a staged .gitkeep file represents the new folder. */
    fun createFolder(path: String) {
        val clean = path.trim('/')
        if (clean.isEmpty()) return
        workspace.pending.deletes.remove("$clean/.gitkeep")
        workspace.pending.adds["$clean/.gitkeep"] = ByteArray(0)
        revealInExplorer("$clean/.gitkeep")
        info("Folder '$clean' staged — commit from the Changes tab")
    }

    /** Points the Files tab / upload queue at [folder]. */
    fun setUploadFolder(folder: String) {
        navigateToPath(folder.trim('/'))
    }

    fun discardDoc(doc: TabDoc) {
        if (doc.isNew) workspace.close(doc) else doc.discardChanges()
    }

    fun deleteDocFile(doc: TabDoc) {
        if (doc.isNew) {
            workspace.close(doc)
            return
        }
        deleteItems(listOf(GitHubContentItem(name = doc.name, path = doc.path, sha = doc.sha ?: "", size = doc.size, type = "file")))
    }

    fun updateSettings(transform: (EditorSettings) -> EditorSettings) {
        val next = transform(_uiState.value.settings)
        settingsStore.save(next)
        _uiState.update { it.copy(settings = next) }
    }

    // --- Offline copies ---

    /** Downloads [branch] of [repo] to the device so it can be used without a connection. */
    fun saveOffline(repo: GitHubRepo, branch: String = repo.defaultBranch) {
        val token = token() ?: return
        _uiState.update { it.copy(download = DownloadState("Saving ${repo.name} ($branch) for offline use…")) }
        viewModelScope.launch {
            try {
                val head = api.getBranchHead(token, repo.owner.login, repo.name, branch)
                val names = try { api.listBranches(token, repo.owner.login, repo.name).map { it.name } } catch (e: Exception) { if (e is CancellationException) throw e; listOf(branch) }
                val meta = withContext(Dispatchers.IO) {
                    offlineStore.save(repo, branch, head, names) { put -> api.readArchive(token, repo.owner.login, repo.name, head) { p, b -> put(p, b) } }
                }
                _uiState.update { it.copy(offlineList = offlineStore.list(), download = null) }
                success("${repo.name} ($branch) is available offline", detail = "${meta.files.size} files • ${formatBytes(offlineStore.sizeBytes(repo.fullName, branch))}")
            } catch (e: Exception) {
                _uiState.update { it.copy(download = null) }
                reportError("Could not save the offline copy", e)
            }
        }
    }

    private fun formatBytes(b: Long) = com.gituploader.app.util.formatFileSize(b)

    fun removeOffline(fullName: String, branch: String) {
        offlineStore.delete(fullName, branch)
        _uiState.update { it.copy(offlineList = offlineStore.list()) }
        info("Removed the offline copy of $fullName ($branch)")
    }

    /** Lets you work with the saved repositories while the network is unreachable. */
    fun enterOfflineSession() {
        val list = offlineStore.list()
        if (list.isEmpty()) { info("No offline copies saved yet."); return }
        _uiState.update {
            it.copy(
                isCheckingAuth = false, user = GitHubUser(login = "offline"), offlineSession = true, authError = null, hasSavedSession = false,
                repos = list.map { m -> m.repo }.distinctBy { r -> r.id }, offlineList = list
            )
        }
    }

    // --- Explorer tree ---

    private fun revealInExplorer(path: String) {
        val parents = path.split('/').dropLast(1).runningReduce { acc, part -> "$acc/$part" }
        if (parents.isEmpty()) return
        _uiState.update { it.copy(explorer = it.explorer.copy(expanded = it.explorer.expanded + parents)) }
    }

    fun loadExplorer(force: Boolean = false) {
        val c = ctx() ?: return
        val ex = c.state.explorer
        if (ex.loading || (ex.loaded && !force)) return
        _uiState.update { it.copy(explorer = it.explorer.copy(loading = true)) }
        viewModelScope.launch {
            try {
                val (entries, truncated) = fetchTree(c)
                _uiState.update { it.copy(explorer = it.explorer.copy(entries = entries, loading = false, loaded = true, truncated = truncated)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(explorer = it.explorer.copy(loading = false)) }
                reportError("Could not load the file tree", e)
            }
        }
    }

    private fun reloadExplorerIfLoaded() {
        if (_uiState.value.explorer.loaded) loadExplorer(force = true)
    }

    fun toggleExpand(path: String) {
        _uiState.update {
            val cur = it.explorer.expanded
            it.copy(explorer = it.explorer.copy(expanded = if (path in cur) cur - path else cur + path))
        }
    }

    fun collapseAll() {
        _uiState.update { it.copy(explorer = it.explorer.copy(expanded = emptySet())) }
    }

    // --- Source control ---


    /** Gradle structure problems the commit would introduce (missing modules etc.), found before CI does. */
    private suspend fun preflightWarnings(c: Ctx, docs: List<TabDoc>, adds: Map<String, ByteArray>, dels: Map<String, *>, mvs: Map<String, *>): List<String> {
        fun gradle(p: String) = p.endsWith(".gradle") || p.endsWith(".gradle.kts")
        val touched = docs.any { gradle(it.path) } || adds.keys.any(::gradle) || dels.keys.any(::gradle) || mvs.isNotEmpty() || dels.size >= 5 || adds.size >= 20
        if (!touched) return emptyList()
        return try {
            val tree = treeEntries(c)
            val live = effectiveTree(tree, workspace.pending, workspace.docs).entries.filter { !it.isDir }
            val paths = live.map { it.path }.toSet()
            val local = HashMap<String, String>()
            workspace.docs.forEach { if (it.isText) local[it.path] = it.text }
            workspace.pending.adds.forEach { (k, v) -> if (gradle(k) && v.size < 200_000) local[k] = String(v, Charsets.UTF_8) }
            var reads = 0
            val remote = HashMap<String, String>()
            for (p in paths.filter(::gradle)) {
                if (p in local || reads >= 30) continue
                reads++
                runCatching { api.openFile(c.token, c.owner, c.name, p, c.branch).text }.getOrNull()?.let { remote[p] = it }
            }
            ProjectCheck.gradle(paths) { local[it] ?: remote[it] }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            emptyList()
        }
    }

    fun dismissConflicts() {
        _uiState.update { it.copy(changes = ChangesState()) }
    }

    /**
     * Commits everything the user ticked — edited/new files, uploads, deletions and moves — as ONE commit.
     * Every item is compared with the version on GitHub first: if somebody changed it since it was staged,
     * the user must decide.
     */
    fun commitChanges(sel: ChangeSelection, message: String, newBranch: String?, overwrite: Boolean = false, openPr: Boolean = false, ignoreSecrets: Boolean = false, ignorePreflight: Boolean = false) {
        val c = ctx() ?: return
        val pend = workspace.pending
        val docs = workspace.docs.filter { it.path in sel.docs && it.dirty }
        val dels = pend.deletes.filterKeys { it in sel.deletes }
        val mvs = pend.moves.filterKeys { it in sel.moves }
        val adds = pend.adds.filterKeys { it in sel.adds }
        val total = docs.size + dels.size + mvs.size + adds.size
        if (total == 0) { info("There are no changes to commit."); return }
        val msg = message.trim()
        if (msg.isEmpty()) { info("Enter a commit message."); return }
        val target = newBranch?.trim()?.ifEmpty { null }
        if (!ignoreSecrets) {
            val texts = docs.associate { it.path to it.text } +
                adds.filterValues { it.size < 1_000_000 }.mapValues { String(it.value, Charsets.UTF_8) }
            val found = SecretScanner.scanAll(texts)
            if (found.isNotEmpty()) { _uiState.update { it.copy(changes = ChangesState(secrets = found)) }; return }
        }
        _uiState.update { it.copy(changes = ChangesState(committing = true, progress = "Checking for conflicts…")) }
        commitJob = viewModelScope.launch {
            try {
                if (!ignorePreflight) {
                    val warnings = preflightWarnings(c, docs, adds, dels, mvs)
                    if (warnings.isNotEmpty()) { _uiState.update { it.copy(changes = ChangesState(preflight = warnings)) }; return@launch }
                }
                val head = try {
                    api.getBranchHead(c.token, c.owner, c.name, c.branch)
                } catch (e: GitHubApiException) {
                    if (e.code == 404 || e.code == 409) null else throw e
                }
                if (head == null) {
                    if (target != null || dels.isNotEmpty() || mvs.isNotEmpty()) throw GitHubApiException("The repository has no commits yet; only new files can be committed.")
                    val all = docs.map { it.path to it.text.toByteArray(Charsets.UTF_8) } + adds.map { it.key to it.value }
                    all.forEachIndexed { i, (path, bytes) ->
                        _uiState.update { it.copy(changes = it.changes.copy(progress = "Uploading ${i + 1}/${all.size}…")) }
                        api.uploadOrReplaceFile(c.token, c.owner, c.name, null, path, bytes, msg)
                    }
                    docs.forEach { it.markCommitted(GitHash.blobSha(it.text), it.text) }
                    adds.keys.forEach { pend.adds.remove(it) }
                    _uiState.update { it.copy(changes = ChangesState(), commits = CommitsState(), explorer = ExplorerState()) }
                    success("Committed $total change(s)", detail = msg)
                    refreshCurrentPath()
                    return@launch
                }
                if (!overwrite) {
                    val (shas, truncated) = api.getBlobShas(c.token, c.owner, c.name, head)
                    if (!truncated) {
                        val conflicts = buildList {
                            docs.forEach { d -> if (d.isNew) { if (shas.containsKey(d.path)) add(d.path) } else if (shas[d.originPath ?: d.path] != d.sha) add(d.path) }
                            dels.forEach { (p, d) -> if (shas[p] != d.sha) add(p) }
                            mvs.forEach { (_, m) -> if (shas[m.from] != m.sha) add(m.from) }
                        }.distinct()
                        if (conflicts.isNotEmpty()) {
                            _uiState.update { it.copy(changes = ChangesState(conflicts = conflicts)) }
                            return@launch
                        }
                    }
                }
                var branch = c.branch
                if (target != null) {
                    _uiState.update { it.copy(changes = it.changes.copy(progress = "Creating branch $target…")) }
                    api.createBranch(c.token, c.owner, c.name, target, c.branch)
                    branch = target
                }
                val sha = api.commitStagedTree(
                    token = c.token, owner = c.owner, repo = c.name, branch = branch, expectedHeadSha = head,
                    texts = docs.associate { it.path to it.text }, binaries = adds,
                    deletes = dels.keys, moves = mvs.mapValues { it.value.from }, commitMessage = msg,
                    onProgress = { done, tot, path ->
                        _uiState.update { it.copy(changes = it.changes.copy(progress = "Uploading $done/$tot — $path")) }
                    }
                )
                docs.forEach { it.markCommitted(GitHash.blobSha(it.text), it.text) }
                workspace.docs.forEach { d -> if (mvs.containsKey(d.path)) d.originPath = d.path }
                dels.keys.forEach { pend.deletes.remove(it) }
                mvs.keys.forEach { pend.moves.remove(it) }
                adds.keys.forEach { pend.adds.remove(it) }
                if (target != null) {
                    val branches = try { api.listBranches(c.token, c.owner, c.name) } catch (e: Exception) { if (e is CancellationException) throw e; c.state.branches }
                    _uiState.update { it.copy(branches = branches, selectedBranch = target) }
                }
                _uiState.update { it.copy(changes = ChangesState(), commits = CommitsState(), explorer = ExplorerState()) }
                val parts = listOfNotNull(
                    (docs.size + adds.size).takeIf { it > 0 }?.let { "$it added/edited" },
                    mvs.size.takeIf { it > 0 }?.let { "$it moved" },
                    dels.size.takeIf { it > 0 }?.let { "$it deleted" }
                ).joinToString(", ")
                success(
                    "Committed $total change(s) ($parts)" + if (target != null) " to new branch '$target'" else "",
                    detail = msg, commitSha = sha
                )
                refreshCurrentPath()
                if (openPr && target != null) {
                    _uiState.update { it.copy(prDraft = PrDraft(head = target, base = c.branch, title = msg.lines().first())) }
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(changes = ChangesState()) }
                info("Commit cancelled. Files already uploaded are kept, so retrying is fast.")
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(changes = ChangesState()) }
                reportError("Commit failed", e)
            }
        }
    }

    fun cancelCommit() { commitJob?.cancel() }

    fun unstageDelete(path: String) { workspace.pending.deletes.remove(path) }
    fun unstageMove(newPath: String) {
        val m = workspace.pending.moves.remove(newPath) ?: return
        workspace.find(newPath)?.let { it.path = m.from }
    }
    fun unstageAdd(path: String) { workspace.pending.adds.remove(path) }
    fun unstageAll() { workspace.pending.deletes.clear(); workspace.pending.moves.entries.toList().forEach { unstageMove(it.key) }; workspace.pending.adds.clear() }

    fun dismissPrDraft() {
        _uiState.update { it.copy(prDraft = null) }
    }

    // ---------------------------------------------------------------------------------------------
    // Move / delete
    // ---------------------------------------------------------------------------------------------

    fun requestMoveItems(items: List<GitHubContentItem>) {
        if (items.isEmpty()) return
        val c = ctx() ?: return
        _uiState.update { it.copy(moveTargets = items) }
        viewModelScope.launch {
            val folders = api.listAllDirectoryPaths(c.token, c.owner, c.name, c.branch)
            _uiState.update { it.copy(allRepoFolders = folders) }
        }
    }

    fun dismissMoveDialog() {
        _uiState.update { it.copy(moveTargets = null) }
    }

    /** STAGES the move/rename (like `git mv`); it becomes a commit from the Changes tab. */
    fun confirmMoveItems(destinationFolder: String, singleRenameName: String?, commitMessage: String) {
        val c = ctx() ?: return
        val targets = c.state.moveTargets ?: return
        _uiState.update { it.copy(moveTargets = null) }
        viewModelScope.launch {
            try {
                val tree = treeEntries(c)
                val pend = workspace.pending
                var moved = 0
                for (item in targets) {
                    val src = item.path.trim('/')
                    val newName = if (targets.size == 1 && !singleRenameName.isNullOrBlank()) singleRenameName.trim().trim('/') else item.name
                    val newBase = joinPath(destinationFolder, newName)
                    if (newBase == src) continue
                    if (item.type == "dir" && newBase.startsWith("$src/")) throw GitHubApiException("Cannot move folder '${item.name}' inside itself.")
                    val live = effectiveTree(tree, pend, workspace.docs).entries.filter { !it.isDir }
                    val livePaths = live.map { it.path }.toSet()
                    val files = if (item.type == "dir") live.filter { it.path.startsWith("$src/") } else live.filter { it.path == src }
                    if (files.isEmpty()) throw GitHubApiException("'${item.path}' was not found in the working tree.")
                    for (f in files) {
                        val target = if (item.type == "dir") newBase + f.path.removePrefix(src) else newBase
                        if (target in livePaths) throw GitHubApiException("'$target' already exists.")
                        val doc = workspace.find(f.path)
                        when {
                            pend.adds.containsKey(f.path) -> pend.adds[target] = pend.adds.remove(f.path)!!
                            doc != null && doc.isNew -> {}
                            pend.moves.containsKey(f.path) -> {
                                val m = pend.moves.remove(f.path)!!
                                if (target != m.from) pend.moves[target] = m
                            }
                            else -> pend.moves[target] = PendingMove(f.path, f.sha, f.size)
                        }
                        doc?.path = target
                        moved++
                    }
                }
                _uiState.update { it.copy(selectedPaths = emptySet()) }
                info("Staged $moved move(s) — commit from the Changes tab")
            } catch (e: Exception) {
                reportError("Move failed", e)
            }
        }
    }

    /** STAGES deletions (files or whole folders); they become a commit from the Changes tab. */
    fun deleteItems(items: List<GitHubContentItem>) {
        if (items.isEmpty()) return
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val tree = treeEntries(c)
                val live = effectiveTree(tree, workspace.pending, workspace.docs).entries.filter { !it.isDir }
                val paths = LinkedHashSet<String>()
                for (it in items) {
                    val p = it.path.trim('/')
                    if (it.type == "dir") live.filter { f -> f.path.startsWith("$p/") }.forEach { f -> paths += f.path } else paths += p
                }
                if (paths.isEmpty()) throw GitHubApiException("Nothing to delete: the selection was not found in the working tree.")
                paths.forEach { stageDeletePath(it, tree) }
                _uiState.update { it.copy(selectedPaths = emptySet()) }
                info("Staged ${paths.size} deletion(s) — commit from the Changes tab")
            } catch (e: Exception) {
                reportError("Could not stage the deletion", e)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Downloads
    // ---------------------------------------------------------------------------------------------

    private suspend fun <T> withDownload(label: String, block: suspend () -> T): T? {
        _uiState.update { it.copy(download = DownloadState(label)) }
        return try {
            block()
        } finally {
            _uiState.update { it.copy(download = null) }
        }
    }

    /** Downloads one file as-is, or several files/folders as a ZIP. */
    fun downloadItems(items: List<GitHubContentItem>) {
        if (items.isEmpty()) return
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val saved: SavedFile? = if (items.size == 1 && items.first().type != "dir") {
                    val file = items.first()
                    withDownload("Downloading ${file.name}…") {
                        val bytes = api.downloadFile(c.token, c.owner, c.name, file.path, c.branch)
                        FileSaver.save(getApplication(), file.name) { it.write(bytes) }
                    }
                } else {
                    val zipName = if (items.size == 1) "${items.first().name}.zip" else "${c.name}-selection.zip"
                    withDownload("Preparing $zipName…") {
                        FileSaver.save(getApplication(), zipName, "application/zip") { out ->
                            api.exportZip(
                                c.token, c.owner, c.name, c.branch,
                                items.map { GitHubApiClient.ZipSelection(it.path, it.type == "dir") },
                                out
                            )
                        }
                    }
                }
                if (saved != null) {
                    _uiState.update { it.copy(selectedPaths = emptySet()) }
                    success("Downloaded to ${saved.displayPath}", saved = saved)
                }
            } catch (e: Exception) {
                reportError("Download failed", e)
            }
        }
    }

    fun downloadRepoZip() {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val name = "${c.name}-${c.branch.replace('/', '-')}.zip"
                val saved = withDownload("Downloading $name…") {
                    FileSaver.save(getApplication(), name, "application/zip") { out ->
                        api.exportZip(c.token, c.owner, c.name, c.branch, emptyList(), out)
                    }
                }
                if (saved != null) success("Downloaded to ${saved.displayPath}", saved = saved)
            } catch (e: Exception) {
                reportError("Repository download failed", e)
            }
        }
    }

    fun saveTextToDownloads(fileName: String, text: String) {
        viewModelScope.launch {
            try {
                val saved = FileSaver.save(getApplication(), fileName, "text/plain") { it.write(text.toByteArray(Charsets.UTF_8)) }
                success("Saved to ${saved.displayPath}", saved = saved)
            } catch (e: Exception) {
                reportError("Could not save $fileName", e)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Commits
    // ---------------------------------------------------------------------------------------------

    fun loadCommits(reset: Boolean = true, pathFilter: String? = _uiState.value.commits.pathFilter) {
        val c = ctx() ?: return
        val cur = c.state.commits
        if (!reset && (cur.loading || cur.loadingMore || !cur.hasMore)) return
        val page = if (reset) 1 else cur.page + 1
        _uiState.update {
            it.copy(
                commits = if (reset) {
                    it.commits.copy(loading = true, items = emptyList(), pathFilter = pathFilter, hasMore = false)
                } else {
                    it.commits.copy(loadingMore = true)
                }
            )
        }
        viewModelScope.launch {
            try {
                val list = api.listCommits(c.token, c.owner, c.name, c.branch, pathFilter, page, PAGE_SIZE)
                _uiState.update {
                    it.copy(
                        commits = it.commits.copy(
                            items = if (reset) list else (it.commits.items + list).distinctBy { c -> c.sha },
                            page = page,
                            hasMore = list.size >= PAGE_SIZE,
                            loading = false,
                            loadingMore = false,
                            loaded = true
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(commits = it.commits.copy(loading = false, loadingMore = false, loaded = true)) }
                reportError("Could not load commits", e)
            }
        }
    }

    fun showHistoryFor(path: String?) {
        _uiState.update { it.copy(repoTab = RepoTab.GITHUB, githubSub = 0, selectedPaths = emptySet()) }
        loadCommits(reset = true, pathFilter = path?.trim('/')?.ifEmpty { null })
    }

    fun openCommit(sha: String, summary: GitHubCommitSummary? = null) {
        val c = ctx() ?: return
        _uiState.update { it.copy(commitDetail = CommitDetailState(sha = sha, summary = summary)) }
        viewModelScope.launch {
            try {
                val (commit, runs) = coroutineScope {
                    val a = async { api.getCommit(c.token, c.owner, c.name, sha) }
                    val b = async {
                        try {
                            api.listWorkflowRuns(c.token, c.owner, c.name, headSha = sha, perPage = 10)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            emptyList()
                        }
                    }
                    a.await() to b.await()
                }
                _uiState.update { s ->
                    if (s.commitDetail?.sha == sha) {
                        s.copy(commitDetail = s.commitDetail.copy(commit = commit, runs = runs, loading = false))
                    } else s
                }
            } catch (e: Exception) {
                _uiState.update { s -> s.copy(commitDetail = s.commitDetail?.copy(loading = false)) }
                reportError("Could not load commit ${sha.take(7)}", e)
            }
        }
    }

    fun closeCommit() {
        _uiState.update { it.copy(commitDetail = null) }
    }

    // ---------------------------------------------------------------------------------------------
    // GitHub Actions
    // ---------------------------------------------------------------------------------------------

    fun loadWorkflowRuns(silent: Boolean = false) {
        val c = ctx() ?: return
        val a = c.state.actions
        if (!silent) _uiState.update { it.copy(actions = it.actions.copy(loading = true)) }
        viewModelScope.launch {
            try {
                val status = a.statusFilter.takeIf { it != "all" }
                val runs = api.listWorkflowRuns(
                    c.token, c.owner, c.name,
                    status = status,
                    branch = if (a.onlyCurrentBranch) c.branch else null
                )
                _uiState.update { it.copy(actions = it.actions.copy(runs = runs, loading = false, loaded = true)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(actions = it.actions.copy(loading = false, loaded = true)) }
                if (!silent) reportError("Could not load GitHub Actions runs", e)
            }
        }
    }

    fun setRunStatusFilter(status: String) {
        _uiState.update { it.copy(actions = it.actions.copy(statusFilter = status)) }
        loadWorkflowRuns()
    }

    fun toggleRunBranchFilter() {
        _uiState.update { it.copy(actions = it.actions.copy(onlyCurrentBranch = !it.actions.onlyCurrentBranch)) }
        loadWorkflowRuns()
    }

    fun openRun(run: WorkflowRun) {
        _uiState.update { it.copy(actions = it.actions.copy(detail = RunDetailState(run = run))) }
        loadRunDetail(run.id, initial = true)
    }

    fun closeRun() {
        _uiState.update { it.copy(actions = it.actions.copy(detail = null)) }
    }

    /** Called periodically while the Actions UI is visible and something is still running. */
    fun refreshActionsSilently() {
        val s = _uiState.value
        val detail = s.actions.detail
        if (detail != null) {
            loadRunDetail(detail.run.id, initial = false)
        } else {
            loadWorkflowRuns(silent = true)
        }
    }

    private val failingConclusions = setOf("failure", "timed_out", "cancelled", "startup_failure", "action_required")

    private fun loadRunDetail(runId: Long, initial: Boolean) {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val current = _uiState.value.actions.detail?.run
                val (fresh, jobs, artifacts) = coroutineScope {
                    val r = async {
                        try {
                            api.getWorkflowRun(c.token, c.owner, c.name, runId)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            current
                        }
                    }
                    val j = async { api.listRunJobs(c.token, c.owner, c.name, runId) }
                    val a = async {
                        try {
                            api.listRunArtifacts(c.token, c.owner, c.name, runId)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            emptyList()
                        }
                    }
                    Triple(r.await(), j.await(), a.await())
                }
                _uiState.update { s ->
                    val d = s.actions.detail
                    if (d == null || d.run.id != runId) s
                    else s.copy(
                        actions = s.actions.copy(
                            detail = d.copy(run = fresh ?: d.run, jobs = jobs, loading = false, artifacts = artifacts)
                        )
                    )
                }
                // Diagnose failed jobs automatically: annotations + log errors.
                jobs.filter { it.conclusion in failingConclusions }
                    .take(4)
                    .forEach { job ->
                        val d = _uiState.value.actions.detail
                        if (d != null && d.run.id == runId &&
                            job.id !in d.logs && job.id !in d.loadingLogs && job.id !in d.logErrors
                        ) {
                            loadJobDiagnostics(job.id)
                        }
                    }
            } catch (e: Exception) {
                _uiState.update { s -> s.copy(actions = s.actions.copy(detail = s.actions.detail?.copy(loading = false))) }
                if (initial) reportError("Could not load run details", e)
            }
        }
    }

    fun loadJobDiagnostics(jobId: Long) {
        val c = ctx() ?: return
        _uiState.update { s ->
            s.copy(actions = s.actions.copy(detail = s.actions.detail?.let {
                it.copy(loadingLogs = it.loadingLogs + jobId, logErrors = it.logErrors - jobId)
            }))
        }
        viewModelScope.launch {
            val annotations = try {
                api.listJobAnnotations(c.token, c.owner, c.name, jobId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                emptyList()
            }
            var logText: String? = null
            var logError: String? = null
            try {
                logText = api.getJobLog(c.token, c.owner, c.name, jobId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logError = (e as? GitHubApiException)?.let { ex ->
                    when (ex.code) {
                        404, 410 -> "Logs are not available (expired, deleted or the job has not started)."
                        else -> ex.message
                    }
                } ?: e.message ?: "Could not download the log."
            }
            val finalLog = logText
            val finalError = logError
            _uiState.update { s ->
                s.copy(actions = s.actions.copy(detail = s.actions.detail?.let { d ->
                    d.copy(
                        loadingLogs = d.loadingLogs - jobId,
                        annotations = d.annotations + (jobId to annotations),
                        logs = if (finalLog != null) d.logs + (jobId to finalLog) else d.logs,
                        logErrors = if (finalError != null) d.logErrors + (jobId to finalError) else d.logErrors
                    )
                }))
            }
        }
    }

    private fun runOperation(label: String, errorTitle: String, successText: String, closeAfter: Boolean = false, op: suspend (Ctx) -> Unit) {
        val c = ctx() ?: return
        _uiState.update { s -> s.copy(actions = s.actions.copy(detail = s.actions.detail?.copy(busy = label))) }
        viewModelScope.launch {
            try {
                op(c)
                _uiState.update { s ->
                    s.copy(actions = s.actions.copy(
                        detail = if (closeAfter) null else s.actions.detail?.copy(busy = null)
                    ))
                }
                success(successText)
                // GitHub needs a moment to reflect the new state.
                delay(1500)
                loadWorkflowRuns(silent = true)
                _uiState.value.actions.detail?.let { loadRunDetail(it.run.id, initial = false) }
            } catch (e: Exception) {
                _uiState.update { s -> s.copy(actions = s.actions.copy(detail = s.actions.detail?.copy(busy = null))) }
                reportError(errorTitle, e)
            }
        }
    }

    fun cancelRun(runId: Long) = runOperation("Cancelling…", "Could not cancel the run", "Cancel requested") {
        api.cancelRun(it.token, it.owner, it.name, runId)
    }

    fun rerunWorkflow(runId: Long) = runOperation("Re-running…", "Could not re-run the workflow", "Re-run triggered") {
        api.rerunWorkflow(it.token, it.owner, it.name, runId)
    }

    fun rerunFailedJobs(runId: Long) =
        runOperation("Re-running failed jobs…", "Could not re-run failed jobs", "Re-running failed jobs") {
            api.rerunFailedJobs(it.token, it.owner, it.name, runId)
        }

    fun deleteRun(runId: Long) =
        runOperation("Deleting…", "Could not delete the run", "Run deleted", closeAfter = true) {
            api.deleteRun(it.token, it.owner, it.name, runId)
        }

    fun loadWorkflows() {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val list = api.listWorkflows(c.token, c.owner, c.name)
                _uiState.update { it.copy(actions = it.actions.copy(workflows = list)) }
            } catch (e: Exception) {
                reportError("Could not load workflows", e)
            }
        }
    }

    fun dispatchWorkflow(workflow: WorkflowDef, ref: String) {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                api.dispatchWorkflow(c.token, c.owner, c.name, workflow.id, ref)
                success("Started '${workflow.name}' on $ref")
                delay(2500)
                loadWorkflowRuns(silent = true)
            } catch (e: Exception) {
                reportError("Could not start '${workflow.name}' (needs a workflow_dispatch trigger)", e)
            }
        }
    }

    fun downloadArtifact(artifact: WorkflowArtifact) {
        val c = ctx() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(actions = it.actions.copy(downloadingArtifactId = artifact.id)) }
            try {
                val name = if (artifact.name.endsWith(".zip", true)) artifact.name else "${artifact.name}.zip"
                val saved = FileSaver.save(getApplication(), name, "application/zip") { out ->
                    api.downloadArtifactZip(c.token, c.owner, c.name, artifact.id, out)
                }
                success("Downloaded to ${saved.displayPath}", saved = saved)
            } catch (e: Exception) {
                reportError("Could not download artifact '${artifact.name}'", e)
            } finally {
                _uiState.update { it.copy(actions = it.actions.copy(downloadingArtifactId = null)) }
            }
        }
    }

    /** Downloads an Actions artifact, pulls the .apk out of it and hands it to the system installer. */
    /** APK that is downloaded and waiting for the "install unknown apps" permission. */
    private var pendingApk: File? = null

    /**
     * Downloads (once) and installs an Actions artifact. The APK stays cached in app storage, so a failed install,
     * a missing permission or a cancelled prompt never needs a second download: press Install again.
     */
    fun installArtifact(artifact: WorkflowArtifact) {
        val c = ctx() ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(actions = it.actions.copy(downloadingArtifactId = artifact.id)) }
            try {
                val name = "${c.name}-${artifact.id}.apk"
                val (apk, fromCache) = withContext(Dispatchers.IO) {
                    val dir = AppUpdater.updatesDir(app)
                    AppUpdater.pruneExcept(dir, name)
                    val cached = File(dir, name)
                    if (AppUpdater.isValidApk(cached)) cached to true
                    else {
                        cached.delete()
                        val zip = File(dir, "artifact.zip.part")
                        try {
                            zip.outputStream().use { out -> api.downloadArtifactZip(c.token, c.owner, c.name, artifact.id, out) }
                            AppUpdater.extractApk(zip, dir, "$name.part").also { it.renameTo(cached) }
                        } finally { zip.delete(); File(dir, "$name.part").delete() }
                        cached to false
                    }
                }
                if (!AppUpdater.isValidApk(apk)) throw IllegalStateException("The downloaded APK is damaged. Press Install again to download it afresh.").also { apk.delete() }
                val installed = AppUpdater.signatureSha256(app)
                val incoming = AppUpdater.apkSignatureSha256(app, apk)
                if (installed != null && incoming != null && installed != incoming) {
                    info("This build is signed with a different key than the installed app, so Android will refuse the update. Uninstall GitUploader once (or set up stable signing), then install. The file is saved, no new download needed.")
                } else if (fromCache) info("Using the APK already downloaded.")
                if (!AppUpdater.canInstall(app)) {
                    pendingApk = apk
                    info("Allow \"Install unknown apps\" for GitUploader. The install continues automatically when you come back.")
                    AppUpdater.openInstallPermissionSettings(app)
                } else AppUpdater.install(app, apk)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                reportError("Could not install '${artifact.name}'. Press Install again: a finished download is kept.", e)
            } finally {
                _uiState.update { it.copy(actions = it.actions.copy(downloadingArtifactId = null)) }
            }
        }
    }

    /** Removes APKs downloaded more than a day ago (called at start-up). */
    fun cleanOldDownloads() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { AppUpdater.cleanOld(AppUpdater.updatesDir(getApplication()), 24L * 3600 * 1000) }
        }
    }

    /** Frees the space used by downloaded APKs; returns a message for the user. */
    fun clearDownloadedApks() {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { runCatching { AppUpdater.clearAll(AppUpdater.updatesDir(getApplication())) }.getOrDefault(0L) }
            pendingApk = null
            info("Deleted downloaded APKs (${formatFileSize(freed)} freed).")
        }
    }

    /** Called when the app returns to the foreground: finishes an install that was waiting for the permission. */
    fun resumePendingInstall() {
        val apk = pendingApk ?: return
        val app = getApplication<Application>()
        if (!AppUpdater.canInstall(app)) return
        pendingApk = null
        if (AppUpdater.isValidApk(apk)) AppUpdater.install(app, apk)
    }

    fun downloadRunLogs(runId: Long) {
        val c = ctx() ?: return
        viewModelScope.launch {
            try {
                val saved = withDownload("Downloading logs…") {
                    FileSaver.save(getApplication(), "${c.name}-run-$runId-logs.zip", "application/zip") { out ->
                        api.downloadRunLogsZip(c.token, c.owner, c.name, runId, out)
                    }
                }
                if (saved != null) success("Downloaded to ${saved.displayPath}", saved = saved)
            } catch (e: Exception) {
                reportError("Could not download run logs", e)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Search & replace
    // ---------------------------------------------------------------------------------------------

    fun updateSearchOptions(transform: (SearchOptions) -> SearchOptions) {
        _uiState.update { it.copy(search = it.search.copy(options = transform(it.search.options), queryError = null)) }
    }

    fun setSearchMode(mode: SearchMode) {
        _uiState.update { it.copy(search = it.search.copy(mode = mode, queryError = null, hasSearched = false)) }
    }

    /** Jump to the Search tab limited to [path] (used by the folder menu). */
    fun searchInFolder(path: String) {
        _uiState.update {
            it.copy(
                repoTab = RepoTab.SEARCH,
                selectedPaths = emptySet(),
                search = it.search.copy(options = it.search.options.copy(scopePath = path.trim('/')))
            )
        }
    }

    /** Opens the Search tab ready to look up a file by name (optionally limited to a folder). */
    fun openFileNameSearch(scopePath: String = "") {
        _uiState.update {
            it.copy(
                repoTab = RepoTab.SEARCH,
                selectedPaths = emptySet(),
                search = it.search.copy(
                    mode = SearchMode.FILES,
                    hasSearched = false,
                    options = it.search.options.copy(scopePath = scopePath.trim('/'))
                )
            )
        }
    }

    /** Lists every TODO / FIXME / HACK / XXX comment in the repository. */
    fun findTodos() {
        _uiState.update {
            it.copy(search = it.search.copy(
                mode = SearchMode.CONTENT,
                options = it.search.options.copy(query = "\\b(TODO|FIXME|HACK|XXX)\\b.*", useRegex = true, caseSensitive = true, wholeWord = false, replaceMode = false, multiline = false, dotAll = false)
            ))
        }
        runSearch()
    }

    fun toggleReplaceSelection(path: String) {
        _uiState.update {
            val cur = it.search.selectedForReplace
            it.copy(search = it.search.copy(selectedForReplace = if (path in cur) cur - path else cur + path))
        }
    }

    fun setAllReplaceSelected(selected: Boolean) {
        _uiState.update {
            it.copy(
                search = it.search.copy(
                    selectedForReplace = if (selected) it.search.results.map { r -> r.path }.toSet() else emptySet()
                )
            )
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(search = it.search.copy(searching = false, loadingSnapshot = false)) }
    }

    fun reloadSearchIndex() {
        snapshot = null
        runSearch()
    }

    private suspend fun ensureSnapshot(c: Ctx): RepoSnapshot {
        val existing = snapshot
        if (existing != null && existing.repoFullName == c.repo.fullName && existing.branch == c.branch) {
            val head = try {
                api.getBranchHead(c.token, c.owner, c.name, c.branch)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
            }
            if (head == null || head == existing.headSha) return existing
        }
        _uiState.update { it.copy(search = it.search.copy(loadingSnapshot = true, loadedFiles = 0)) }
        val fresh = try {
            try {
                api.loadSnapshot(c.token, c.owner, c.name, c.branch, onProgress = { n ->
                    _uiState.update { it.copy(search = it.search.copy(loadedFiles = n)) }
                })
            } catch (e: GitHubApiException) {
                val meta = if (e.code == 0) offlineStore.get(c.repo.fullName, c.branch) else null
                if (meta == null) throw e
                _uiState.update { it.copy(offlineMode = true) }
                withContext(Dispatchers.IO) { offlineStore.snapshot(meta) }
            }
        } finally {
            _uiState.update { it.copy(search = it.search.copy(loadingSnapshot = false)) }
        }
        snapshot = fresh
        _uiState.update { it.copy(search = it.search.copy(snapshot = fresh.toInfo())) }
        return fresh
    }

    private fun RepoSnapshot.toInfo() = SnapshotInfo(
        branch = branch,
        shortSha = headSha.take(7),
        fileCount = files.size,
        textFiles = files.count { it.text != null },
        skippedBinary = skippedBinary,
        skippedLarge = skippedLarge
    )

    fun runSearch() {
        val c = ctx() ?: return
        val opts = c.state.search.options
        val mode = c.state.search.mode
        searchJob?.cancel()
        if (opts.query.isBlank()) {
            _uiState.update { it.copy(search = it.search.copy(queryError = "Enter text to search for.")) }
            return
        }
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(search = it.search.copy(searching = true, queryError = null)) }
            try {
                val snap = ensureSnapshot(c)
                val job = coroutineContext[Job]
                if (mode == SearchMode.FILES) {
                    val hits = withContext(Dispatchers.Default) {
                        SearchEngine.findFiles(snap, opts.query, opts.scopePath)
                    }
                    _uiState.update {
                        it.copy(search = it.search.copy(searching = false, hasSearched = true, fileHits = hits, results = emptyList()))
                    }
                } else {
                    val result = withContext(Dispatchers.Default) {
                        SearchEngine.searchContent(snap, opts) { job?.isActive == false }
                    }
                    _uiState.update {
                        it.copy(
                            search = it.search.copy(
                                searching = false,
                                hasSearched = true,
                                results = result.files,
                                fileHits = emptyList(),
                                totalMatches = result.totalMatches,
                                totalFiles = result.totalFiles,
                                searchedFiles = result.searchedFiles,
                                truncated = result.truncated,
                                selectedForReplace = result.files.map { f -> f.path }.toSet()
                            )
                        )
                    }
                }
            } catch (e: SearchEngine.InvalidQueryException) {
                _uiState.update { it.copy(search = it.search.copy(searching = false, queryError = e.message)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(search = it.search.copy(searching = false)) }
                reportError("Search failed", e)
            }
        }
    }

    /** Applies the current search/replace to every checked file as ONE commit. */
    fun applyReplace(commitMessage: String) {
        val c = ctx() ?: return
        val snap = snapshot ?: run {
            info("The search index is not ready. Run the search again first.")
            return
        }
        val s = c.state.search
        val opts = s.options
        val paths = s.results.map { it.path }.filter { it in s.selectedForReplace }
        if (paths.isEmpty()) {
            info("Select at least one file to modify.")
            return
        }
        SearchEngine.validateReplacement(opts)?.let { problem ->
            _uiState.update { it.copy(search = it.search.copy(queryError = problem)) }
            return
        }
        searchJob?.cancel()
        _uiState.update { it.copy(search = it.search.copy(applying = true, applyProgress = "Preparing changes…")) }

        viewModelScope.launch {
            try {
                val pattern = SearchEngine.compile(opts)
                val byPath: Map<String, SnapshotFile> = snap.files.associateBy { it.path }
                var occurrences = 0
                val changes = withContext(Dispatchers.Default) {
                    val out = LinkedHashMap<String, String>()
                    for (p in paths) {
                        val text = byPath[p]?.text ?: continue
                        val r = SearchEngine.replaceInText(text, pattern, opts)
                        if (r.replacements > 0 && r.newText != text) {
                            out[p] = r.newText
                            occurrences += r.replacements
                        }
                    }
                    out
                }
                if (changes.isEmpty()) {
                    _uiState.update { it.copy(search = it.search.copy(applying = false, applyProgress = null)) }
                    info("Nothing to change.")
                    return@launch
                }
                val shortQuery = opts.query.take(40)
                val msg = commitMessage.trim().ifEmpty {
                    "Replace '$shortQuery' with '${opts.replacement.take(40)}' in ${changes.size} file(s)"
                }
                val sha = api.commitTextChanges(
                    token = c.token,
                    owner = c.owner,
                    repo = c.name,
                    branch = c.branch,
                    expectedHeadSha = snap.headSha,
                    changes = changes,
                    commitMessage = msg,
                    onProgress = { done, total, path ->
                        _uiState.update {
                            it.copy(search = it.search.copy(applyProgress = "Uploading $done/$total — $path"))
                        }
                    }
                )
                // Keep the in-memory snapshot in sync so we need no re-download.
                snapshot = snap.copy(
                    headSha = sha,
                    files = snap.files.map { f ->
                        val newText = changes[f.path]
                        if (newText != null) f.copy(text = newText, size = newText.toByteArray(Charsets.UTF_8).size.toLong()) else f
                    }
                )
                _uiState.update {
                    it.copy(
                        commits = CommitsState(),
                        search = it.search.copy(
                            applying = false,
                            applyProgress = null,
                            snapshot = snapshot?.toInfo()
                        )
                    )
                }
                success(
                    "Replaced $occurrences occurrence(s) in ${changes.size} file(s)",
                    detail = changes.keys.joinToString("\n"),
                    commitSha = sha
                )
                refreshCurrentPath()
                runSearch()
            } catch (e: Exception) {
                if (e is GitHubApiException && e.code == 422) snapshot = null // branch moved: reload on next search
                _uiState.update { it.copy(search = it.search.copy(applying = false, applyProgress = null)) }
                reportError("Replace failed", e)
            }
        }
    }

    companion object {
        private const val PAGE_SIZE = 30
    }
}
