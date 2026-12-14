package com.gituploader.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class DeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String,
    @SerialName("expires_in") val expiresIn: Int = 900,
    val interval: Int = 5
)

@Serializable
data class OAuthTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val scope: String? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null
)

@Serializable
data class GitHubUser(
    val login: String,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null
)

@Serializable
data class RepoOwner(
    val login: String
)

@Serializable
data class GitHubRepo(
    val id: Long,
    val name: String,
    @SerialName("full_name") val fullName: String,
    val private: Boolean = false,
    val description: String? = null,
    @SerialName("default_branch") val defaultBranch: String = "main",
    val language: String? = null,
    @SerialName("stargazers_count") val stargazersCount: Int = 0,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("pushed_at") val pushedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("forks_count") val forksCount: Int = 0,
    @SerialName("open_issues_count") val openIssuesCount: Int = 0,
    val fork: Boolean = false,
    val archived: Boolean = false,
    val size: Long = 0,
    val owner: RepoOwner
)

@Serializable
data class CreateRepoRequest(
    val name: String,
    val description: String? = null,
    val private: Boolean = false,
    @SerialName("auto_init") val autoInit: Boolean = true
)

@Serializable
data class GitHubBranch(
    val name: String,
    val commit: BranchCommitRef,
    val protected: Boolean = false
)

@Serializable
data class BranchCommitRef(
    val sha: String
)

@Serializable
data class CreateRefRequest(
    val ref: String,
    val sha: String
)

@Serializable
data class GitHubUserRef(
    val login: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null
)

@Serializable
data class CommitParent(val sha: String)

@Serializable
data class GitHubCommitSummary(
    val sha: String,
    val commit: CommitDetail,
    @SerialName("html_url") val htmlUrl: String? = null,
    val author: GitHubUserRef? = null,
    val parents: List<CommitParent> = emptyList()
)

@Serializable
data class CommitDetail(
    val message: String = "",
    val author: CommitAuthor? = null,
    val committer: CommitAuthor? = null
)

@Serializable
data class CommitAuthor(
    val name: String? = null,
    val email: String? = null,
    val date: String? = null
)

@Serializable
data class CommitStats(
    val total: Int = 0,
    val additions: Int = 0,
    val deletions: Int = 0
)

@Serializable
data class CommitFile(
    val sha: String? = null,
    val filename: String,
    val status: String = "modified",
    val additions: Int = 0,
    val deletions: Int = 0,
    val changes: Int = 0,
    val patch: String? = null,
    @SerialName("previous_filename") val previousFilename: String? = null,
    @SerialName("blob_url") val blobUrl: String? = null
)

@Serializable
data class FullCommit(
    val sha: String,
    val commit: CommitDetail,
    @SerialName("html_url") val htmlUrl: String? = null,
    val author: GitHubUserRef? = null,
    val parents: List<CommitParent> = emptyList(),
    val stats: CommitStats? = null,
    val files: List<CommitFile> = emptyList()
)

@Serializable
data class GitHubContentItem(
    val name: String,
    val path: String,
    val sha: String,
    val size: Long = 0,
    val type: String,
    val content: String? = null,
    val encoding: String? = null,
    @SerialName("download_url") val downloadUrl: String? = null
)

@Serializable
data class PutContentRequest(
    val message: String,
    val content: String,
    val branch: String? = null,
    val sha: String? = null
)

@Serializable
data class DeleteContentRequest(
    val message: String,
    val sha: String,
    val branch: String
)

@Serializable
data class GitRefResponse(
    val ref: String,
    @SerialName("object") val objectRef: GitRefObject
)

@Serializable
data class GitRefObject(
    val sha: String,
    val type: String
)

@Serializable
data class GitCommitResponse(
    val sha: String,
    val tree: GitTreeRef
)

@Serializable
data class GitTreeRef(
    val sha: String
)

@Serializable
data class GitTreeEntry(
    val path: String,
    val mode: String,
    val type: String,
    val sha: String? = null,
    val size: Long = 0
)

@Serializable
data class GitTreeResponse(
    val sha: String,
    val tree: List<GitTreeEntry> = emptyList(),
    val truncated: Boolean = false
)

@Serializable
data class CreateBlobRequest(
    val content: String,
    val encoding: String = "base64"
)

@Serializable
data class CreateBlobResponse(
    val sha: String
)

@Serializable
data class CreateTreeRequest(
    @SerialName("base_tree") val baseTree: String? = null,
    val tree: List<CreateTreeEntry>
)

