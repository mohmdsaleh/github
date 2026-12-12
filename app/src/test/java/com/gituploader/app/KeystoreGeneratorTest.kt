package com.gituploader.app

import com.gituploader.app.util.KeystoreGenerator
import com.gituploader.app.util.SigningSetup
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.X509Certificate

class KeystoreGeneratorTest {
    @Test fun generatesAKeystoreThatReopensWithItsPassword() {
        val r = KeystoreGenerator.generate("Test App", "mykey")
        assertEquals(20, r.password.length)
        val ks = KeyStore.getInstance("PKCS12").apply { load(ByteArrayInputStream(r.bytes), r.password.toCharArray()) }
        assertEquals(listOf("mykey"), ks.aliases().toList())
        assertNotNull(ks.getKey("mykey", r.password.toCharArray()))
        val cert = ks.getCertificate("mykey") as X509Certificate
        assertTrue(cert.subjectX500Principal.name.contains("Test App"))
        cert.verify(cert.publicKey)                       // self-signature is valid
        assertTrue(cert.notAfter.time - System.currentTimeMillis() > 29L * 365 * 24 * 3600 * 1000)
    }
    @Test fun inspectAcceptsItAndRejectsWrongPassword() {
        val r = KeystoreGenerator.generate()
        assertTrue(SigningSetup.inspect(r.bytes, r.password).verified)
        assertTrue(SigningSetup.inspect(r.bytes, "wrong").wrongPassword)
    }
    @Test fun passwordsDiffer() = assertNotEquals(KeystoreGenerator.generate().password, KeystoreGenerator.generate().password)
}
