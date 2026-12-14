package com.gituploader.app

import com.gituploader.app.util.*
import com.gituploader.app.util.AppUpdater
import org.junit.Assert.*
import org.junit.Test

class EditorToolsTest {
    @Test fun jsonValidAndInvalid() {
        assertTrue(SyntaxLint.json("""{"a":[1,2,{"b":null}],"c":"x\"y","d":-1.5e3}""").isEmpty())
        val e = SyntaxLint.json("{\n  \"a\": 1,\n  \"b\": ,\n}")
        assertEquals(1, e.size); assertEquals(3, e[0].line)
        assertEquals(1, SyntaxLint.json("{\"a\":1} x").size)
        assertEquals(1, SyntaxLint.json("[1,2").size)
        assertTrue(SyntaxLint.json("").isEmpty())
    }
    @Test fun bracketsIgnoreStringsAndComments() {
        assertTrue(SyntaxLint.brackets("fun a() { val s = \"}\" // )\n /* ( */ }", false).isEmpty())
        val p = SyntaxLint.brackets("fun a() {\n  if (x) {\n}\n", false)
        assertEquals(1, p.size); assertEquals(1, p[0].line)
        assertEquals(2, SyntaxLint.brackets("a\n)", false)[0].line)
        assertEquals(1, SyntaxLint.brackets("(]", false).size)
        assertTrue(SyntaxLint.brackets("x = [1] # )", true).isEmpty())
    }
    @Test fun yamlTabs() { assertEquals(2, SyntaxLint.yaml("a:\n\tb: 1")[0].line) }

    @Test fun lineChanges() {
        val r = LineChanges.compute("a\nb\nc\nd", "a\nB\nc\nx\nd")
        assertEquals(setOf(1), r.modified); assertEquals(setOf(3), r.added)
        val none = LineChanges.compute("a\nb", "a\nb")
        assertTrue(none.added.isEmpty() && none.modified.isEmpty())
        val del = LineChanges.compute("a\nb\nc", "a\nc")
        assertEquals(setOf(0), del.deletedAfter)
        assertEquals(setOf(0, 1), LineChanges.compute("", "x\ny").let { it.added + it.modified })
    }

    @Test fun definitions() {
        val kt = "package x\nclass Foo {\n    private suspend fun doThing(a: Int) {}\n    val bar = 1\n}\nfun main() { doThing(1) }"
        assertEquals(listOf(2), Definitions.inText("doThing", kt, "A.kt").map { it.line })
        assertEquals(listOf(1), Definitions.inText("Foo", kt, "A.kt").map { it.line })
        assertEquals(listOf(3), Definitions.inText("bar", kt, "A.kt").map { it.line })
        assertEquals(listOf(0), Definitions.inText("go", "def go(x):\n  pass", "a.py").map { it.line })
        assertEquals("doThing", Definitions.wordAt(kt, kt.indexOf("doThing(1)") + 3))
        val hits = Definitions.find("Foo", "B.kt", sequenceOf("A.kt" to kt, "B.kt" to "class Foo"))
        assertEquals("B.kt", hits.first().path)
    }

    @Test fun projectCheckFindsMissingModules() {
        val paths = setOf("settings.gradle.kts", "app/build.gradle.kts", "app/src/main/A.kt", "feature/x/build.gradle.kts")
        val files = mapOf(
            "settings.gradle.kts" to "include(\":app\")\ninclude(\":core\")\ninclude(\":feature:x\")",
            "app/build.gradle.kts" to "dependencies { implementation(project(\":core\")) }"
        )
        val w = ProjectCheck.gradle(paths) { files[it] }
        assertTrue(w.any { it.contains("':core'") && it.contains("core/build.gradle") })
        assertTrue(w.any { it.contains("project(':core')") })
        assertTrue(ProjectCheck.gradle(setOf("README.md")) { null }.isEmpty())
        assertTrue(ProjectCheck.gradle(setOf("app/build.gradle.kts")) { null }.any { it.contains("settings.gradle") })
    }

