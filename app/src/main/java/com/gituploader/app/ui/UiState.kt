package com.gituploader.app.ui

import com.gituploader.app.data.AppSettings
import com.gituploader.app.data.OfflineMeta
import com.gituploader.app.data.Collaborator
import com.gituploader.app.data.GistItem
import com.gituploader.app.data.LabelFull
import com.gituploader.app.data.Milestone
import com.gituploader.app.data.NotificationItem
import com.gituploader.app.data.OrgItem
import com.gituploader.app.data.ProtectionInfo
import com.gituploader.app.data.SecretName
import com.gituploader.app.data.SecurityAlert
import com.gituploader.app.data.BlameRange
import com.gituploader.app.data.CheckAnnotation
import com.gituploader.app.data.ReviewComment
import com.gituploader.app.data.ReviewDraftComment
import com.gituploader.app.util.Merge3
import com.gituploader.app.data.CommitBrief
import com.gituploader.app.data.CommitFile
import com.gituploader.app.data.CompareResult
import com.gituploader.app.data.Contributor
import com.gituploader.app.data.IssueComment
import com.gituploader.app.data.IssueItem
import com.gituploader.app.data.PullReview
import com.gituploader.app.data.PullSummary
import com.gituploader.app.data.ReleaseItem
import com.gituploader.app.data.RepoDetail
import com.gituploader.app.data.TagItem
import com.gituploader.app.data.DeviceCodeResponse
import com.gituploader.app.data.EditorSettings
import com.gituploader.app.data.FileMatches
import com.gituploader.app.data.FileNameHit
import com.gituploader.app.data.FullCommit
import com.gituploader.app.data.GitHubBranch
import com.gituploader.app.data.GitHubCommitSummary
import com.gituploader.app.data.GitHubContentItem
import com.gituploader.app.data.GitHubRepo
import com.gituploader.app.data.GitHubUser
import com.gituploader.app.data.OpenedFile
import com.gituploader.app.data.RateLimitInfo
import com.gituploader.app.data.SavedFile
import com.gituploader.app.data.SearchOptions
import com.gituploader.app.data.StagedUploadItem
import com.gituploader.app.data.WorkflowArtifact
import com.gituploader.app.data.WorkflowDef
import com.gituploader.app.data.WorkflowJob
import com.gituploader.app.data.WorkflowRun

data class UploadProgress(
    val completed: Int,
    val total: Int,
    val currentFile: String
)

/** One-shot message shown as a snackbar (optionally with a "Details" or "Open" action). */
data class SnackEvent(
    val id: Long,
    val text: String,
    val isError: Boolean,
    val errorId: Long? = null,
    val saved: SavedFile? = null
)

/** Everything we know about a failure; shown in the error-details dialog and the activity log. */
data class AppError(
    val id: Long,
    val timeMillis: Long,
    val title: String,
    val message: String,
    val exceptionType: String,
    val code: Int = 0,
    val method: String? = null,
    val url: String? = null,
    val requestId: String? = null,
    val hint: String? = null,
    val responseBody: String? = null,
    val documentationUrl: String? = null,
    val grantedScopes: String? = null,
    val neededScopes: String? = null,
    val rateLimitRemaining: Int? = null,
    val rateLimitResetEpochSec: Long? = null,
    val stackTop: String? = null,
    val repo: String? = null,
    val branch: String? = null
)

enum class ActivityKind { SUCCESS, ERROR, INFO }

data class ActivityEntry(
    val id: Long,
    val timeMillis: Long,
    val kind: ActivityKind,
    val title: String,
    val detail: String? = null,
    val repo: String? = null,
    val branch: String? = null,
    val commitSha: String? = null,
    val url: String? = null,
    val error: AppError? = null
)

data class DownloadState(val label: String)

object RepoTab {
    const val FILES = 0
    const val EDITOR = 1
    const val SEARCH = 2
    const val CHANGES = 3
    const val GITHUB = 4
    const val ACTIONS = 5
}

data class TreeFile(val path: String, val isDir: Boolean, val size: Long = 0, val sha: String = "")

