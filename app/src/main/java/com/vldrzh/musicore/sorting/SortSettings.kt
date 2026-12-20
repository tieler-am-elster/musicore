package com.vldrzh.musicore.sorting

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/** Model settings. The API key is stored encrypted, with a key that never leaves Android's Keystore. */
class SortSettings(context: Context, name: String = "sorting") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    var model: String
        get() = prefs.getString("model", null) ?: DEFAULT_MODEL
        set(value) = prefs.edit { putString("model", value) }

    /** The model the assistant will talk to. */
    var chatModel: String
        get() = prefs.getString("chat_model", null) ?: DEFAULT_CHAT_MODEL
        set(value) = prefs.edit { putString("chat_model", value) }

    /** The most one run may cost, in US dollars. */
    var cap: Double
        get() = prefs.getString("cap", null)?.toDoubleOrNull() ?: DEFAULT_CAP
        set(value) = prefs.edit { putString("cap", value.toString()) }

    /** Null when none is saved, or when it can't be decrypted, as after a restore to a new phone. */
    var apiKey: String?
        get() {
            val stored = prefs.getString("key", null) ?: return null
            return try {
                val bytes = Base64.decode(stored, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(CIPHER)
                cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
                cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
            } catch (e: GeneralSecurityException) {
                null
            }
        }
        set(value) {
            if (value == null) {
                prefs.edit { remove("key") }
                return
            }
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, secret())
            val stored = cipher.iv + cipher.doFinal(value.toByteArray())
            prefs.edit { putString("key", Base64.encodeToString(stored, Base64.NO_WRAP)) }
        }

    /** What a run has cost so far, kept so that a run Android paused still stops at the cap. */
    fun spent(runId: String): Double =
        if (prefs.getString("run", null) == runId) prefs.getString("spent", null)?.toDoubleOrNull() ?: 0.0 else 0.0

    fun setSpent(runId: String, spent: Double) {
        prefs.edit { putString("run", runId).putString("spent", spent.toString()) }
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        const val DEFAULT_MODEL = "anthropic/claude-haiku-5.5"
        const val DEFAULT_CHAT_MODEL = "deepseek/deepseek-chat"
        const val DEFAULT_CAP = 1.0
        private const val ALIAS = "openrouter-key"
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
    }
}
