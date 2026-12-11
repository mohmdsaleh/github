package com.gituploader.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntaxTest {
    private fun toks(file: String, text: String): List<Pair<String, Tok>> =
        Syntax.tokenize(text, Syntax.languageFor(file)).map { text.substring(it.start, it.end) to it.tok }

    @Test fun languageDetection() {
        assertEquals("kotlin", Syntax.languageFor("A.kt").id)
        assertEquals("json", Syntax.languageFor("dir/x.json").id)
        assertEquals("shell", Syntax.languageFor("Dockerfile").id)
        assertEquals("plain", Syntax.languageFor("a.unknown").id)
        assertTrue(Syntax.isMarkdown("README.md"))
    }

    @Test fun kotlinTokens() {
        val t = toks("A.kt", "fun main() { val s = \"hi\" // c\n  println(42) }")
        assertTrue("fun" to Tok.KEYWORD in t)
        assertTrue("main" to Tok.FUNCTION in t)
        assertTrue("\"hi\"" to Tok.STRING in t)
        assertTrue("// c" to Tok.COMMENT in t)
        assertTrue("42" to Tok.NUMBER in t)
        assertTrue("println" to Tok.FUNCTION in t)
    }

    @Test fun jsonKeysAndValues() {
        val t = toks("a.json", "{\"k\": \"v\", \"n\": 1, \"b\": true}")
        assertTrue("\"k\"" to Tok.PROPERTY in t)
        assertTrue("\"v\"" to Tok.STRING in t)
        assertTrue("true" to Tok.LITERAL in t)
    }

    @Test fun xmlAndYamlAndMarkdown() {
        val x = toks("a.xml", "<a href=\"x\">t</a>")
        assertTrue("<a" to Tok.TAG in x); assertTrue("href" to Tok.ATTR in x); assertTrue("\"x\"" to Tok.STRING in x)
        val y = toks("a.yml", "name: build # c\non: push")
        assertTrue("name" to Tok.PROPERTY in y); assertTrue("# c" to Tok.COMMENT in y)
        val m = toks("a.md", "# Title\nsome `code` and **bold**")
        assertTrue("# Title" to Tok.HEADING in m); assertTrue("`code`" to Tok.STRING in m); assertTrue("**bold**" to Tok.EMPHASIS in m)
    }

    @Test fun commentsDoNotLeakKeywords() {
        val t = toks("a.kt", "/* fun val */ val x")
        assertEquals(1, t.count { it.second == Tok.KEYWORD })
    }

    @Test fun fuzzyMatching() {
        val files = listOf("app/src/main/MainActivity.kt", "README.md", "app/build.gradle.kts", "docs/main.md")
        assertEquals("app/src/main/MainActivity.kt", Fuzzy.filter("mainact", files).first())
        assertEquals("README.md", Fuzzy.filter("readme", files).first())
        assertTrue(Fuzzy.filter("zzz", files).isEmpty())
    }
}