data class ExplorerState(
    val entries: List<TreeFile> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val truncated: Boolean = false,
    val expanded: Set<String> = emptySet()
)

/** What the user ticked in the Changes tab (document paths, deleted paths, moved-to paths, added paths). */
data class ChangeSelection(val docs: Set<String>, val deletes: Set<String>, val moves: Set<String>, val adds: Set<String>)

data class PrDraft(val head: String, val base: String, val title: String = "", val body: String = "")

data class ChangesState(
    val committing: Boolean = false,
    val progress: String? = null,
    /** Paths whose remote version changed since they were opened (waiting for a decision). */
    val conflicts: List<String>? = null,
    /** Likely credentials found in the files about to be committed (waiting for a decision). */
    val secrets: List<com.gituploader.app.util.SecretFinding>? = null,
    /** Project structure problems found before committing (waiting for a decision). */
    val preflight: List<String>? = null
)

data class CommitsState(
    val items: List<GitHubCommitSummary> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loaded: Boolean = false,
    /** Show only commits touching this path (file or folder history). */
    val pathFilter: String? = null
)

data class CommitDetailState(
    val sha: String,
    val summary: GitHubCommitSummary? = null,
    val commit: FullCommit? = null,
    val runs: List<WorkflowRun> = emptyList(),
    val loading: Boolean = true
)

data class RunDetailState(
    val run: WorkflowRun,
    val jobs: List<WorkflowJob>? = null,
    val loading: Boolean = true,
    val annotations: Map<Long, List<CheckAnnotation>> = emptyMap(),
    val logs: Map<Long, String> = emptyMap(),
    val logErrors: Map<Long, String> = emptyMap(),
    val loadingLogs: Set<Long> = emptySet(),
    val artifacts: List<WorkflowArtifact>? = null,
    /** Label of a running operation (cancel, re-run …) */
    val busy: String? = null
)

data class ActionsState(
    val runs: List<WorkflowRun> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val statusFilter: String = "all",
    val onlyCurrentBranch: Boolean = false,
    val workflows: List<WorkflowDef> = emptyList(),
    val downloadingArtifactId: Long? = null,
    val detail: RunDetailState? = null,
    val buildInstall: BuildInstallState? = null,
    val compare: BuildCompareState? = null
)

/** Progress of "build and install": dispatch → wait → download → install. */
data class BuildInstallState(val workflowName: String, val message: String, val runId: Long? = null, val finished: Boolean = false, val failed: Boolean = false)

/** "What changed between the last good build and this one". */
data class BuildCompareState(
    val good: com.gituploader.app.data.WorkflowRun,
    val bad: com.gituploader.app.data.WorkflowRun,
    val result: com.gituploader.app.data.CompareResult? = null,
    val error: String? = null
)

data class HistoryScanState(
    val running: Boolean = true, val progress: String = "", val checked: Int = 0,
    val findings: List<com.gituploader.app.util.HistoryScan.Finding> = emptyList(), val error: String? = null
)

enum class SearchMode { CONTENT, FILES }

data class SnapshotInfo(
    val branch: String,
    val shortSha: String,
    val fileCount: Int,
    val textFiles: Int,
    val skippedBinary: Int,
    val skippedLarge: Int
)

data class SearchState(
    val options: SearchOptions = SearchOptions(),
    val mode: SearchMode = SearchMode.CONTENT,
    val loadingSnapshot: Boolean = false,
    val loadedFiles: Int = 0,
    val searching: Boolean = false,
    val snapshot: SnapshotInfo? = null,
    val fileHits: List<FileNameHit> = emptyList(),
    val results: List<FileMatches> = emptyList(),
    val totalMatches: Int = 0,
    val totalFiles: Int = 0,
    val searchedFiles: Int = 0,
    val truncated: Boolean = false,
    val hasSearched: Boolean = false,
    val selectedForReplace: Set<String> = emptySet(),
    val applying: Boolean = false,
    val applyProgress: String? = null,
    val queryError: String? = null
)

