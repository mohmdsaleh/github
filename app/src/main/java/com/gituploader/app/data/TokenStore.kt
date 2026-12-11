package com.gituploader.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the GitHub token encrypted with an AES-GCM key that lives in the Android Keystore,
 * so the secret is never written to disk in clear text. Tokens saved by older versions in
 * plain text are migrated transparently on first read.
 */
class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("git_uploader_prefs", Context.MODE_PRIVATE)

    // --- Accounts: several GitHub accounts, each with its own encrypted token ---

    fun accounts(): List<String> = (prefs.getStringSet(KEY_ACCOUNTS, emptySet()) ?: emptySet()).sorted()

    fun activeAccount(): String? = prefs.getString(KEY_ACTIVE, null)?.takeIf { it in accounts() }

    /** Stores [token] for [login] and makes it the active account. */
    fun saveAccount(login: String, token: String) {
        val clean = token.trim()
        val enc = runCatching { encrypt(clean) }.getOrNull()
        prefs.edit().apply {
            if (enc != null) putString("$KEY_TOKEN_ENC.$login", enc) else putString("$KEY_TOKEN_PLAIN.$login", clean)
            putStringSet(KEY_ACCOUNTS, (accounts() + login).toSet())
            putString(KEY_ACTIVE, login)
            remove(KEY_TOKEN_ENC); remove(KEY_TOKEN_PLAIN) // legacy single-token slots
        }.apply()
    }

    fun switchTo(login: String) {
        if (login in accounts()) prefs.edit().putString(KEY_ACTIVE, login).apply()
    }

    /** Removes one account; the next remaining account (if any) becomes active. */
    fun removeAccount(login: String) {
        val rest = accounts() - login
        prefs.edit()
            .remove("$KEY_TOKEN_ENC.$login").remove("$KEY_TOKEN_PLAIN.$login")
            .putStringSet(KEY_ACCOUNTS, rest.toSet())
            .putString(KEY_ACTIVE, rest.firstOrNull())
            .apply()
    }

    fun getToken(): String? {
        activeAccount()?.let { login ->
            prefs.getString("$KEY_TOKEN_ENC.$login", null)?.let { enc ->
                val plain = runCatching { decrypt(enc) }.getOrNull()
                if (plain.isNullOrBlank()) { removeAccount(login); return getToken() }
                return plain
            }
            prefs.getString("$KEY_TOKEN_PLAIN.$login", null)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        // Tokens saved by versions before multi-account support
        prefs.getString(KEY_TOKEN_ENC, null)?.let { enc ->
            val plain = runCatching { decrypt(enc) }.getOrNull()
            if (plain.isNullOrBlank()) { prefs.edit().remove(KEY_TOKEN_ENC).apply(); return null }
            return plain
        }
        return prefs.getString(KEY_TOKEN_PLAIN, null)?.takeIf { it.isNotBlank() }
    }

    /** Signs out the active account only. */
    fun clearToken() {
        val active = activeAccount()
        if (active != null) removeAccount(active)
        prefs.edit().remove(KEY_TOKEN_ENC).remove(KEY_TOKEN_PLAIN).apply()
    }

    fun saveClientId(clientId: String) {
        prefs.edit().putString(KEY_CLIENT_ID, clientId.trim()).apply()
    }

    fun getClientId(): String = prefs.getString(KEY_CLIENT_ID, "") ?: ""

    // --- Keystore helpers ---

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val (ivB64, dataB64) = stored.split(":", limit = 2)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
        )
        return String(cipher.doFinal(Base64.decode(dataB64, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    companion object {
        private const val KEY_TOKEN_PLAIN = "github_access_token"
        private const val KEY_TOKEN_ENC = "github_access_token_enc"
        private const val KEY_CLIENT_ID = "github_oauth_client_id"
        private const val KEY_ACCOUNTS = "accounts"
        private const val KEY_ACTIVE = "active_account"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "git_uploader_token_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
