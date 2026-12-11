package com.gituploader.app.util

import java.security.MessageDigest

object GitHash {
    /** The blob id Git assigns to [bytes] (sha1 of "blob <size>\0" + content). */
    fun blobSha(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${bytes.size}\u0000".toByteArray(Charsets.US_ASCII))
        md.update(bytes)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun blobSha(text: String): String = blobSha(text.toByteArray(Charsets.UTF_8))
}