@Serializable
data class CreateTreeEntry(
    val path: String,
    val mode: String = "100644",
    val type: String = "blob",
    val sha: String?
)

@Serializable
data class CreateCommitRequest(
    val message: String,
    val tree: String,
    val parents: List<String>
)

@Serializable
data class UpdateRefRequest(
    val sha: String,
    val force: Boolean = false
)

data class LocalUploadFile(
    val relativePath: String,
    val bytes: ByteArray
)

sealed class StagedUploadItem(val id: String) {
    data class SingleFile(
        val uid: String,
        val file: LocalUploadFile
    ) : StagedUploadItem(uid)

    data class Folder(
        val uid: String,
        val folderName: String,
        val files: List<LocalUploadFile>
    ) : StagedUploadItem(uid)
}

@Serializable
data class WorkflowRunsResponse(
    @SerialName("total_count") val totalCount: Int = 0,
    @SerialName("workflow_runs") val workflowRuns: List<WorkflowRun> = emptyList()
)

@Serializable
data class HeadCommitInfo(val message: String = "")

@Serializable
data class WorkflowRun(
    val id: Long,
    val name: String? = null,
    @SerialName("display_title") val displayTitle: String? = null,
    @SerialName("run_number") val runNumber: Int = 0,
    @SerialName("run_attempt") val runAttempt: Int = 1,
    val status: String = "",
    val conclusion: String? = null,
    val event: String? = null,
    @SerialName("head_branch") val headBranch: String? = null,
    @SerialName("head_sha") val headSha: String? = null,
    @SerialName("workflow_id") val workflowId: Long = 0,
    val path: String? = null,
    val actor: GitHubUserRef? = null,
    @SerialName("head_commit") val headCommit: HeadCommitInfo? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("run_started_at") val runStartedAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null
)

@Serializable
data class JobsResponse(
    @SerialName("total_count") val totalCount: Int = 0,
    val jobs: List<WorkflowJob> = emptyList()
)

@Serializable
data class WorkflowJob(
    val id: Long,
    val name: String,
    val status: String = "",
    val conclusion: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("runner_name") val runnerName: String? = null,
    val steps: List<WorkflowStep> = emptyList()
)

@Serializable
data class WorkflowStep(
    val name: String,
    val status: String = "",
    val conclusion: String? = null,
    val number: Int = 0,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null
)

@Serializable
data class CheckAnnotation(
    val path: String? = null,
    @SerialName("start_line") val startLine: Int = 0,
    @SerialName("end_line") val endLine: Int = 0,
    @SerialName("annotation_level") val annotationLevel: String? = null,
    val title: String? = null,
    val message: String? = null,
    @SerialName("raw_details") val rawDetails: String? = null
)

@Serializable
data class WorkflowsResponse(
    @SerialName("total_count") val totalCount: Int = 0,
    val workflows: List<WorkflowDef> = emptyList()
)

@Serializable
data class WorkflowDef(
    val id: Long,
    val name: String,
    val path: String = "",
    val state: String = "active"
)

@Serializable
data class DispatchRequest(val ref: String)

@Serializable
data class ArtifactsResponse(
    @SerialName("total_count") val totalCount: Int = 0,
    val artifacts: List<WorkflowArtifact> = emptyList()
)

@Serializable
data class WorkflowArtifact(
    val id: Long,
    val name: String,
    @SerialName("size_in_bytes") val sizeInBytes: Long = 0,
    val expired: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null
)

// ----- Local (non-network) models -----

/** A text file held in the in-memory repository snapshot used for search & replace. */
data class SnapshotFile(
    val path: String,
    val size: Long,
    val text: String?
)

data class RepoSnapshot(
    val repoFullName: String,
    val branch: String,
    val headSha: String,
    val files: List<SnapshotFile>,
    val skippedBinary: Int,
    val skippedLarge: Int
)

data class FileNameHit(val path: String, val size: Long)

data class LineMatch(
    val lineNumber: Int,
    val line: String,
    /** Start/end of the first highlight inside [line] (for rendering). */
    val start: Int,
    val end: Int,
    val matchCount: Int,
    /** The same line after applying the replacement (null while no replacement is typed). */
    val replaced: String? = null
)

data class FileMatches(
    val path: String,
    val totalMatches: Int,
    val lines: List<LineMatch>
)

