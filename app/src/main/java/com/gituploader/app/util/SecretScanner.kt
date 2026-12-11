package com.gituploader.app.util

/** A likely credential found in a file that is about to be committed. */
data class SecretFinding(val path: String, val line: Int, val kind: String, val preview: String)

/** Lightweight, offline pattern scan for credentials so they are not pushed by accident. */
object SecretScanner {
    private class Rule(val kind: String, val regex: Regex)

    private val rules = listOf(
        Rule("GitHub token", Regex("""\b(ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{30,}\b""")),
        Rule("GitHub fine-grained token", Regex("""\bgithub_pat_[A-Za-z0-9_]{40,}\b""")),
        Rule("AWS access key", Regex("""\b(AKIA|ASIA)[0-9A-Z]{16}\b""")),
        Rule("Google API key", Regex("""\bAIza[0-9A-Za-z_\-]{35}\b""")),
        Rule("Slack token", Regex("""\bxox[baprs]-[0-9A-Za-z\-]{10,}\b""")),
        Rule("Stripe secret key", Regex("""\b[sr]k_live_[0-9A-Za-z]{20,}\b""")),
        Rule("Anthropic/OpenAI-style key", Regex("""\bsk-(ant-)?[A-Za-z0-9_\-]{32,}\b""")),
        Rule("Private key", Regex("""-----BEGIN (RSA |EC |DSA |OPENSSH |PGP )?PRIVATE KEY( BLOCK)?-----""")),
        Rule("Hard-coded secret", Regex("""(?i)\b(password|passwd|secret|api[_-]?key|access[_-]?token|auth[_-]?token)\b\s*[:=]\s*["'][^"'\s]{8,}["']"""))
    )

    private val skipExt = setOf("png", "jpg", "jpeg", "gif", "webp", "ico", "pdf", "zip", "jar", "apk", "so", "ttf", "otf", "woff", "woff2", "mp3", "mp4", "lock")
    private val placeholder = Regex("""(?i)(example|your[_-]?|xxxx|changeme|<[^>]+>|\$\{|placeholder|dummy|sample)""")

    fun scan(path: String, text: String, maxFindings: Int = 20): List<SecretFinding> {
        if (path.substringAfterLast('.', "").lowercase() in skipExt) return emptyList()
        if (text.length > 2_000_000) return emptyList()
        val out = ArrayList<SecretFinding>()
        var lineNo = 0
        for (line in text.lineSequence()) {
            lineNo++
            if (line.length > 2000) continue
            for (r in rules) {
                val m = r.regex.find(line) ?: continue
                if (placeholder.containsMatchIn(m.value)) continue
                out += SecretFinding(path, lineNo, r.kind, mask(m.value))
                if (out.size >= maxFindings) return out
                break
            }
        }
        return out
    }

    fun scanAll(files: Map<String, String>, max: Int = 30): List<SecretFinding> {
        val out = ArrayList<SecretFinding>()
        for ((p, t) in files) {
            out += scan(p, t, max - out.size)
            if (out.size >= max) break
        }
        return out
    }

    private fun mask(v: String): String = if (v.length <= 10) "••••" else v.take(6) + "••••" + v.takeLast(2)
}
