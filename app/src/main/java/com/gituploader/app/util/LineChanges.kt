package com.gituploader.app.util

/** Which lines of the current text differ from the original (for the gutter bars). */
object LineChanges {
    class Result(val added: Set<Int>, val modified: Set<Int>, val deletedAfter: Set<Int>)  // 0-based lines of the NEW text

    fun compute(original: String, current: String): Result {
        if (original == current) return Result(emptySet(), emptySet(), emptySet())
        val a = original.split('\n'); val b = current.split('\n')
        var p = 0
        while (p < a.size && p < b.size && a[p] == b[p]) p++
        var s = 0
        while (s < a.size - p && s < b.size - p && a[a.size - 1 - s] == b[b.size - 1 - s]) s++
        val aMid = a.subList(p, a.size - s); val bMid = b.subList(p, b.size - s)
        val added = HashSet<Int>(); val modified = HashSet<Int>(); val deleted = HashSet<Int>()
        if (aMid.size.toLong() * bMid.size.toLong() > 1_000_000L) {      // too big for LCS: treat the block as modified
            for (k in bMid.indices) modified += p + k
            return Result(added, modified, deleted)
        }
        // LCS to separate pure additions from edits
        val n = aMid.size; val m = bMid.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0)
            dp[i][j] = if (aMid[i] == bMid[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        var i = 0; var j = 0
        var pendingDel = 0
        val addRun = ArrayList<Int>()
        fun flush() {
            if (addRun.isEmpty()) { if (pendingDel > 0 && j + p > 0) deleted += (p + j - 1).coerceAtLeast(0); pendingDel = 0; return }
            if (pendingDel > 0) modified += addRun else added += addRun
            addRun.clear(); pendingDel = 0
        }
        while (i < n || j < m) {
            when {
                i < n && j < m && aMid[i] == bMid[j] -> { flush(); i++; j++ }
                j < m && (i >= n || dp[i][j + 1] >= dp[i + 1][j]) -> { addRun += p + j; j++ }
                else -> { pendingDel++; i++ }
            }
        }
        flush()
        return Result(added, modified, deleted)
    }
}