data class SearchOptions(
    val query: String = "",
    val replacement: String = "",
    /** True while the "Replace" row is visible (an empty replacement then means "delete matches"). */
    val replaceMode: Boolean = false,
    val caseSensitive: Boolean = false,
    val wholeWord: Boolean = false,
    val useRegex: Boolean = false,
    /** Multi-line query/replacement fields (Enter inserts a newline). */
    val multiline: Boolean = false,
    /** Regex "." also matches line breaks. */
    val dotAll: Boolean = false,
    /** Comma separated globs, e.g. "*.kt, *.xml". Blank = all text files. */
    val include: String = "",
    val exclude: String = "",
    /** Restrict to this folder ("" = whole repository). */
    val scopePath: String = ""
)

data class ReplaceResult(
    val commitSha: String,
    val filesChanged: Int,
    val replacements: Int
)

data class SavedFile(
    val displayPath: String,
    val uriString: String?,
    val mime: String
)

data class RateLimitInfo(
    val limit: Int,
    val remaining: Int,
    val resetEpochSec: Long
)

/** Result of opening a file in the viewer / editor. */
class OpenedFile(
    val item: GitHubContentItem,
    val sha: String,
    val size: Long,
    /** Decoded text when the file is editable text, otherwise null. */
    val text: String?,
    /** Raw bytes when the file is an image we can preview. */
    val imageBytes: ByteArray?,
    val isBinary: Boolean,
    val tooLarge: Boolean
)

// ----- Pull requests, issues, releases, repository info -----

@Serializable data class LabelRef(val name: String, val color: String = "ededed")
@Serializable data class BranchRef(val ref: String = "", val label: String = "", val sha: String = "")

@Serializable
data class PullSummary(
    val number: Int,
    val title: String,
    val state: String = "open",
    val draft: Boolean = false,
    val user: GitHubUserRef? = null,
    val body: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("merged_at") val mergedAt: String? = null,
    val head: BranchRef = BranchRef(),
    val base: BranchRef = BranchRef(),
    @SerialName("html_url") val htmlUrl: String? = null,
    val labels: List<LabelRef> = emptyList(),
    val merged: Boolean = false,
    val mergeable: Boolean? = null,
    @SerialName("mergeable_state") val mergeableState: String? = null,
    val additions: Int = 0,
    val deletions: Int = 0,
    @SerialName("changed_files") val changedFiles: Int = 0,
    val commits: Int = 0,
    val comments: Int = 0,
    @SerialName("review_comments") val reviewComments: Int = 0
) {
    val isMerged: Boolean get() = merged || mergedAt != null
}

@Serializable
data class IssueItem(
    val number: Int,
    val title: String,
    val state: String = "open",
    val user: GitHubUserRef? = null,
    val body: String? = null,
    val labels: List<LabelRef> = emptyList(),
    val comments: Int = 0,
    val assignees: List<GitHubUserRef> = emptyList(),
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("closed_at") val closedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("pull_request") val pullRequest: JsonElement? = null
)

@Serializable
data class IssueComment(
    val id: Long,
    val user: GitHubUserRef? = null,
    val body: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("author_association") val authorAssociation: String? = null
)

@Serializable
data class PullReview(
    val id: Long,
    val user: GitHubUserRef? = null,
    val state: String = "",
    val body: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null
)

@Serializable
data class CompareResult(
    val status: String = "",
    @SerialName("ahead_by") val aheadBy: Int = 0,
    @SerialName("behind_by") val behindBy: Int = 0,
    @SerialName("total_commits") val totalCommits: Int = 0,
    @SerialName("merge_base_commit") val mergeBase: ShaRef? = null,
    val commits: List<GitHubCommitSummary> = emptyList(),
    val files: List<CommitFile> = emptyList(),
    @SerialName("html_url") val htmlUrl: String? = null
)

@Serializable
data class ReleaseAsset(
    val id: Long,
    val name: String,
    val size: Long = 0,
    @SerialName("download_count") val downloadCount: Int = 0,
    @SerialName("browser_download_url") val url: String? = null
)

@Serializable
data class ReleaseItem(
    val id: Long,
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("target_commitish") val target: String? = null,
    val assets: List<ReleaseAsset> = emptyList(),
    val author: GitHubUserRef? = null
)

@Serializable data class TagItem(val name: String, val commit: BranchCommitRef)
@Serializable data class LicenseInfo(val name: String? = null)
@Serializable data class RepoPermissions(val admin: Boolean = false, val push: Boolean = false, val pull: Boolean = true)
@Serializable data class ParentRepo(@SerialName("full_name") val fullName: String = "")

