package com.izzy.kart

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
 * The tester's own GitHub token for the private tester feed (GitHubAccess):
 * a fine-grained token with Contents: read on that one repository, typed in
 * by the tester (Settings > Tester access). Never part of the APK, a URL,
 * the repository, CI or any log.
 *
 * Kept encrypted with an AES-256-GCM key that lives in the Android Keystore
 * and can't leave it; only the ciphertext is in this app's private
 * preferences, which are left out of backups and device transfers
 * (res/xml/data_extraction_rules.xml, allowBackup="false"). Remove deletes
 * both the ciphertext and the key. Revoking it on GitHub is the tester's
 * own step (TOKEN_SETTINGS_URL).
 */
internal object TesterToken {
    const val PREFS = "com.izzy.kart.tester"
    private const val CIPHERTEXT = "token"
    private const val KEY_ALIAS = "spaghettikarttour.tester-token"
    const val TOKEN_SETTINGS_URL = "https://github.com/settings/personal-access-tokens"
    private val FORMAT = Regex("^github_pat_[A-Za-z0-9_]{22,255}$")

    /** A fine-grained personal access token, by its shape (GitHub checks the rest). */
    fun looksValid(token: String) = FORMAT.matches(token)

    fun saved(context: Context) = prefs(context).contains(CIPHERTEXT)

    /** Stores [token] encrypted; false if it isn't a fine-grained token or the Keystore failed. */
    fun save(context: Context, token: String): Boolean {
        val clean = token.trim()
        if (!looksValid(clean)) return false
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
            val sealed = cipher.iv + cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            prefs(context).edit().putString(CIPHERTEXT, Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()
        }.getOrDefault(false)
    }

    /** The token, or null if none is saved or it can't be read (then it is removed). */
    fun read(context: Context): String? {
        val stored = prefs(context).getString(CIPHERTEXT, null) ?: return null
        return runCatching {
            val sealed = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(create = false) ?: error("no key"), GCMParameterSpec(128, sealed, 0, 12))
            String(cipher.doFinal(sealed, 12, sealed.size - 12), Charsets.UTF_8)
        }.getOrElse {
            clear(context)
            null
        }
    }

    /** Removes the token and its Keystore key from this phone. */
    fun clear(context: Context) {
        prefs(context).edit().remove(CIPHERTEXT).commit()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS) }
    }

    /** The stored ciphertext, for tests only (to show it isn't the token). */
    internal fun storedForTest(context: Context): String? = prefs(context).getString(CIPHERTEXT, null)

    internal fun keyExistsForTest(): Boolean =
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(KEY_ALIAS) }.getOrDefault(false)

    private fun key(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return generator.generateKey()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
