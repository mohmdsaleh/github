package com.gituploader.app.util

/** Pre-commit sanity checks for Gradle projects: catches "module not found" problems before CI does. */
object ProjectCheck {
    /** [paths] = every file path that will exist after the commit; [read] returns a file's text if known. */
    fun gradle(paths: Set<String>, read: (String) -> String?): List<String> {
        val out = ArrayList<String>()
        val settingsPath = listOf("settings.gradle.kts", "settings.gradle").firstOrNull { it in paths }
        val hasBuild = paths.any { it == "build.gradle.kts" || it == "build.gradle" || it.endsWith("/build.gradle.kts") || it.endsWith("/build.gradle") }
        if (!hasBuild && settingsPath == null) return out
        if (settingsPath == null) { out += "No settings.gradle(.kts) found: Gradle cannot build this project."; return out }
        val settings = read(settingsPath) ?: return out
        val noComments = settings.lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        val modules = Regex("include\\s*\\(?([^)\\n]*)\\)?").findAll(noComments).flatMap { m ->
            Regex("[\"']:?([\\w:.-]+)[\"']").findAll(m.groupValues[1]).map { it.groupValues[1] }
        }.toList().distinct()
        for (mod in modules) {
            val dir = mod.trim(':').replace(':', '/')
            val ok = paths.any { it == "$dir/build.gradle.kts" || it == "$dir/build.gradle" }
            if (!ok) out += "Module ':$mod' is included in $settingsPath but $dir/build.gradle(.kts) is missing."
        }
        for (p in paths.filter { it.endsWith("/build.gradle.kts") || it.endsWith("/build.gradle") }) {
            val dir = p.substringBeforeLast('/')
            if (dir.startsWith(".") || dir.contains("/build/")) continue
            val mod = dir.replace('/', ':')
            if (modules.isNotEmpty() && mod !in modules && "app" != dir) out += "$p is not listed in $settingsPath (add include(\":$mod\"))."
        }
        for (p in paths.filter { it.endsWith("/build.gradle.kts") || it.endsWith("/build.gradle") }) {
            val t = read(p) ?: continue
            Regex("project\\(\\s*[\"']:([\\w:.-]+)[\"']\\s*\\)").findAll(t).forEach { m ->
                val dir = m.groupValues[1].replace(':', '/')
                if (paths.none { it == "$dir/build.gradle.kts" || it == "$dir/build.gradle" })
                    out += "$p depends on project(':${m.groupValues[1]}') which has no build file."
            }
        }
        if ("gradle/wrapper/gradle-wrapper.properties" !in paths && "gradlew" !in paths) out += "gradlew / gradle-wrapper.properties not found (CI can still use setup-gradle)."
        for (p in paths.filter { it.endsWith(".kt") }) {
            if (p.contains("/src/") && !p.contains("/src/main/") && !p.contains("/src/test/") && !p.contains("/src/androidTest/") && !p.contains("/src/debug/") && !p.contains("/src/release/") && !p.contains("/src/commonMain/")) { out += "$p is outside src/main (it will not be compiled)."; break }
        }
        return out
    }

    /** Modules that have a build file but are not included in settings.gradle(.kts) (what "Fix" would add). */
    fun unlistedModules(paths: Set<String>, settingsText: String): List<String> {
        val noComments = settingsText.lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        val modules = Regex("include\\s*\\(?([^)\\n]*)\\)?").findAll(noComments).flatMap { m ->
            Regex("[\"']:?([\\w:.-]+)[\"']").findAll(m.groupValues[1]).map { it.groupValues[1] }
        }.toSet()
        return paths.filter { it.endsWith("/build.gradle.kts") || it.endsWith("/build.gradle") }
            .map { it.substringBeforeLast('/') }
            .filter { !it.startsWith(".") && !it.contains("/build/") && !it.contains("buildSrc") }
            .map { it.replace('/', ':') }.distinct().filter { it !in modules }.sorted()
    }

    /** Appends `include(":x")` lines (Kotlin DSL) or `include ':x'` (Groovy) for the given modules. */
    fun addIncludes(settingsText: String, modules: List<String>, kotlinDsl: Boolean): String {
        val lines = modules.joinToString("\n") { if (kotlinDsl) "include(\":$it\")" else "include ':$it'" }
        return settingsText.trimEnd('\n') + "\n" + lines + "\n"
    }

    /** Text for a missing-module build file that makes the module compile as a plain Android library. */
    val templateWorkflowPath = ".github/workflows/android-build.yml"
    fun androidWorkflowTemplate(): String = """
name: Android build
on:
  push:
    branches: [ main, master ]
  workflow_dispatch:
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v5
      - uses: actions/setup-java@v5
        with:
          distribution: temurin
          java-version: 17
      - uses: gradle/actions/setup-gradle@v4
      - run: ./gradlew assembleDebug --no-daemon
      - uses: actions/upload-artifact@v4
        with:
          name: app-debug
          path: '**/build/outputs/apk/debug/*.apk'
""".trimStart()
}