data class PullsState(val items: List<PullSummary> = emptyList(), val filter: String = "open", val loading: Boolean = false, val loaded: Boolean = false)
data class IssuesState(val items: List<IssueItem> = emptyList(), val filter: String = "open", val query: String = "", val loading: Boolean = false, val loaded: Boolean = false)
data class ReleasesState(val releases: List<ReleaseItem> = emptyList(), val tags: List<TagItem> = emptyList(), val loading: Boolean = false, val loaded: Boolean = false)
data class AboutState(
    val detail: RepoDetail? = null,
    val languages: Map<String, Long> = emptyMap(),
    val contributors: List<Contributor> = emptyList(),
    val readme: String? = null,
    val starred: Boolean? = null,
    val loading: Boolean = false,
    val loaded: Boolean = false
)
data class PrDetailState(
    val number: Int,
    val pull: PullSummary? = null,
    val files: List<CommitFile> = emptyList(),
    val commits: List<GitHubCommitSummary> = emptyList(),
    val comments: List<IssueComment> = emptyList(),
    val reviews: List<PullReview> = emptyList(),
    val reviewComments: List<ReviewComment> = emptyList(),
    val pendingComments: List<ReviewDraftComment> = emptyList(),
    val loading: Boolean = true,
    val busy: String? = null
)

data class ConflictFileState(
    val path: String,
    val binary: Boolean,
    val chunks: List<Merge3.Chunk> = emptyList(),
    val choices: Map<Int, Merge3.Choice> = emptyMap(),
    val whole: Merge3.Choice? = null,
    val headMissing: Boolean = false,
    val baseMissing: Boolean = false
) {
    val resolved: Boolean
        get() = if (binary) whole != null else chunks.indices.all { chunks[it] !is Merge3.Chunk.Conflict || it in choices }
}

data class ConflictState(
    val prNumber: Int,
    val baseBranch: String,
    val headBranch: String,
    val loading: Boolean = true,
    val progress: String? = null,
    val files: List<ConflictFileState> = emptyList(),
    val autoMerged: Int = 0,
    val finishing: Boolean = false
)

data class FileCompareState(val path: String, val ref: String, val loading: Boolean = true, val remote: String? = null)

data class BlameState(val path: String, val loading: Boolean = true, val ranges: List<BlameRange> = emptyList(), val lines: List<String> = emptyList())
data class IssueDetailState(
    val number: Int,
    val issue: IssueItem? = null,
    val comments: List<IssueComment> = emptyList(),
    val loading: Boolean = true,
    val busy: String? = null
)
data class CompareState(val base: String, val head: String, val result: CompareResult? = null, val loading: Boolean = true)

data class UpdateCandidate(val run: WorkflowRun, val artifact: WorkflowArtifact)

data class UpdateState(
    val repo: String = "",
    val loading: Boolean = false,
    val checked: Boolean = false,
    val candidates: List<UpdateCandidate> = emptyList(),
    val busyArtifactId: Long? = null,
    val progress: String? = null,
    val error: String? = null
)

data class InsightsState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val languages: Map<String, Long> = emptyMap(),
    val contributors: List<Pair<String, Int>> = emptyList(),
    val weekly: List<Int> = emptyList(),
    /** GitHub is still computing contributor / activity statistics. */
    val computing: Boolean = false
)

data class ManageState(
    val labels: List<LabelFull>? = null,
    val milestones: List<Milestone>? = null,
    val collaborators: List<Collaborator>? = null,
    val alerts: List<SecurityAlert>? = null,
    val alertsError: String? = null,
    val secrets: List<SecretName>? = null,
    val secretsError: String? = null,
    val protection: Map<String, ProtectionInfo?> = emptyMap(),
    val actionsEnabled: Boolean? = null,
    val busy: Boolean = false
)

data class NotificationsState(val show: Boolean = false, val items: List<NotificationItem> = emptyList(), val loading: Boolean = false, val showAll: Boolean = false, val unread: Int = 0)

