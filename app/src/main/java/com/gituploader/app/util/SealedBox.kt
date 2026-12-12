package com.gituploader.app.util

import java.math.BigInteger
import java.security.SecureRandom

/**
 * libsodium-compatible `crypto_box_seal` (X25519 + XSalsa20-Poly1305, BLAKE2b nonce), written in plain Kotlin.
 * GitHub requires secrets to be encrypted this way before they are uploaded through the API.
 * Only the SENDER side is implemented, so nothing here handles long-term secret keys.
 */
object SealedBox {
    /** Returns ephemeralPublicKey(32) || tag(16) || ciphertext. */
    fun seal(message: ByteArray, recipientPublicKey: ByteArray, random: SecureRandom = SecureRandom(), ephemeralSecret: ByteArray? = null): ByteArray {
        require(recipientPublicKey.size == 32) { "public key must be 32 bytes" }
        val esk = ephemeralSecret ?: ByteArray(32).also { random.nextBytes(it) }
        val epk = x25519(esk, BASE_POINT)
        val nonce = blake2b(epk + recipientPublicKey, 24)
        val shared = x25519(esk, recipientPublicKey)
        val key = hsalsa20(shared, ByteArray(16))
        return epk + secretBox(message, nonce, key)
    }

    // ---------------------------------------------------------------- X25519 (RFC 7748)
    private val BASE_POINT = ByteArray(32).also { it[0] = 9 }
    private val P = BigInteger.ONE.shiftLeft(255) - BigInteger.valueOf(19)
    private val A24 = BigInteger.valueOf(121665)

    private fun decodeLE(b: ByteArray, maskTop: Boolean): BigInteger {
        val c = b.copyOf(32)
        if (maskTop) c[31] = (c[31].toInt() and 127).toByte()
        return BigInteger(1, c.reversedArray())
    }

    fun x25519(scalar: ByteArray, u: ByteArray): ByteArray {
        val k = scalar.copyOf(32)
        k[0] = (k[0].toInt() and 248).toByte()
        k[31] = ((k[31].toInt() and 127) or 64).toByte()
        val kn = BigInteger(1, k.reversedArray())
        val x1 = decodeLE(u, true).mod(P)
        var x2 = BigInteger.ONE; var z2 = BigInteger.ZERO
        var x3 = x1; var z3 = BigInteger.ONE
        var swap = false
        for (t in 254 downTo 0) {
            val bit = kn.testBit(t)
            if (swap != bit) { val tx = x2; x2 = x3; x3 = tx; val tz = z2; z2 = z3; z3 = tz }
            swap = bit
            val a = (x2 + z2).mod(P); val aa = (a * a).mod(P)
            val b = (x2 - z2).mod(P); val bb = (b * b).mod(P)
            val e = (aa - bb).mod(P)
            val c = (x3 + z3).mod(P); val d = (x3 - z3).mod(P)
            val da = (d * a).mod(P); val cb = (c * b).mod(P)
            x3 = (da + cb).mod(P).let { (it * it).mod(P) }
            z3 = (da - cb).mod(P).let { (it * it).mod(P) }.let { (x1 * it).mod(P) }
            x2 = (aa * bb).mod(P)
            z2 = (e * (aa + A24 * e).mod(P)).mod(P)
        }
        if (swap) { val tx = x2; x2 = x3; x3 = tx; val tz = z2; z2 = z3; z3 = tz }
        val out = (x2 * z2.modPow(P - BigInteger.TWO, P)).mod(P)
        val be = out.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        val le = ByteArray(32)
        for (i in be.indices) le[i] = be[be.size - 1 - i]
        return le
    }

