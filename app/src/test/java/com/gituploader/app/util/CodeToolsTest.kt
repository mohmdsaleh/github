package com.gituploader.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeToolsTest {
    @Test fun outlineFindsDeclarations() {
        val kt = "package a\n\nclass Foo {\n    fun bar() {}\n    private suspend fun baz(x: Int) = 1\n}\nobject Util\n"
        val s = Outline.symbols(kt, "kotlin")
        assertEquals(listOf("Foo", "bar", "baz", "Util"), s.map { it.name })
        assertEquals(3, s[0].line)
        val py = Outline.symbols("class A:\n    def f(self):\n        pass\ndef g(): pass", "python")
        assertEquals(listOf("A", "f", "g"), py.map { it.name })
        val md = Outline.symbols("# T\ntext\n```\n# not heading\n```\n## Sub", "markdown")
        assertEquals(listOf("T", "Sub"), md.map { it.name })
    }

    @Test fun snippetExpandsAtTriggerWithIndentAndCaret() {
        val v = TextFieldValue("fun x() {\n    ifelse", TextRange(20))
        val r = Snippets.tryExpand(v, "kotlin", 4)!!
        assertTrue(r.text.contains("    if () {\n        \n    } else {"))
        assertEquals(r.text.indexOf("if (") + 4, r.selection.start)
        assertNull(Snippets.tryExpand(TextFieldValue("nothing", TextRange(7)), "kotlin", 4))
    }

    @Test fun wordCompletion() {
        val text = "val counter = 1\nval countdown = 2\ncou"
        val s = Completion.suggest(text, text.length, Syntax.languageFor("a.kt"))
        assertTrue(s.containsAll(listOf("counter", "countdown")))
        val applied = Completion.apply(TextFieldValue(text, TextRange(text.length)), "counter")
        assertTrue(applied.text.endsWith("\ncounter"))
    }

    @Test fun bracketMatching() {
        val t = "f(a[1], {b})"
        assertEquals(1 to 11, Brackets.match(t, 2))
        assertEquals(1 to 11, Brackets.match(t, 12))
        assertNull(Brackets.match("abc", 1))
    }

    @Test fun foldingRegionsAndMapping() {
        val text = "fun a() {\n  x\n  y\n}\nfun b() {\n  z\n}"
        val regions = Folding.regions(text, "kotlin")
        assertEquals(listOf(0, 4), regions.map { it.startLine }.let { l -> l.filter { it == 0 || it == 4 } })
        val hidden = Folding.hiddenRanges(text, regions, setOf(0))
        assertEquals(1, hidden.size)
        val shown = Folding.transformedText(text, hidden)
        assertEquals("fun a() { …\n}\nfun b() {\n  z\n}", shown)
        // offsets after the hidden block map consistently both ways
        val orig = text.indexOf("fun b")
        val t = Folding.toTransformed(orig, hidden)
        assertEquals(shown.indexOf("fun b"), t)
        assertEquals(orig, Folding.toOriginal(t, hidden))
        assertEquals(0, Folding.toOriginal(0, hidden))
        val py = Folding.regions("def f():\n    a\n    b\nx = 1", "python")
        assertEquals(0, py.first().startLine); assertEquals(2, py.first().lastHiddenLine)
    }

    @Test fun workflowLint() {
        val ok = "name: CI\non: push\njobs:\n  build:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v5\n"
        assertTrue(WorkflowLint.check(ok).isEmpty())
        val bad = "name: CI\njobs:\n  build:\n    steps:\n\t- uses: actions/checkout@v3\n"
        val w = WorkflowLint.check(bad)
        assertTrue(w.any { it.contains("tabs") }); assertTrue(w.any { it.contains("`on:`") })
        assertTrue(w.any { it.contains("runs-on") }); assertTrue(w.any { it.contains("outdated") })
        assertNotNull(w)
    }
}