data class GistsState(val show: Boolean = false, val items: List<GistItem> = emptyList(), val loading: Boolean = false, val open: GistItem? = null, val opening: Boolean = false)

data class AppUiState(
    val insights: InsightsState = InsightsState(),
    val stashCount: Int = 0,
    val historyScan: HistoryScanState? = null,
    val repoHealth: RepoHealthState? = null,
    val sizeTrend: SizeTrendState? = null,
    /** Candidate imports (fully qualified names) for the name under the caret, and the file they go into. */
    val importChoices: List<String>? = null,
    val importTarget: String? = null,
    /** Candidate declarations for "Go to definition" when there is more than one. */
    val definitionHits: List<com.gituploader.app.util.Definitions.Hit>? = null,
    val isCheckingAuth: Boolean = true,
    val user: GitHubUser? = null,
    val hasSavedSession: Boolean = false,
    val authError: String? = null,
    val savedClientId: String = "",
    val deviceCode: DeviceCodeResponse? = null,
    val isPollingOAuth: Boolean = false,
    val isLoading: Boolean = false,
    val repos: List<GitHubRepo> = emptyList(),
    val selectedRepo: GitHubRepo? = null,
    val repoTab: Int = 0,
    val branches: List<GitHubBranch> = emptyList(),
    val selectedBranch: String = "main",
    val currentPath: String = "",
    val contents: List<GitHubContentItem> = emptyList(),
    val allRepoFolders: List<String> = emptyList(),
    val stagedUploads: List<StagedUploadItem> = emptyList(),
    val showStagingDialog: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val moveTargets: List<GitHubContentItem>? = null,
    val uploadProgress: UploadProgress? = null,
    val download: DownloadState? = null,
    val explorer: ExplorerState = ExplorerState(),
    val changes: ChangesState = ChangesState(),
    val githubSub: Int = 0,
    val prDraft: PrDraft? = null,
    val appSettings: AppSettings = AppSettings(),
    val repoCommits: Map<String, CommitBrief> = emptyMap(),
    val pathCommits: Map<String, CommitBrief> = emptyMap(),
    val updates: UpdateState = UpdateState(),
    val showSettingsScreen: Boolean = false,
    val pulls: PullsState = PullsState(),
    val issues: IssuesState = IssuesState(),
    val releases: ReleasesState = ReleasesState(),
    val about: AboutState = AboutState(),
    val prDetail: PrDetailState? = null,
    val issueDetail: IssueDetailState? = null,
    val compare: CompareState? = null,
    val conflicts: ConflictState? = null,
    val blame: BlameState? = null,
    val fileCompare: FileCompareState? = null,
    val manage: ManageState = ManageState(),
    val notifications: NotificationsState = NotificationsState(),
    val gists: GistsState = GistsState(),
    val orgs: List<OrgItem> = emptyList(),
    val repoScope: String = "",
    val offlineList: List<OfflineMeta> = emptyList(),
    val offlineMode: Boolean = false,
    val offlineSession: Boolean = false,
    val locked: Boolean = false,
    val accounts: List<String> = emptyList(),
    val addingAccount: Boolean = false,
    val settings: EditorSettings = EditorSettings(),
    val commits: CommitsState = CommitsState(),
    val commitDetail: CommitDetailState? = null,
    val actions: ActionsState = ActionsState(),
    val search: SearchState = SearchState(),
    val activity: List<ActivityEntry> = emptyList(),
    val showActivityLog: Boolean = false,
    val unreadErrors: Int = 0,
    val errorDetail: AppError? = null,
    val rateLimit: RateLimitInfo? = null,
    val snack: SnackEvent? = null
)

data class RepoHealthState(
    val loading: Boolean = true,
    val largest: List<TreeFile> = emptyList(),
    val duplicates: List<List<TreeFile>> = emptyList(),
    val wasted: Long = 0,
    val error: String? = null
)

data class SizeTrendState(val loading: Boolean = true, val points: List<com.gituploader.app.util.RepoHealth.SizePoint> = emptyList(), val error: String? = null)
