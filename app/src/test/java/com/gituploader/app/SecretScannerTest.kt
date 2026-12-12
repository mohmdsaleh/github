package com.gituploader.app

import com.gituploader.app.util.SecretScanner
import org.junit.Assert.*
import org.junit.Test

class SecretScannerTest {
    @Test fun findsGithubToken() {
        val f = SecretScanner.scan("a.txt", "x\ntoken=ghp_" + "a".repeat(36) + "\n")
        assertEquals(1, f.size); assertEquals(2, f[0].line); assertEquals("GitHub token", f[0].kind)
        assertFalse(f[0].preview.contains("a".repeat(20)))
    }
    @Test fun findsPrivateKeyAndAws() {
        assertEquals("Private key", SecretScanner.scan("k.pem", "-----" + "BEGIN RSA PRIVATE KEY" + "-----").first().kind)
        assertEquals("AWS access key", SecretScanner.scan("c", "id=AKIA" + "ABCDEFGHIJKLMNOP").first().kind)
    }
    @Test fun hardcodedPasswordButNotPlaceholder() {
        assertEquals(1, SecretScanner.scan("c.kt", "val password = \"hunter2hunter2\"").size)
        assertTrue(SecretScanner.scan("c.kt", "val password = \"your-password-here\"").isEmpty())
    }
    @Test fun ignoresBinariesAndPlainCode() {
        assertTrue(SecretScanner.scan("a.png", "ghp_" + "a".repeat(36)).isEmpty())
        assertTrue(SecretScanner.scan("a.kt", "fun main() { println(\"hi\") }").isEmpty())
    }
}
