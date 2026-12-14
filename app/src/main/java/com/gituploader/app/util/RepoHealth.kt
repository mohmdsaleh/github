package com.gituploader.app.util

import com.gituploader.app.ui.TreeFile

/** Facts about a repository's files that explain slow uploads and wasted space. */
object RepoHealth {
    fun largest(tree: List<TreeFile>, n: Int = 15): List<TreeFile> =
        tree.filter { !it.isDir }.sortedByDescending { it.size }.take(n)

    /** Groups of files with identical content (same git blob id). Empty files are ignored. */
    fun duplicates(tree: List<TreeFile>): List<List<TreeFile>> =
        tree.filter { !it.isDir && it.sha.isNotEmpty() && it.size > 0 }
            .groupBy { it.sha }.values.filter { it.size > 1 }
            .sortedByDescending { it.sumOf { f -> f.size } * (it.size - 1) }

    /** Bytes that deleting every duplicate but one copy would free. */
    fun wastedBytes(groups: List<List<TreeFile>>): Long = groups.sumOf { g -> g.drop(1).sumOf { it.size } }

    /** Build sizes (oldest → newest) with the change from the previous build. */
    data class SizePoint(val label: String, val bytes: Long, val delta: Long?)
    fun sizeTrend(points: List<Pair<String, Long>>): List<SizePoint> =
        points.mapIndexed { i, (l, b) -> SizePoint(l, b, if (i == 0) null else b - points[i - 1].second) }
}

/** "Add import": finds where a Kotlin/Java name is declared and inserts the import line. */
object ImportFix {
    private fun packageOf(text: String) = Regex("(?m)^\\s*package\\s+([\\w.]+)").find(text)?.groupValues?.get(1)

    /** Fully qualified names for [name], from top-level declarations in [files]. */
    fun suggest(name: String, currentText: String, files: Sequence<Pair<String, String>>, limit: Int = 10): List<String> {
        if (!Definitions.isIdentifier(name)) return emptyList()
        val n = Regex.escape(name)
        val decl = Regex("(?m)^(?:(?:public|internal|open|abstract|final|sealed|data|enum|annotation|value|inline|private)\\s+)*(?:class|interface|object|typealias|fun|val|var)\\s+(?:<[^>]*>\\s*)?(?:[\\w.<>?]+\\.)?$n\\b")
        val here = packageOf(currentText)
        val out = LinkedHashSet<String>()
        for ((p, t) in files) {
            if (!(p.endsWith(".kt") || p.endsWith(".java"))) continue
            val pkg = packageOf(t) ?: continue
            if (pkg == here || !decl.containsMatchIn(t)) continue
            out += "$pkg.$name"
            if (out.size >= limit) break
        }
        return out.toList()
    }

    fun apply(text: String, fq: String, semicolon: Boolean = false): String {
        val line = "import $fq" + if (semicolon) ";" else ""
        val lines = text.split('\n').toMutableList()
        if (lines.any { it.trim().removeSuffix(";") == "import $fq" }) return text
        val importIdx = lines.indices.filter { lines[it].startsWith("import ") }
        when {
            importIdx.isNotEmpty() -> {
                val at = importIdx.firstOrNull { lines[it].removeSuffix(";") > line.removeSuffix(";") } ?: (importIdx.last() + 1)
                lines.add(at, line)
            }
            else -> {
                val pk = lines.indexOfFirst { it.trim().startsWith("package ") }
                if (pk >= 0) { lines.add(pk + 1, ""); lines.add(pk + 2, line) }
                else { lines.add(0, line); lines.add(1, "") }
            }
        }
        return lines.joinToString("\n")
    }
}