    // ---------------------------------------------------------------- Salsa20 family
    private fun rotl(v: Int, n: Int) = (v shl n) or (v ushr (32 - n))
    private fun le32(b: ByteArray, o: Int) = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8) or ((b[o + 2].toInt() and 255) shl 16) or ((b[o + 3].toInt() and 255) shl 24)
    private fun putLe32(v: Int, out: ByteArray, o: Int) { out[o] = v.toByte(); out[o + 1] = (v ushr 8).toByte(); out[o + 2] = (v ushr 16).toByte(); out[o + 3] = (v ushr 24).toByte() }
    private val SIGMA = "expand 32-byte k".toByteArray(Charsets.US_ASCII)

    private fun rounds(x: IntArray) {
        fun qr(a: Int, b: Int, c: Int, d: Int) {
            x[b] = x[b] xor rotl(x[a] + x[d], 7)
            x[c] = x[c] xor rotl(x[b] + x[a], 9)
            x[d] = x[d] xor rotl(x[c] + x[b], 13)
            x[a] = x[a] xor rotl(x[d] + x[c], 18)
        }
        repeat(10) {
            qr(0, 4, 8, 12); qr(5, 9, 13, 1); qr(10, 14, 2, 6); qr(15, 3, 7, 11)
            qr(0, 1, 2, 3); qr(5, 6, 7, 4); qr(10, 11, 8, 9); qr(15, 12, 13, 14)
        }
    }

    private fun initState(key: ByteArray, n16: ByteArray): IntArray = intArrayOf(
        le32(SIGMA, 0), le32(key, 0), le32(key, 4), le32(key, 8), le32(key, 12),
        le32(SIGMA, 4), le32(n16, 0), le32(n16, 4), le32(n16, 8), le32(n16, 12),
        le32(SIGMA, 8), le32(key, 16), le32(key, 20), le32(key, 24), le32(key, 28), le32(SIGMA, 12)
    )

    fun hsalsa20(key: ByteArray, n16: ByteArray): ByteArray {
        val x = initState(key, n16)
        rounds(x)
        val out = ByteArray(32)
        intArrayOf(0, 5, 10, 15, 6, 7, 8, 9).forEachIndexed { i, idx -> putLe32(x[idx], out, i * 4) }
        return out
    }

    private fun salsaBlock(key: ByteArray, nonce8: ByteArray, counter: Long): ByteArray {
        val n16 = ByteArray(16)
        System.arraycopy(nonce8, 0, n16, 0, 8)
        for (i in 0 until 8) n16[8 + i] = (counter ushr (8 * i)).toByte()
        val init = initState(key, n16)
        val x = init.copyOf()
        rounds(x)
        val out = ByteArray(64)
        for (i in 0 until 16) putLe32(x[i] + init[i], out, i * 4)
        return out
    }

    /** XSalsa20 keystream: first 32 bytes are the Poly1305 key, the message is XORed from byte 32 on. */
    private fun secretBox(msg: ByteArray, nonce24: ByteArray, key: ByteArray): ByteArray {
        val sub = hsalsa20(key, nonce24.copyOfRange(0, 16))
        val n8 = nonce24.copyOfRange(16, 24)
        val stream = ByteArray(32 + msg.size)
        var off = 0; var ctr = 0L
        while (off < stream.size) {
            val blk = salsaBlock(sub, n8, ctr++)
            System.arraycopy(blk, 0, stream, off, minOf(64, stream.size - off))
            off += 64
        }
        val ct = ByteArray(msg.size) { (msg[it].toInt() xor stream[32 + it].toInt()).toByte() }
        return poly1305(ct, stream.copyOfRange(0, 32)) + ct
    }

    private fun poly1305(msg: ByteArray, key: ByteArray): ByteArray {
        val r = BigInteger(1, key.copyOfRange(0, 16).reversedArray()).and(BigInteger("0ffffffc0ffffffc0ffffffc0fffffff", 16))
        val s = BigInteger(1, key.copyOfRange(16, 32).reversedArray())
        val p = BigInteger.ONE.shiftLeft(130) - BigInteger.valueOf(5)
        var acc = BigInteger.ZERO
        var i = 0
        while (i < msg.size) {
            val n = minOf(16, msg.size - i)
            val chunk = ByteArray(n + 1)
            for (j in 0 until n) chunk[n - j] = msg[i + j]   // big-endian with a leading 0 sign byte
            val block = BigInteger(chunk).add(BigInteger.ONE.shiftLeft(8 * n))
            acc = (acc + block) * r % p
            i += 16
        }
        val tag = (acc + s).and(BigInteger.ONE.shiftLeft(128) - BigInteger.ONE)
        val be = tag.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
        val out = ByteArray(16)
        for (k in be.indices) if (k < 16) out[k] = be[be.size - 1 - k]
        return out
    }

    // ---------------------------------------------------------------- BLAKE2b (unkeyed)
    private val B2_IV = longArrayOf(
        0x6a09e667f3bcc908L, -0x4498517a7b3558c5L, 0x3c6ef372fe94f82bL, -0x5ab00ac5a0e2c90fL,
        0x510e527fade682d1L, -0x64fa9773d4c193e1L, 0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L
    )
    private val SIGMA_B2 = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15), intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
        intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4), intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
        intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13), intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
        intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11), intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
        intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5), intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0)
    )

    fun blake2b(data: ByteArray, outLen: Int): ByteArray {
        val h = B2_IV.copyOf()
        h[0] = h[0] xor (0x01010000L or outLen.toLong())
        var off = 0
        var t = 0L
        val blocks = if (data.isEmpty()) 1 else (data.size + 127) / 128
        for (bi in 0 until blocks) {
            val block = ByteArray(128)
            val n = minOf(128, data.size - off).coerceAtLeast(0)
            System.arraycopy(data, off, block, 0, n)
            off += n; t += n
            b2Compress(h, block, t, bi == blocks - 1)
        }
        val out = ByteArray(outLen)
        for (i in 0 until outLen) out[i] = (h[i / 8] ushr (8 * (i % 8))).toByte()
        return out
    }

    private fun b2Compress(h: LongArray, block: ByteArray, t: Long, last: Boolean) {
        val m = LongArray(16) { i -> var v = 0L; for (j in 7 downTo 0) v = (v shl 8) or (block[i * 8 + j].toLong() and 255); v }
        val v = LongArray(16)
        for (i in 0 until 8) { v[i] = h[i]; v[i + 8] = B2_IV[i] }
        v[12] = v[12] xor t
        if (last) v[14] = v[14].inv()
        fun g(a: Int, b: Int, c: Int, d: Int, x: Long, y: Long) {
            v[a] = v[a] + v[b] + x; v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 32)
            v[c] = v[c] + v[d]; v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 24)
            v[a] = v[a] + v[b] + y; v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 16)
            v[c] = v[c] + v[d]; v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 63)
        }
        for (r in 0 until 12) {
            val s = SIGMA_B2[r % 10]
            g(0, 4, 8, 12, m[s[0]], m[s[1]]); g(1, 5, 9, 13, m[s[2]], m[s[3]])
            g(2, 6, 10, 14, m[s[4]], m[s[5]]); g(3, 7, 11, 15, m[s[6]], m[s[7]])
            g(0, 5, 10, 15, m[s[8]], m[s[9]]); g(1, 6, 11, 12, m[s[10]], m[s[11]])
            g(2, 7, 8, 13, m[s[12]], m[s[13]]); g(3, 4, 9, 14, m[s[14]], m[s[15]])
        }
        for (i in 0 until 8) h[i] = h[i] xor v[i] xor v[i + 8]
    }
}
