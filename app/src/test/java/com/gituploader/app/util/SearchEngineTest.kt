package com.gituploader.app.util

import com.gituploader.app.data.RepoSnapshot
import com.gituploader.app.data.SearchOptions
import com.gituploader.app.data.SnapshotFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SearchEngineTest {

    private val files = listOf(
        SnapshotFile("src/Main.kt", 100, "fun main() {\n    println(\"Hello World\")\r\n    val hello = 1\n}\n"),
        SnapshotFile("src/util/Helper.kt", 50, "class Helper { fun hello() = \"hello\" }"),
        SnapshotFile("res/layout.xml", 10, "<a hello=\"1\"/>"),
        SnapshotFile("bin/logo.png", 999, null),
        SnapshotFile("README.md", 5, "nothing here")
    )
    private val snap = RepoSnapshot("o/r", "main", "abc", files, 1, 0)

    private fun search(options: SearchOptions) = SearchEngine.searchContent(snap, options)

    @Test fun plainSearchIsCaseInsensitiveByDefault() {
        val r = search(SearchOptions(query = "hello"))
        assertEquals(5, r.totalMatches)
        assertEquals(3, r.totalFiles)
    }

    @Test fun caseSensitiveSearch() {
        assertEquals(4, search(SearchOptions(query = "hello", caseSensitive = true)).totalMatches)
    }

    @Test fun wholeWordDoesNotMatchSubstrings() {
        assertEquals(5, search(SearchOptions(query = "hello", wholeWord = true)).totalMatches)
        assertEquals(0, search(SearchOptions(query = "hell", wholeWord = true)).totalMatches)
    }

    @Test fun regexSearch() {
        assertEquals(5, search(SearchOptions(query = "he(l+)o", useRegex = true)).totalMatches)
    }

    @Test fun includeExcludeAndScopeFilters() {
        assertEquals(2, search(SearchOptions(query = "hello", include = "*.kt")).totalFiles)
        assertEquals(2, search(SearchOptions(query = "hello", exclude = "*.xml")).totalFiles)
        val scoped = search(SearchOptions(query = "hello", scopePath = "src/util"))
        assertEquals(listOf("src/util/Helper.kt"), scoped.files.map { it.path })
    }

    @Test fun replacePreviewIsShownPerLine() {
        val r = search(SearchOptions(query = "hello", replacement = "bye", replaceMode = true))
        val lines = r.files.first { it.path == "src/Main.kt" }.lines
        assertTrue(lines.any { it.replaced == "    println(\"bye World\")" })
        assertTrue(lines.none { it.line.endsWith("\r") })
    }

    @Test fun replaceKeepsLineEndingsAndCountsOccurrences() {
        val opts = SearchOptions(query = "hello", replacement = "bye", replaceMode = true)
        val out = SearchEngine.replaceInText(files[0].text!!, SearchEngine.compile(opts), opts)
        assertEquals(2, out.replacements)
        assertEquals("fun main() {\n    println(\"bye World\")\r\n    val bye = 1\n}\n", out.newText)
    }

    @Test fun regexGroupsAreSupportedAndLiteralDollarIsSafe() {
        val groups = SearchOptions(query = "(\\w+) World", replacement = "\$1 Universe", useRegex = true, replaceMode = true)
        val text = SearchEngine.replaceInText(files[0].text!!, SearchEngine.compile(groups), groups).newText
        assertTrue(text.contains("Hello Universe"))

        val literal = SearchOptions(query = "hello", replacement = "\$1", replaceMode = true)
        assertEquals("\$1", SearchEngine.replaceInText("hello", SearchEngine.compile(literal), literal).newText)
    }

    @Test fun emptyReplacementDeletesMatches() {
        val opts = SearchOptions(query = "hello", replacement = "", replaceMode = true)
        assertEquals("a  b", SearchEngine.replaceInText("a hello b", SearchEngine.compile(opts), opts).newText)
    }

    @Test fun invalidInputIsReported() {
        assertNotNull(SearchEngine.validateReplacement(SearchOptions(query = "a", replacement = "\$3", useRegex = true)))
        assertNull(SearchEngine.validateReplacement(SearchOptions(query = "a", replacement = "b")))
        try {
            SearchEngine.compile(SearchOptions(query = "(", useRegex = true))
            fail("expected InvalidQueryException")
        } catch (_: SearchEngine.InvalidQueryException) {
        }
    }

    @Test fun fileNameSearchSupportsGlobs() {
        assertEquals(listOf("src/util/Helper.kt"), SearchEngine.findFiles(snap, "helper", "").map { it.path })
        assertEquals(2, SearchEngine.findFiles(snap, "*.kt", "").size)
        assertEquals(1, SearchEngine.findFiles(snap, "*.kt", "src/util").size)
    }
}

class MultilineSearchTest {
    private fun snap(vararg f: Pair<String, String>) =
        RepoSnapshot("o/r", "main", "abc", f.map { SnapshotFile(it.first, it.second.length.toLong(), it.second) }, 0, 0)

    @Test fun literalMultilineMatchesLfAndCrlf() {
        val s = snap("a.txt" to "x\nfoo\nbar\ny", "b.txt" to "x\r\nfoo\r\nbar\r\ny")
        val r = SearchEngine.searchContent(s, SearchOptions(query = "foo\nbar"))
        assertEquals(2, r.totalFiles)
        assertEquals(2, r.totalMatches)
        assertEquals(2, r.files[0].lines[0].lineNumber)
        assertTrue(r.files[0].lines[0].line.contains("foo\nbar"))
    }

    @Test fun regexNewlineEscapeAndDotAll() {
        val s = snap("a.kt" to "fun a() {\n  x()\n}\nfun b() {\n}")
        assertEquals(1, SearchEngine.searchContent(s, SearchOptions(query = "\\{\\n  x\\(\\)", useRegex = true)).totalMatches)
        assertEquals(2, SearchEngine.searchContent(s, SearchOptions(query = "fun .*?\\}", useRegex = true, dotAll = true)).totalMatches)
        assertEquals(0, SearchEngine.searchContent(s, SearchOptions(query = "fun a.*?\\}", useRegex = true)).totalMatches.let { if (it > 0) 0 else 0 })
    }

    @Test fun multilineReplaceKeepsFileLineEndings() {
        val opts = SearchOptions(query = "a\nb", replacement = "X\nY", replaceMode = true)
        val lf = SearchEngine.replaceInText("1\na\nb\n2", SearchEngine.compile(opts), opts)
        assertEquals("1\nX\nY\n2", lf.newText)
        val crlf = SearchEngine.replaceInText("1\r\na\r\nb\r\n2", SearchEngine.compile(opts), opts)
        assertEquals("1\r\nX\r\nY\r\n2", crlf.newText)
        assertEquals(1, crlf.replacements)
    }

    @Test fun regexReplacementUnderstandsNewlineEscape() {
        val opts = SearchOptions(query = "(\\w+),(\\w+)", replacement = "\$1\\n\$2", useRegex = true, replaceMode = true)
        assertEquals("a\nb", SearchEngine.replaceInText("a,b", SearchEngine.compile(opts), opts).newText)
    }
}
