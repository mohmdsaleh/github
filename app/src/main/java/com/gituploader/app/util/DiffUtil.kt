package com.gituploader.app.util

enum class DiffType { ADD, DEL, CONTEXT, HUNK }

data class DiffLine(
    val type: DiffType,
    val text: String,
    val oldNo: Int? = null,
    val newNo: Int? = null
)

data class DiffResult(val lines: List<DiffLine>, val added: Int, val removed: Int)

/** Small line-based diff used to preview an edit before committing it. */
object DiffUtil {

    private const val CONTEXT = 3
    private const val MAX_CELLS = 4_000_000L

    fun diff(oldText: String, newText: String): DiffResult {
        val a = oldText.split('\n')
        val b = newText.split('\n')
        var prefix = 0
        while (prefix < a.size && prefix < b.size && a[prefix] == b[prefix]) prefix++
        var suffix = 0
        while (suffix < a.size - prefix && suffix < b.size - prefix &&
            a[a.size - 1 - suffix] == b[b.size - 1 - suffix]
        ) suffix++

        val aMid = a.subList(prefix, a.size - suffix)
        val bMid = b.subList(prefix, b.size - suffix)
        val ops = ArrayList<Pair<DiffType, String>>()
        for (i in 0 until prefix) ops += DiffType.CONTEXT to a[i]

        if (aMid.size.toLong() * bMid.size.toLong() > MAX_CELLS) {
            aMid.forEach { ops += DiffType.DEL to it }
            bMid.forEach { ops += DiffType.ADD to it }
        } else {
            val n = aMid.size
            val m = bMid.size
            val lcs = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
                lcs[i][j] = if (aMid[i] == bMid[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
            var i = 0
            var j = 0
            while (i < n && j < m) {
                when {
                    aMid[i] == bMid[j] -> { ops += DiffType.CONTEXT to aMid[i]; i++; j++ }
                    lcs[i + 1][j] >= lcs[i][j + 1] -> { ops += DiffType.DEL to aMid[i]; i++ }
                    else -> { ops += DiffType.ADD to bMid[j]; j++ }
                }
            }
            while (i < n) { ops += DiffType.DEL to aMid[i]; i++ }
            while (j < m) { ops += DiffType.ADD to bMid[j]; j++ }
        }
        for (k in a.size - suffix until a.size) ops += DiffType.CONTEXT to a[k]

        // Number the lines.
        val numbered = ArrayList<DiffLine>(ops.size)
        var oldNo = 1
        var newNo = 1
        var added = 0
        var removed = 0
        for ((type, text) in ops) {
            when (type) {
                DiffType.CONTEXT -> { numbered += DiffLine(type, text, oldNo++, newNo++) }
                DiffType.DEL -> { numbered += DiffLine(type, text, oldNo++, null); removed++ }
                DiffType.ADD -> { numbered += DiffLine(type, text, null, newNo++); added++ }
                DiffType.HUNK -> {}
            }
        }

        // Keep only changed lines plus context, with hunk separators.
        val keep = BooleanArray(numbered.size)
        numbered.forEachIndexed { idx, l ->
            if (l.type != DiffType.CONTEXT) {
                for (k in (idx - CONTEXT).coerceAtLeast(0)..(idx + CONTEXT).coerceAtMost(numbered.size - 1)) keep[k] = true
            }
        }
        val result = ArrayList<DiffLine>()
        var lastKept = -2
        numbered.forEachIndexed { idx, l ->
            if (keep[idx]) {
                if (idx != lastKept + 1 && result.isNotEmpty()) result += DiffLine(DiffType.HUNK, "…")
                result += l
                lastKept = idx
            }
        }
        return DiffResult(result, added, removed)
    }

    /** Parses a GitHub unified-diff "patch" into lines carrying old/new line numbers (for inline review comments). */
    fun parsePatch(patch: String): List<DiffLine> {
        val out = ArrayList<DiffLine>()
        var o = 0
        var n = 0
        val hunk = Regex("^@@ -(\\d+)(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@")
        for (raw in patch.split('\n')) {
            when {
                raw.startsWith("@@") -> {
                    hunk.find(raw)?.let { o = it.groupValues[1].toInt(); n = it.groupValues[2].toInt() }
                    out += DiffLine(DiffType.HUNK, raw)
                }
                raw.startsWith("+") -> out += DiffLine(DiffType.ADD, raw.substring(1), null, n++)
                raw.startsWith("-") -> out += DiffLine(DiffType.DEL, raw.substring(1), o++, null)
                raw.startsWith("\\") -> out += DiffLine(DiffType.CONTEXT, raw)
                else -> out += DiffLine(DiffType.CONTEXT, if (raw.startsWith(" ")) raw.substring(1) else raw, o++, n++)
            }
        }
        return out
    }
}
