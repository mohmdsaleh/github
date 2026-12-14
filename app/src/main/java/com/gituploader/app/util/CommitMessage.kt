package com.gituploader.app.util

/** Suggests a commit message from the staged changes ("Update A.kt and B.kt", "Add icon.png", …). */
object CommitMessage {
    fun suggest(modified: List<String>, added: List<String>, deleted: List<String>, moved: List<Pair<String, String>> = emptyList()): String {
        fun name(p: String) = p.substringAfterLast('/')
        fun list(paths: List<String>): String {
            val n = paths.map(::name).distinct()
            return when {
                n.size == 1 -> n[0]
                n.size == 2 -> "${n[0]} and ${n[1]}"
                n.size == 3 -> "${n[0]}, ${n[1]} and ${n[2]}"
                else -> "${n[0]}, ${n[1]} and ${paths.size - 2} more files"
            }
        }
        val total = modified.size + added.size + deleted.size + moved.size
        if (total == 0) return ""
        val parts = ArrayList<String>()
        if (modified.isNotEmpty()) parts += "Update ${list(modified)}"
        if (added.isNotEmpty()) parts += "Add ${list(added)}"
        if (deleted.isNotEmpty()) parts += "Remove ${list(deleted)}"
        if (moved.isNotEmpty()) parts += if (moved.size == 1) "Move ${name(moved[0].first)} to ${moved[0].second.substringBeforeLast('/', "the root")}" else "Move ${moved.size} files"
        return if (parts.size > 1 && total > 5) "Update $total files" else parts.joinToString(", ")
    }
}
