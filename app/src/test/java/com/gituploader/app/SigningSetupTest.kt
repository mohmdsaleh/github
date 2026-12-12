package com.gituploader.app

import com.gituploader.app.util.SigningSetup
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.io.File

class SigningSetupTest {
    @Test fun quotesPasswordsSafely() {
        assertEquals("'it''s #1: x'", SigningSetup.yamlQuote("it's #1: x"))
    }
    @Test fun workflowContainsKeyPieces() {
        val y = SigningSetup.workflow("my key", "pa'ss", "pa'ss")
        assertTrue(y.contains("KS_PASS: 'pa''ss'"))
        assertTrue(y.contains("KEY_ALIAS: 'my key'"))
        assertTrue(y.contains("--ks .github/signing/app.jks"))
        assertTrue(y.contains("\${{ github.ref }}"))
        assertTrue(y.contains("apksigner"))
        assertFalse(y.contains("\${'$'}"))   // no unexpanded template escapes
    }
    @Test fun secretsWorkflowHasNoLiteralSecrets() {
        val y = SigningSetup.workflowFromSecrets()
        assertTrue(y.contains("secrets.KEYSTORE_BASE64")); assertTrue(y.contains("secrets.KEYSTORE_PASSWORD"))
        assertTrue(y.contains("secrets.KEY_ALIAS")); assertTrue(y.contains("secrets.KEY_PASSWORD"))
        assertTrue(y.contains("base64 -d")); assertFalse(y.contains("'x'")); assertFalse(y.contains(".github/signing"))
        assertTrue(y.contains("--ks \"\$RUNNER_TEMP/app.jks\""))
    }
    @Test fun inspectsRealKeystoreWhenKeytoolExists() {
        val dir = File(System.getProperty("java.io.tmpdir"), "ks-" + System.nanoTime()).apply { mkdirs() }
        val f = File(dir, "t.p12")
        val ok = try {
            ProcessBuilder("keytool", "-genkeypair", "-keystore", f.path, "-storetype", "PKCS12", "-storepass", "secret12", "-keypass", "secret12",
                "-alias", "k1", "-dname", "CN=t", "-keyalg", "RSA", "-keysize", "2048", "-validity", "100").redirectErrorStream(true).start().waitFor() == 0
        } catch (e: Exception) { false }
        Assume.assumeTrue(ok)
        val good = SigningSetup.inspect(f.readBytes(), "secret12")
        assertTrue(good.verified); assertEquals(listOf("k1"), good.aliases)
        val bad = SigningSetup.inspect(f.readBytes(), "nope")
        assertFalse(bad.verified); assertTrue(bad.wrongPassword)
    }
}
