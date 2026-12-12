package com.gituploader.app

import com.gituploader.app.util.SealedBox
import org.junit.Assert.*
import org.junit.Test

class SealedBoxTest {
    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test fun x25519MatchesRfc7748Vector() {
        val out = SealedBox.x25519(unhex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"), unhex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c"))
        assertEquals("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552", hex(out))
    }
    @Test fun blake2bMatchesReference() {
        assertEquals("56a17e38cc371a46b12c32f18e0c61de2a84e9c2555b114e", hex(SealedBox.blake2b("abc".toByteArray(), 24)))
    }
    @Test fun sealedBoxHasExpectedShape() {
        val pk = ByteArray(32) { 9 }
        val out = SealedBox.seal("secret".toByteArray(), pk)
        assertEquals(32 + 16 + 6, out.size)           // ephemeral key + tag + message
        assertNotEquals(hex(out), hex(SealedBox.seal("secret".toByteArray(), pk))) // fresh ephemeral key each time
    }
}