    @Test fun logSummaryExplainsUnresolvedReferences() {
        val raw = (1..6).joinToString("\n") { "e: file:///w/app/src/main/java/A.kt:$it:5 Unresolved reference 'core'." } +
            "\ne: file:///w/app/src/main/java/B.kt:1:5 Unresolved reference 'R'.\nProcess completed with exit code 1."
        val s = LogSummary.summarize(LogParser.parse(raw))!!
        assertTrue(s.details.first().contains("7 unresolved"))
        assertTrue(s.hints.any { it.contains("settings.gradle") })
        assertTrue(s.hints.any { it.contains("'R'") })
        assertNull(LogSummary.summarize(LogParser.parse("all good")))
    }

    @Test fun disableTriggers() {
        val y = "name: B\non:\n  push:\n    branches: [ main ]\n  pull_request:\n  workflow_dispatch:\njobs:\n  b:\n    runs-on: x\n"
        val r = SigningSetup.disableTriggers(y)!!
        assertFalse(r.contains("push:")); assertTrue(r.contains("workflow_dispatch:")); assertTrue(r.contains("jobs:\n  b:"))
        assertNull(SigningSetup.disableTriggers("name: B\non:\n  workflow_dispatch:\njobs:\n  b: {}\n"))
        assertNull(SigningSetup.disableTriggers("name: B\njobs: {}"))
        assertNotNull(SigningSetup.disableTriggers("on: [push, pull_request]\njobs:\n  b: {}"))
        assertTrue(WorkflowLint.check(r).none { it.contains("on:") })
    }
}

class AppUpdaterCacheTest {
    @Test fun validApkAndPrune() {
        val dir = java.nio.file.Files.createTempDirectory("upd").toFile()
        val good = java.io.File(dir, "a.apk")
        java.util.zip.ZipOutputStream(good.outputStream()).use { z -> z.putNextEntry(java.util.zip.ZipEntry("AndroidManifest.xml")); z.write(1); z.closeEntry() }
        val empty = java.io.File(dir, "b.apk").apply { writeBytes(ByteArray(0)) }
        val junk = java.io.File(dir, "c.apk").apply { writeText("not a zip") }
        val noManifest = java.io.File(dir, "d.apk")
        java.util.zip.ZipOutputStream(noManifest.outputStream()).use { z -> z.putNextEntry(java.util.zip.ZipEntry("x")); z.write(1); z.closeEntry() }
        assertTrue(AppUpdater.isValidApk(good))
        assertFalse(AppUpdater.isValidApk(empty)); assertFalse(AppUpdater.isValidApk(junk)); assertFalse(AppUpdater.isValidApk(noManifest))
        assertFalse(AppUpdater.isValidApk(java.io.File(dir, "missing.apk")))
        AppUpdater.pruneExcept(dir, "a.apk")
        assertEquals(listOf("a.apk"), dir.list()!!.toList())
        dir.deleteRecursively()
    }
}

