package com.gituploader.app.util

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.TimeZone

/** Creates a brand-new signing keystore (PKCS12) on the device: no keytool, no computer needed. */
object KeystoreGenerator {
    class Result(val bytes: ByteArray, val alias: String, val password: String)

    fun generate(commonName: String = "Android App", alias: String = "appkey", random: SecureRandom = SecureRandom(), yearsValid: Int = 30): Result {
        val password = randomPassword(random)
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, random)
        val kp = kpg.generateKeyPair()
        val cert = selfSignedCertificate(commonName, kp.public.encoded, kp.private, random, yearsValid)
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry(alias, kp.private, password.toCharArray(), arrayOf(cert))
        val out = ByteArrayOutputStream()
        ks.store(out, password.toCharArray())
        return Result(out.toByteArray(), alias, password)
    }

    private fun randomPassword(r: SecureRandom): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        return (1..20).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    // ---- minimal DER encoding of an X.509 v3 self-signed certificate (RSA, SHA-256) ----
    private fun der(tag: Int, content: ByteArray): ByteArray {
        val len = content.size
        val lenBytes = when {
            len < 128 -> byteArrayOf(len.toByte())
            len < 256 -> byteArrayOf(0x81.toByte(), len.toByte())
            len < 65536 -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), len.toByte())
            else -> byteArrayOf(0x83.toByte(), (len shr 16).toByte(), (len shr 8).toByte(), len.toByte())
        }
        return byteArrayOf(tag.toByte()) + lenBytes + content
    }
    private fun seq(vararg parts: ByteArray) = der(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun set(vararg parts: ByteArray) = der(0x31, parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun oid(vararg arcs: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (a in arcs.drop(2)) {
            val tmp = ArrayList<Int>(); var v = a
            tmp += v and 0x7f; v = v shr 7
            while (v > 0) { tmp += (v and 0x7f) or 0x80; v = v shr 7 }
            tmp.reversed().forEach { out.write(it) }
        }
        return der(0x06, out.toByteArray())
    }
    private fun integer(v: BigInteger) = der(0x02, v.toByteArray())
    private fun time(cal: Calendar): ByteArray {
        val y = cal.get(Calendar.YEAR)
        val core = "%02d%02d%02d%02d%02dZ".format(cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), cal.get(Calendar.SECOND))
        return if (y in 1950..2049) der(0x17, ("%02d".format(y % 100) + core).toByteArray()) else der(0x18, ("%04d".format(y) + core).toByteArray())
    }

    private fun selfSignedCertificate(cn: String, spki: ByteArray, priv: java.security.PrivateKey, random: SecureRandom, years: Int): X509Certificate {
        val sigAlg = seq(oid(1, 2, 840, 113549, 1, 1, 11), der(0x05, ByteArray(0)))
        val name = seq(set(seq(oid(2, 5, 4, 3), der(0x0c, cn.toByteArray(Charsets.UTF_8)))))
        val notBefore = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val notAfter = (notBefore.clone() as Calendar).apply { add(Calendar.YEAR, years) }
        val serial = BigInteger(63, random).add(BigInteger.ONE)
        val tbs = seq(
            der(0xa0, integer(BigInteger.valueOf(2))), integer(serial), sigAlg, name,
            seq(time(notBefore), time(notAfter)), name, spki
        )
        val sig = Signature.getInstance("SHA256withRSA").run { initSign(priv); update(tbs); sign() }
        val certDer = seq(tbs, sigAlg, der(0x03, byteArrayOf(0) + sig))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }
}