@Serializable
data class RepoDetail(
    val id: Long,
    val name: String,
    @SerialName("full_name") val fullName: String,
    val description: String? = null,
    val homepage: String? = null,
    val private: Boolean = false,
    val archived: Boolean = false,
    val fork: Boolean = false,
    @SerialName("default_branch") val defaultBranch: String = "main",
    @SerialName("stargazers_count") val stars: Int = 0,
    @SerialName("forks_count") val forks: Int = 0,
    @SerialName("subscribers_count") val watchers: Int = 0,
    @SerialName("open_issues_count") val openIssues: Int = 0,
    val language: String? = null,
    val license: LicenseInfo? = null,
    val topics: List<String> = emptyList(),
    val size: Long = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("pushed_at") val pushedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val permissions: RepoPermissions? = null,
    val parent: ParentRepo? = null,
    @SerialName("has_issues") val hasIssues: Boolean = true,
    @SerialName("has_wiki") val hasWiki: Boolean = true,
    @SerialName("has_projects") val hasProjects: Boolean = true,
    @SerialName("has_discussions") val hasDiscussions: Boolean = false,
    @SerialName("allow_squash_merge") val allowSquashMerge: Boolean = true,
    @SerialName("allow_merge_commit") val allowMergeCommit: Boolean = true,
    @SerialName("allow_rebase_merge") val allowRebaseMerge: Boolean = true,
    @SerialName("allow_auto_merge") val allowAutoMerge: Boolean = false,
    @SerialName("delete_branch_on_merge") val deleteBranchOnMerge: Boolean = false
)

@Serializable
data class Contributor(
    val login: String = "",
    val contributions: Int = 0
)

@Serializable data class CreatePullRequest(val title: String, val head: String, val base: String, val body: String? = null, val draft: Boolean = false)
@Serializable data class UpdateStateRequest(val state: String? = null, val title: String? = null, val body: String? = null)
@Serializable data class MergeRequest(@SerialName("merge_method") val mergeMethod: String, @SerialName("commit_title") val commitTitle: String? = null)
@Serializable data class CreateIssueRequest(val title: String, val body: String? = null, val labels: List<String>? = null)
@Serializable data class CommentRequest(val body: String)
@Serializable
data class CreateReleaseRequest(
    @SerialName("tag_name") val tagName: String,
    @SerialName("target_commitish") val target: String? = null,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false
)
@Serializable
data class UpdateRepoRequest(
    val name: String? = null,
    val description: String? = null,
    val homepage: String? = null,
    val private: Boolean? = null,
    val archived: Boolean? = null,
    @SerialName("default_branch") val defaultBranch: String? = null,
    @SerialName("has_issues") val hasIssues: Boolean? = null,
    @SerialName("has_wiki") val hasWiki: Boolean? = null,
    @SerialName("has_projects") val hasProjects: Boolean? = null,
    @SerialName("has_discussions") val hasDiscussions: Boolean? = null,
    @SerialName("allow_squash_merge") val allowSquashMerge: Boolean? = null,
    @SerialName("allow_merge_commit") val allowMergeCommit: Boolean? = null,
    @SerialName("allow_rebase_merge") val allowRebaseMerge: Boolean? = null,
    @SerialName("allow_auto_merge") val allowAutoMerge: Boolean? = null,
    @SerialName("delete_branch_on_merge") val deleteBranchOnMerge: Boolean? = null
)
@Serializable data class RenameBranchRequest(@SerialName("new_name") val newName: String)
@Serializable data class TransferRequest(@SerialName("new_owner") val newOwner: String)
@Serializable data class ActionsPermission(val enabled: Boolean = true)
@Serializable data class TopicsRequest(val names: List<String>)
@Serializable data class PagesSource(val branch: String, val path: String = "/")
@Serializable data class CreatePagesRequest(val source: PagesSource)
@Serializable data class PagesInfo(@SerialName("html_url") val htmlUrl: String? = null, val status: String? = null)

/** Latest commit on a branch / of a path, fetched in bulk through GraphQL. */
data class CommitBrief(
    val sha: String,
    val message: String,
    val date: String?,
    val author: String?
)

@Serializable data class ShaRef(val sha: String)