class MoreToolsTest {
    @Test fun commitMessages() {
        assertEquals("Update A.kt", CommitMessage.suggest(listOf("x/A.kt"), emptyList(), emptyList()))
        assertEquals("Update A.kt and B.kt, Add c.png", CommitMessage.suggest(listOf("A.kt", "d/B.kt"), listOf("c.png"), emptyList()))
        assertEquals("Remove old.txt", CommitMessage.suggest(emptyList(), emptyList(), listOf("old.txt")))
        assertEquals("Update 12 files", CommitMessage.suggest((1..10).map { "file$it.kt" }, listOf("n1.kt", "n2.kt"), emptyList()))
        assertEquals("", CommitMessage.suggest(emptyList(), emptyList(), emptyList()))
        assertEquals("Move a.kt to src", CommitMessage.suggest(emptyList(), emptyList(), emptyList(), listOf("a.kt" to "src/a.kt")))
    }
    @Test fun jsonFormatting() {
        assertEquals("{\n  \"a\": [\n    1,\n    2\n  ],\n  \"b\": \"é\"\n}\n", Formatter.json("{\"a\":[1,2],\"b\":\"é\"}"))
        assertEquals("{\"a\":[1,2]}", Formatter.minifyJson("{ \"a\" : [ 1 , 2 ] }"))
        assertNull(Formatter.json("{oops")); assertNull(Formatter.minifyJson("[1,"))
        assertEquals("a\n    b\n", Formatter.tidy("a   \n\tb\t\n\n\n"))
    }
    @Test fun usagesAndRename() {
        val files = sequenceOf("A.kt" to "fun foo() {}\nval foobar = foo()\n// foo", "B.kt" to "x.foo\nprefoo")
        val u = Definitions.usages("foo", files)
        assertEquals(listOf("A.kt:0", "A.kt:1", "A.kt:2", "B.kt:0"), u.map { it.path + ":" + it.line })
        val (t, n) = Definitions.rename("foo(foobar) + foo", "foo", "baz")
        assertEquals("baz(foobar) + baz", t); assertEquals(2, n)
        assertTrue(Definitions.isIdentifier("a_1")); assertFalse(Definitions.isIdentifier("1a")); assertFalse(Definitions.isIdentifier("a b"))
        assertEquals("a\$b", Definitions.rename("a\$b", "a", "z").first)
    }
    @Test fun settingsFix() {
        val paths = setOf("settings.gradle.kts", "app/build.gradle.kts", "core/build.gradle.kts", "feature/x/build.gradle.kts", "buildSrc/build.gradle.kts")
        val missing = ProjectCheck.unlistedModules(paths, "include(\":app\")\n// include(\":core\")")
        assertEquals(listOf("core", "feature:x"), missing)
        val fixed = ProjectCheck.addIncludes("include(\":app\")\n", missing, true)
        assertEquals("include(\":app\")\ninclude(\":core\")\ninclude(\":feature:x\")\n", fixed)
        assertTrue(ProjectCheck.unlistedModules(paths, fixed).isEmpty())
        assertEquals("include ':a'\n", ProjectCheck.addIncludes("", listOf("a"), false).trimStart('\n'))
        assertTrue(WorkflowLint.check(ProjectCheck.androidWorkflowTemplate()).isEmpty())
    }
}

class CleanupTest {
    @Test fun removesOldFilesOnly() {
        val dir = java.nio.file.Files.createTempDirectory("clean").toFile()
        val old = java.io.File(dir, "old.apk").apply { writeBytes(ByteArray(100)); setLastModified(1_000) }
        val fresh = java.io.File(dir, "new.apk").apply { writeBytes(ByteArray(50)) }
        assertEquals(100L, AppUpdater.cleanOld(dir, 3600_000))
        assertFalse(old.exists()); assertTrue(fresh.exists())
        assertEquals(50L, AppUpdater.clearAll(dir)); assertTrue(dir.list()!!.isEmpty())
        dir.deleteRecursively()
    }
}

