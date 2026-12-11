package com.gituploader.app.util

/** Line based three-way merge (diff3). "ours" and "theirs" are both compared against the common ancestor. */
object Merge3 {

    sealed interface Chunk {
        data class Stable(val lines: List<String>) : Chunk
        data class Conflict(val ours: List<String>, val theirs: List<String>, val base: List<String>) : Chunk
    }

    private class Hunk(val bs: Int, val be: Int, val lines: List<String>)

    private const val MAX_CELLS = 6_000_000L

    private fun hunks(base: List<String>, other: List<String>): List<Hunk> {
        var pre = 0
        while (pre < base.size && pre < other.size && base[pre] == other[pre]) pre++
        var suf = 0
        while (suf < base.size - pre && suf < other.size - pre && base[base.size - 1 - suf] == other[other.size - 1 - suf]) suf++
        val a = base.subList(pre, base.size - suf)
        val b = other.subList(pre, other.size - suf)
        if (a.isEmpty() && b.isEmpty()) return emptyList()
        if (a.isEmpty() || b.isEmpty() || a.size.toLong() * b.size > MAX_CELLS) return listOf(Hunk(pre, pre + a.size, b))
        val n = a.size
        val m = b.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val out = ArrayList<Hunk>()
        var i = 0
        var j = 0
        var hs = -1
        var hb = 0
        val buf = ArrayList<String>()
        fun close(endBase: Int) {
            if (hs >= 0) { out += Hunk(pre + hs, pre + endBase, ArrayList(buf)); hs = -1; buf.clear() }
        }
        while (i < n || j < m) {
            if (i < n && j < m && a[i] == b[j]) { close(i); i++; j++ }
            else if (j < m && (i >= n || lcs[i][j + 1] >= lcs[i + 1][j])) {
                if (hs < 0) { hs = i; hb = i }
                buf += b[j]; j++
            } else {
                if (hs < 0) { hs = i; hb = i }
                i++
            }
        }
        close(i)
        return out
    }

    private fun apply(base: List<String>, start: Int, end: Int, hs: List<Hunk>): List<String> {
        val out = ArrayList<String>()
        var pos = start
        for (h in hs) {
            for (k in pos until h.bs) out += base[k]
            out += h.lines
            pos = h.be
        }
        for (k in pos until end) out += base[k]
        return out
    }

    fun merge(base: List<String>, ours: List<String>, theirs: List<String>): List<Chunk> {
        val a = hunks(base, ours)
        val b = hunks(base, theirs)
        val chunks = ArrayList<Chunk>()
        val stable = ArrayList<String>()
        fun flush() { if (stable.isNotEmpty()) { chunks += Chunk.Stable(ArrayList(stable)); stable.clear() } }
        var ia = 0
        var ib = 0
        var pos = 0
        while (ia < a.size || ib < b.size) {
            val nextStart = minOf(a.getOrNull(ia)?.bs ?: Int.MAX_VALUE, b.getOrNull(ib)?.bs ?: Int.MAX_VALUE)
            for (k in pos until nextStart) stable += base[k]
            var end = maxOf(nextStart, minOf(
                if (a.getOrNull(ia)?.bs == nextStart) a[ia].be else Int.MAX_VALUE,
                if (b.getOrNull(ib)?.bs == nextStart) b[ib].be else Int.MAX_VALUE
            ).let { if (it == Int.MAX_VALUE) nextStart else it })
            val ga = ArrayList<Hunk>()
            val gb = ArrayList<Hunk>()
            var grew = true
            while (grew) {
                grew = false
                while (ia < a.size && a[ia].bs <= end) { ga += a[ia]; end = maxOf(end, a[ia].be); ia++; grew = true }
                while (ib < b.size && b[ib].bs <= end) { gb += b[ib]; end = maxOf(end, b[ib].be); ib++; grew = true }
            }
            val o = apply(base, nextStart, end, ga)
            val t = apply(base, nextStart, end, gb)
            when {
                gb.isEmpty() -> stable += o
                ga.isEmpty() -> stable += t
                o == t -> stable += o
                else -> { flush(); chunks += Chunk.Conflict(o, t, base.subList(nextStart, end).toList()) }
            }
            pos = end
        }
        for (k in pos until base.size) stable += base[k]
        flush()
        return chunks
    }

    fun conflictCount(chunks: List<Chunk>) = chunks.count { it is Chunk.Conflict }

    enum class Choice { OURS, THEIRS, BOTH, BASE }

    /** Joins the chunks using [choices] (conflict chunk index -> choice). Unresolved conflicts keep git-style markers. */
    fun render(chunks: List<Chunk>, choices: Map<Int, Choice>, oursLabel: String, theirsLabel: String): List<String> {
        val out = ArrayList<String>()
        chunks.forEachIndexed { i, c ->
            when (c) {
                is Chunk.Stable -> out += c.lines
                is Chunk.Conflict -> when (choices[i]) {
                    Choice.OURS -> out += c.ours
                    Choice.THEIRS -> out += c.theirs
                    Choice.BOTH -> { out += c.ours; out += c.theirs }
                    Choice.BASE -> out += c.base
                    null -> { out += "<<<<<<< $oursLabel"; out += c.ours; out += "======="; out += c.theirs; out += ">>>>>>> $theirsLabel" }
                }
            }
        }
        return out
    }
}
