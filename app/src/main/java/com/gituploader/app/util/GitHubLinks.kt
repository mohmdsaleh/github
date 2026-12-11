package com.gituploader.app.util

sealed interface GhLink {
    val owner: String
    val repo: String
    data class RepoLink(override val owner: String, override val repo: String) : GhLink
    /** [rest] is "<branch>/<path…>" – the branch may contain slashes, the app matches it with the real branch list. */
    data class FileLink(override val owner: String, override val repo: String, val rest: String, val isDir: Boolean, val line: Int?) : GhLink
    data class PullLink(override val owner: String, override val repo: String, val number: Int) : GhLink
    data class IssueLink(override val owner: String, override val repo: String, val number: Int) : GhLink
    data class CommitLink(override val owner: String, override val repo: String, val sha: String) : GhLink
    data class RunLink(override val owner: String, override val repo: String, val id: Long) : GhLink
}

object GitHubLinks {
    private val reserved = setOf("settings", "notifications", "login", "orgs", "marketplace", "explore", "topics", "sponsors", "new", "pulls", "issues", "search", "gist", "features", "about")

    fun parse(url: String): GhLink? {
        val m = Regex("^(?:https?://)?(?:www\\.)?github\\.com/([^?#]*)(?:\\?[^#]*)?(?:#(.*))?$", RegexOption.IGNORE_CASE).find(url.trim()) ?: return null
        val seg = m.groupValues[1].split('/').filter { it.isNotEmpty() }
        if (seg.size < 2 || seg[0].lowercase() in reserved) return null
        val owner = seg[0]
        val repo = seg[1].removeSuffix(".git")
        val frag = m.groupValues[2]
        if (seg.size == 2) return GhLink.RepoLink(owner, repo)
        return when (seg[2]) {
            "pull" -> seg.getOrNull(3)?.toIntOrNull()?.let { GhLink.PullLink(owner, repo, it) }
            "issues" -> seg.getOrNull(3)?.toIntOrNull()?.let { GhLink.IssueLink(owner, repo, it) }
            "commit" -> seg.getOrNull(3)?.takeIf { it.length >= 7 }?.let { GhLink.CommitLink(owner, repo, it) }
            "actions" -> if (seg.getOrNull(3) == "runs") seg.getOrNull(4)?.toLongOrNull()?.let { GhLink.RunLink(owner, repo, it) } else GhLink.RepoLink(owner, repo)
            "blob", "tree" -> {
                val rest = seg.drop(3).joinToString("/")
                if (rest.isEmpty()) GhLink.RepoLink(owner, repo)
                else GhLink.FileLink(owner, repo, rest, seg[2] == "tree", Regex("^L(\\d+)").find(frag)?.groupValues?.get(1)?.toIntOrNull())
            }
            else -> GhLink.RepoLink(owner, repo)
        }
    }

    /** Splits "feature/x/src/A.kt" into (branch, path) using the known [branches] (longest match wins). */
    fun splitRef(rest: String, branches: List<String>, fallbackBranch: String): Pair<String, String> {
        val hit = branches.filter { rest == it || rest.startsWith("$it/") }.maxByOrNull { it.length }
        if (hit != null) return hit to rest.removePrefix(hit).trimStart('/')
        val first = rest.substringBefore('/')
        return if (first.isNotEmpty() && branches.isEmpty()) first to rest.substringAfter('/', "") else fallbackBranch to rest
    }
}