class BuildWatchTest {
    private fun run(id: Long, wf: Long = 1, ev: String = "workflow_dispatch", created: String = "2026-12-14T10:00:30Z", concl: String? = null, n: Int = id.toInt(), sha: String? = "s$id") =
        com.gituploader.app.data.WorkflowRun(id = id, workflowId = wf, event = ev, createdAt = created, conclusion = concl, runNumber = n, headSha = sha, status = if (concl == null) "in_progress" else "completed")
    private val t0 = TimeUtil.epochMillis("2026-12-14T10:00:00Z")!!
    @Test fun picksTheRunThatTheDispatchCreated() {
        val runs = listOf(run(5, created = "2026-12-14T09:00:00Z"), run(7, ev = "push"), run(8, wf = 2), run(9), run(6))
        assertEquals(9L, BuildWatch.pickRun(runs, 1, t0)!!.id)
        assertNull(BuildWatch.pickRun(listOf(run(5, created = "2026-12-14T08:00:00Z")), 1, t0))
    }
    @Test fun picksArtifacts() {
        fun a(n: String, exp: Boolean = false) = com.gituploader.app.data.WorkflowArtifact(1, n, 10, exp)
        assertEquals("app-debug-apk", BuildWatch.pickArtifact(listOf(a("logs"), a("app-debug-apk")))!!.name)
        assertEquals("logs", BuildWatch.pickArtifact(listOf(a("logs")))!!.name)
        assertNull(BuildWatch.pickArtifact(listOf(a("x-apk", true))))
    }
    @Test fun lastGoodBuild() {
        val runs = listOf(run(1, concl = "success"), run(2, concl = "failure"), run(3, concl = "success", wf = 2), run(4, concl = "success"), run(5, concl = "failure"))
        assertEquals(4L, BuildWatch.lastGoodBefore(runs, runs[4])!!.id)
        assertEquals(1L, BuildWatch.lastGoodBefore(runs, runs[1])!!.id)
        assertNull(BuildWatch.lastGoodBefore(runs, runs[0]))
    }
    @Test fun historyScanOnlyLooksAtAddedLines() {
        val key = "ghp_" + "a1B2".repeat(9)
        val patch = "@@ -1,2 +1,2 @@\n-token=$key\n+safe line\n context\n+++ header\n+token=$key"
        val f = HistoryScan.scanPatch("abc", "a.txt", patch)
        assertEquals(1, f.size); assertEquals("GitHub token", f[0].kind)
        assertTrue(HistoryScan.scanPatch("abc", "a.txt", "-token=$key\n+ok").isEmpty())
        assertTrue(HistoryScan.scanPatch("abc", "a.txt", null).isEmpty())
    }
}

class RepoHealthTest {
    private fun f(p: String, size: Long, sha: String = p) = com.gituploader.app.ui.TreeFile(p, false, size, sha)
    @Test fun largestAndDuplicates() {
        val tree = listOf(f("a.bin", 500), f("b.txt", 10, "same"), f("c/b.txt", 10, "same"), f("d/b.txt", 10, "same"), f("e", 0, "empty1"), f("g", 0, "empty1"),
            f("big1", 9000, "x"), f("big2", 9000, "x"), com.gituploader.app.ui.TreeFile("dir", true))
        assertEquals(listOf("big1", "big2", "a.bin"), RepoHealth.largest(tree, 3).map { it.path })
        val d = RepoHealth.duplicates(tree)
        assertEquals(2, d.size); assertEquals(setOf("big1", "big2"), d[0].map { it.path }.toSet())
        assertEquals(9000L + 20L, RepoHealth.wastedBytes(d))
    }
    @Test fun sizeTrend() {
        val t = RepoHealth.sizeTrend(listOf("#1" to 100L, "#2" to 130L, "#3" to 90L))
        assertEquals(listOf(null, 30L, -40L), t.map { it.delta })
    }
    @Test fun importSuggestAndApply() {
        val cur = "package app.ui\n\nimport a.b.C\nimport z.Z\n\nclass X { val u = User() }"
        val files = sequenceOf("m/User.kt" to "package app.model\n\ndata class User(val n: String)",
            "o/Other.kt" to "package other\nclass UserHelper", "p/U2.java" to "package lib.x;\npublic class User {}", "same/U.kt" to "package app.ui\nclass User")
        assertEquals(listOf("app.model.User", "lib.x.User"), ImportFix.suggest("User", cur, files))
        val out = ImportFix.apply(cur, "app.model.User")
        assertEquals("package app.ui\n\nimport a.b.C\nimport app.model.User\nimport z.Z\n\nclass X { val u = User() }", out)
        assertEquals(out, ImportFix.apply(out, "app.model.User"))
        assertEquals("package p\n\nimport q.R\n\nclass A", ImportFix.apply("package p\n\nclass A", "q.R"))
        assertEquals("import q.R\n\nclass A", ImportFix.apply("class A", "q.R"))
        assertEquals("import a.B;\nimport c.D;", ImportFix.apply("import a.B;", "c.D", true))
    }
}