@Serializable
data class ReviewComment(
    val id: Long,
    val user: GitHubUserRef? = null,
    val body: String = "",
    val path: String = "",
    val line: Int? = null,
    @SerialName("original_line") val originalLine: Int? = null,
    val side: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("in_reply_to_id") val inReplyTo: Long? = null
)

@Serializable data class ReviewDraftComment(val path: String, val body: String, val line: Int, val side: String)

@Serializable
data class SubmitReviewRequest(
    @SerialName("commit_id") val commitId: String? = null,
    val body: String? = null,
    val event: String,
    val comments: List<ReviewDraftComment>? = null
)

@Serializable
data class ReviewCommentRequest(
    val body: String,
    @SerialName("commit_id") val commitId: String,
    val path: String,
    val line: Int,
    val side: String
)

data class BlameRange(val start: Int, val end: Int, val commit: CommitBrief)

// ----- Notifications, organisations, gists, repository management -----

@Serializable data class NotifSubject(val title: String = "", val type: String = "", val url: String? = null)
@Serializable data class NotifRepo(@SerialName("full_name") val fullName: String = "")

@Serializable
data class NotificationItem(
    val id: String,
    val unread: Boolean = true,
    val reason: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
    val subject: NotifSubject = NotifSubject(),
    val repository: NotifRepo = NotifRepo()
)

@Serializable data class OrgItem(val login: String, val description: String? = null)

@Serializable
data class GistFile(
    val filename: String? = null,
    val size: Long = 0,
    val language: String? = null,
    @SerialName("raw_url") val rawUrl: String? = null,
    val content: String? = null,
    val truncated: Boolean = false
)

@Serializable
data class GistItem(
    val id: String,
    val description: String? = null,
    val public: Boolean = true,
    val files: Map<String, GistFile> = emptyMap(),
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null
)

@Serializable data class GistFileContent(val content: String)
@Serializable data class CreateGistRequest(val description: String, val public: Boolean, val files: Map<String, GistFileContent>)

@Serializable data class LabelFull(val id: Long = 0, val name: String, val color: String = "ededed", val description: String? = null)
@Serializable data class CreateLabelRequest(val name: String, val color: String, val description: String? = null)

@Serializable
data class Milestone(
    val number: Int,
    val title: String,
    val state: String = "open",
    val description: String? = null,
    @SerialName("due_on") val dueOn: String? = null,
    @SerialName("open_issues") val openIssues: Int = 0,
    @SerialName("closed_issues") val closedIssues: Int = 0
)
@Serializable data class CreateMilestoneRequest(val title: String, val description: String? = null, @SerialName("due_on") val dueOn: String? = null)

@Serializable
data class Collaborator(
    val login: String,
    val permissions: RepoPermissions? = null,
    @SerialName("role_name") val roleName: String? = null
)
@Serializable data class CollaboratorRequest(val permission: String)

@Serializable data class AdvisoryInfo(val summary: String = "", val severity: String = "")
@Serializable data class DepPackage(val name: String = "", val ecosystem: String = "")
@Serializable data class DepInfo(@SerialName("package") val pkg: DepPackage = DepPackage())

@Serializable
data class SecurityAlert(
    val number: Int,
    val state: String = "open",
    @SerialName("security_advisory") val advisory: AdvisoryInfo = AdvisoryInfo(),
    val dependency: DepInfo = DepInfo(),
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable data class SecretsResponse(val secrets: List<SecretName> = emptyList())
@Serializable data class SecretName(val name: String, @SerialName("updated_at") val updatedAt: String? = null)

@Serializable
data class ProtectionInfo(
    @SerialName("required_pull_request_reviews") val reviews: kotlinx.serialization.json.JsonElement? = null,
    @SerialName("required_status_checks") val checks: kotlinx.serialization.json.JsonElement? = null,
    @SerialName("enforce_admins") val enforceAdmins: kotlinx.serialization.json.JsonElement? = null,
    @SerialName("allow_force_pushes") val forcePushes: kotlinx.serialization.json.JsonElement? = null
)

@Serializable
data class ContributorStat(val total: Int = 0, val author: ContributorAuthor? = null)

@Serializable
data class ContributorAuthor(val login: String = "")

@Serializable
data class WeekActivity(val total: Int = 0, val week: Long = 0)

@Serializable data class SecretPublicKey(@SerialName("key_id") val keyId: String, val key: String)
@Serializable data class PutSecretRequest(@SerialName("encrypted_value") val encryptedValue: String, @SerialName("key_id") val keyId: String)
