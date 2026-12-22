package com.monkey453qw.duckmail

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
 * Stores the DuckDuckGo bearer token encrypted with an AES-256-GCM key held in the
 * Android Keystore. The key never leaves the keystore; only IV + ciphertext are persisted
 * in private SharedPreferences. Nothing here is ever logged.
 */
class TokenStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("duckmail_secure", Context.MODE_PRIVATE)
    private var cached: String? = null
    private var loaded = false

    @Synchronized
    fun load(): String? {
        if (loaded) return cached
        loaded = true
        val stored = sp.getString(KEY_CIPHERTEXT, null)
        cached = if (stored == null) {
            null
        } else {
            runCatching { decrypt(stored) }.getOrNull()
        }
        if (stored != null && cached == null) {
            sp.edit().clear().apply()
        }
        return cached
    }

    /** Encrypts and commits the token. Returns false (keeping any previous token) on failure. */
    @Synchronized
    fun save(token: String): Boolean {
        return try {
            val encrypted = encrypt(token)
            val ok = sp.edit().putString(KEY_CIPHERTEXT, encrypted).commit()
            if (ok) {
                cached = token
                loaded = true
            }
            ok
        } catch (e: Exception) {
            false
        }
    }

    /** Removes the stored token. Returns false if the change could not be committed. */
    @Synchronized
    fun clear(): Boolean {
        val ok = runCatching { sp.edit().clear().commit() }.getOrDefault(false)
        if (ok) {
            cached = null
            loaded = true
        }
        return ok
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val parts = stored.split(":")
        require(parts.size == 2) { "malformed ciphertext" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ct = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "duckmail_token_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_CIPHERTEXT = "token_ciphertext"
    }
}