class VsOpsTest {
    private fun v(t: String, s: Int, e: Int = s) = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(s, e))
    @Test fun occurrences() {
        val t = "foo = foobar + foo; x.foo\nfoo"
        assertEquals(listOf(0..2, 15..17, 22..24, 26..28), Occurrences.wholeWord(t, "foo"))
        assertTrue(Occurrences.wholeWord(t, "f").isEmpty())
        var s = Occurrences.selectNext(v(t, 1))
        assertEquals(0 to 3, s.selection.min to s.selection.max)
        s = Occurrences.selectNext(s); assertEquals(6 to 9, s.selection.min to s.selection.max)   // matches inside "foobar" too, like VS Code
        var w = v("ab ab ab", 0, 2)
        w = Occurrences.selectNext(w); assertEquals(3, w.selection.min)
        w = Occurrences.selectNext(Occurrences.selectNext(w)); assertEquals(0, w.selection.min)  // wraps
        val (r, n) = Occurrences.replaceAll(v(t, 1), "bar")
        assertEquals("bar = foobar + bar; x.bar\nbar", r); assertEquals(4, n)
        assertEquals("zz zz zz", Occurrences.replaceAll(v("ab ab ab", 0, 2), "zz").first)
    }
    @Test fun caseOps() {
        assertEquals("userNameId", CaseOps.camel("user_name-id")); assertEquals("UserNameId", CaseOps.pascal("userNameId"))
        assertEquals("user_name_id", CaseOps.snake("UserNameId")); assertEquals("user-name-id", CaseOps.kebab("userName id"))
        assertEquals("MAX_VALUE", CaseOps.constant("maxValue")); assertEquals("Hello World", CaseOps.title("hELLO wORLD"))
        val r = CaseOps.applyToSelection(v("val myValue = 1", 6), CaseOps::snake)
        assertEquals("val my_value = 1", r.text)
        assertEquals("a BC d", CaseOps.applyToSelection(v("a bc d", 2, 4), CaseOps::upper).text)
    }
    @Test fun surroundAndJoin() {
        val r = SurroundOps.surround(v("x foo y", 2, 5), '(')
        assertEquals("x (foo) y", r.text); assertEquals(3 to 6, r.selection.min to r.selection.max)
        assertEquals("x foo y", SurroundOps.unsurround(r).text)
        assertEquals("x foo y", SurroundOps.unsurround(v("x (foo) y", 3, 6)).text)
        assertEquals("a b\nc", SurroundOps.joinLines(v("a\n  b\nc", 0)).text)
        assertEquals("a b c", SurroundOps.joinLines(v("a\nb\nc", 0, 4)).text)
        assertEquals("a", SurroundOps.joinLines(v("a", 0)).text)
    }
    @Test fun breadcrumbsAndBrackets() {
        val src = "package x\nclass User {\n    fun greet() {\n        val a = 1\n    }\n    fun other() {}\n}\nfun top() {}"
        assertEquals(listOf("User", "greet"), Breadcrumbs.at(src, "kotlin", 3).map { it.name })
        assertEquals(listOf("User", "other"), Breadcrumbs.at(src, "kotlin", 5).map { it.name })
        assertEquals(listOf("top"), Breadcrumbs.at(src, "kotlin", 7).map { it.name })
        assertTrue(Breadcrumbs.at(src, "kotlin", 0).isEmpty())
        val b = BracketColors.compute("f(a[1]{x}) \")\" )", listOf(11..13))
        assertEquals(listOf(0, 1, 1, 1, 1, 0, -1), b.map { it.depth })
        assertEquals(listOf(1, 3, 5, 6, 8, 9, 15), b.map { it.index })
    }
}

