package com.gituploader.app.util

import java.io.ByteArrayInputStream
import java.security.KeyStore

/** Builds the files that make every Actions build carry the SAME signature, so installs update in place. */
object SigningSetup {
    const val KEYSTORE_PATH = ".github/signing/app.jks"
    const val WORKFLOW_PATH = ".github/workflows/android-signed-build.yml"

    class KeyInfo(val verified: Boolean, val aliases: List<String>, val message: String, val wrongPassword: Boolean = false)

    /** YAML single-quoted scalar (the only escape inside is a doubled quote). */
    fun yamlQuote(s: String) = "'" + s.replace("'", "''") + "'"

    /**
     * Opens the keystore on the device when possible (PKCS12 or BKS). Android cannot open the old JKS format,
     * in which case the check is skipped and the real verification happens in the workflow.
     */
    fun inspect(bytes: ByteArray, storePassword: String): KeyInfo {
        var wrong = false
        for (type in listOf("PKCS12", "BKS")) {
            try {
                val ks = KeyStore.getInstance(type)
                ks.load(ByteArrayInputStream(bytes), storePassword.toCharArray())
                return KeyInfo(true, ks.aliases().toList(), "Keystore opened ($type).")
            } catch (e: java.io.IOException) {
                if (e.cause is java.security.UnrecoverableKeyException || e.message?.contains("password", true) == true) wrong = true
            } catch (_: Exception) {
            }
        }
        return if (wrong) KeyInfo(false, emptyList(), "The keystore password looks wrong.", wrongPassword = true)
        else KeyInfo(false, emptyList(), "Could not open the file on this device (old JKS format?). It will be verified by the build.")
    }

    fun workflow(alias: String, storePassword: String, keyPassword: String): String = """
name: Build signed APK

# Builds the debug APK, then re-signs it with the stable key in $KEYSTORE_PATH.
# Every build then has the same signature, so the APK installs as an UPDATE (no uninstall needed).
on:
  push:
    branches: [ main, master ]
    paths-ignore: [ '**.md' ]
  workflow_dispatch:

permissions:
  contents: read

concurrency:
  group: signed-build-${'$'}{{ github.ref }}
  cancel-in-progress: true

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 40
    env:
      KS_PASS: ${yamlQuote(storePassword)}
      KEY_ALIAS: ${yamlQuote(alias)}
      KEY_PASS: ${yamlQuote(keyPassword)}
    steps:
      - uses: actions/checkout@v5

      - uses: actions/setup-java@v5
        with:
          distribution: 'temurin'
          java-version: '17'

      - uses: gradle/actions/setup-gradle@v5

      - name: Build debug APK
        run: |
          if [ -f ./gradlew ]; then chmod +x ./gradlew; ./gradlew assembleDebug --stacktrace; else gradle assembleDebug --stacktrace; fi

      - name: Re-sign with the stable key
        run: |
          APKSIGNER=${'$'}(ls -d "${'$'}ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
          mkdir -p signed
          found=0
          for apk in ${'$'}(find . -path '*/build/outputs/apk/debug/*.apk' ! -name '*unsigned*'); do
            found=1
            "${'$'}APKSIGNER" sign --ks $KEYSTORE_PATH --ks-pass env:KS_PASS --ks-key-alias "${'$'}KEY_ALIAS" --key-pass env:KEY_PASS --out "signed/${'$'}(basename "${'$'}apk")" "${'$'}apk"
            "${'$'}APKSIGNER" verify --print-certs "signed/${'$'}(basename "${'$'}apk")" | grep -E "SHA-256" || true
          done
          if [ "${'$'}found" = 0 ]; then echo "No debug APK was produced"; exit 1; fi

      - uses: actions/upload-artifact@v4
        with:
          name: signed-apk
          path: signed/*.apk
          retention-days: 30
""".trimStart()

    /** Names of the four repository secrets the secrets-based workflow reads. */
    val SECRET_NAMES = listOf("KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")

    /** Same build, but the key and passwords come from GitHub Secrets — nothing sensitive is written to the repository. */
    fun workflowFromSecrets(): String = workflow("x", "x", "x")
        .replace("# Builds the debug APK, then re-signs it with the stable key in $KEYSTORE_PATH.", "# Builds the debug APK, then re-signs it with the stable key stored in GitHub Secrets.")
        .replace("      KS_PASS: 'x'\n      KEY_ALIAS: 'x'\n      KEY_PASS: 'x'\n",
            "      KEYSTORE_BASE64: ${'$'}{{ secrets.KEYSTORE_BASE64 }}\n      KS_PASS: ${'$'}{{ secrets.KEYSTORE_PASSWORD }}\n      KEY_ALIAS: ${'$'}{{ secrets.KEY_ALIAS }}\n      KEY_PASS: ${'$'}{{ secrets.KEY_PASSWORD }}\n")
        .replace("      - name: Re-sign with the stable key\n        run: |\n",
            "      - name: Re-sign with the stable key\n        run: |\n          if [ -z \"${'$'}KEYSTORE_BASE64\" ]; then echo \"Secret KEYSTORE_BASE64 is missing (Settings > Secrets and variables > Actions)\"; exit 1; fi\n          echo \"${'$'}KEYSTORE_BASE64\" | base64 -d > \"${'$'}RUNNER_TEMP/app.jks\"\n")
        .replace("--ks $KEYSTORE_PATH", "--ks \"${'$'}RUNNER_TEMP/app.jks\"")

    /**
     * Rewrites the top-level `on:` block of a workflow so it only runs when started by hand.
     * Returns null when the workflow is already manual-only or has no recognisable `on:` block.
     */
    fun disableTriggers(yaml: String): String? {
        val lines = yaml.split('\n')
        val start = lines.indexOfFirst { Regex("^(on|\"on\"|'on'|true):").containsMatchIn(it) }
        if (start < 0) return null
        var end = start + 1
        while (end < lines.size && (lines[end].isBlank() || lines[end].startsWith(" ") || lines[end].startsWith("\t") || lines[end].startsWith("#") || lines[end].startsWith("-"))) end++
        while (end > start + 1 && lines[end - 1].isBlank()) end--
        val block = lines.subList(start, end).joinToString("\n")
        val inline = lines[start].substringAfter(':').trim()
        val manualOnly = Regex("^\\s*workflow_dispatch\\s*:?\\s*$").let { re ->
            val keys = if (inline.isNotEmpty()) listOf(inline.trim('[', ']', ' ', '{', '}')) else lines.subList(start + 1, end).filter { it.isNotBlank() && !it.trim().startsWith("#") && (it.length - it.trimStart().length) <= 2 }.map { it.trim() }
            keys.isNotEmpty() && keys.all { re.matches(it) || it.startsWith("workflow_dispatch") }
        }
        if (manualOnly || !block.contains(Regex("push|pull_request|schedule|release|workflow_run|issues|create"))) return null
        val out = ArrayList<String>()
        out.addAll(lines.subList(0, start))
        out += "on:   # automatic triggers disabled by GitUploader; run it by hand from the Actions tab"
        out += "  workflow_dispatch:"
        out.addAll(lines.subList(end, lines.size))
        return out.joinToString("\n")
    }
}