class IndentGuessTest {
    @Test fun detects() {
        assertEquals(2, IndentGuess.detect("a:\n  b:\n    c: 1", 4))
        assertEquals(4, IndentGuess.detect("class A {\n    fun f() {\n        x\n    }\n}", 2))
        assertEquals(1, IndentGuess.detect("a\n\tb", 4))
        assertEquals(4, IndentGuess.detect("no indent", 4))
    }
}

class EditorExtrasTest {
    private fun v(t: String, c: Int) = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(c))
    @Test fun autoCloseTags() {
        val r = TagOps.autoClose(v("<div", 4), v("<div>", 5))!!
        assertEquals("<div></div>", r.text); assertEquals(5, r.selection.start)
        assertEquals("<a href=\"x\"></a>", TagOps.autoClose(v("<a href=\"x\"", 11), v("<a href=\"x\">", 12))!!.text)
        assertNull(TagOps.autoClose(v("<br", 3), v("<br>", 4)))
        assertNull(TagOps.autoClose(v("<img src=x /", 12), v("<img src=x />", 13)))
        assertNull(TagOps.autoClose(v("</div", 5), v("</div>", 6)))
        assertNull(TagOps.autoClose(v("a < b", 5), v("a < b>", 6)))
        assertNull(TagOps.autoClose(v("<div></div", 4), v("<div></div>", 5)))
    }
    @Test fun emmet() {
        assertEquals("<ul>\n  <li class=\"item\"></li>\n  <li class=\"item\"></li>\n</ul>", Emmet.expand("ul>li.item*2"))
        assertEquals("<div id=\"app\" class=\"box big\">\n  <h1></h1>\n  <p></p>\n</div>", Emmet.expand("div#app.box.big>h1+p"))
        assertEquals("<div class=\"x\"></div>", Emmet.expand(".x"))
        assertEquals("<input>", Emmet.expand("input"))
        assertNull(Emmet.expand("hello world")); assertNull(Emmet.expand(">>")); assertNull(Emmet.expand("ul>"))
        val r = Emmet.tryExpand(v("  <body>\n  ul>li*2", 18), "  ")!!
        assertTrue(r.text.endsWith("  <ul>\n    <li></li>\n    <li></li>\n  </ul>"))
        assertNull(Emmet.tryExpand(v("hello", 5), "  "))
    }
    @Test fun hunksAndRevert() {
        val old = "a\nb\nc\nd\ne\nf"
        val new = "a\nB\nc\nd\nX\nY\ne"
        val h = Hunks.compute(old, new)
        assertEquals(3, h.size)
        assertEquals(listOf("b") to listOf("B"), h[0].oldLines to h[0].newLines)
        assertEquals(emptyList<String>() to listOf("X", "Y"), h[1].oldLines to h[1].newLines)
        assertEquals(listOf("f") to emptyList<String>(), h[2].oldLines to h[2].newLines)
        assertEquals("a\nb\nc\nd\nX\nY\ne", Hunks.revert(new, h[0]))
        var cur = new
        for (x in Hunks.compute(old, cur).reversed()) cur = Hunks.revert(cur, x)
        assertEquals(old, cur)
        assertTrue(Hunks.compute("same", "same").isEmpty())
        val ins = Hunks.compute("a\nc", "a\nb\nc")
        assertEquals(1, ins.size); assertEquals("a\nc", Hunks.revert("a\nb\nc", ins[0]))
        val rows = Hunks.rows(Hunks.compute("x\ny", "x\ny\nz\nw")[0])
        assertEquals(listOf(null, null), rows.map { it.left }); assertEquals(listOf("z", "w"), rows.map { it.right })
    }
}
