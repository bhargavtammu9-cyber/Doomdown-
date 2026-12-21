package com.spacejump.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.spacejump.app.model.Models
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The OpenRouter key, encrypted with a key that never leaves the phone's Android Keystore. */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    var openRouterKey: String
        get() {
            val stored = prefs.getString(OPENROUTER, null) ?: return ""
            return try {
                val bytes = Base64.decode(stored, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
                String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
            } catch (e: Exception) {
                ""
            }
        }
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove(OPENROUTER).apply()
                return
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val sealed = cipher.iv + cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
            prefs.edit().putString(OPENROUTER, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
        }

    companion object {
        private const val ALIAS = "spacejump_secrets"
        private const val OPENROUTER = "openrouter"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var primaryModel: String
        get() = prefs.getString("model_main", Models.DEFAULT_MAIN) ?: Models.DEFAULT_MAIN
        set(value) = prefs.edit().putString("model_main", value.trim()).apply()

    var fallbackModel: String
        get() = prefs.getString("model_backup", Models.DEFAULT_BACKUP) ?: Models.DEFAULT_BACKUP
        set(value) = prefs.edit().putString("model_backup", value.trim()).apply()

    var language: String
        get() = prefs.getString("language", "") ?: ""
        set(value) = prefs.edit().putString("language", value.trim()).apply()

    /** Hands-free mode: keep listening in the background for the wake phrase. */
    var wakeMode: Boolean
        get() = prefs.getBoolean("wake_mode", false)
        set(value) = prefs.edit().putBoolean("wake_mode", value).apply()

    var wakePhrase: String
        get() = prefs.getString("wake_phrase", com.spacejump.app.agent.WakeWord.DEFAULT)?.takeIf { it.isNotBlank() }
            ?: com.spacejump.app.agent.WakeWord.DEFAULT
        set(value) = prefs.edit().putString("wake_phrase", value.trim()).apply()

    /**
     * The optional AI assistant (OpenRouter, paid per request). Off by default: built-in phone
     * commands never need it, and nothing is sent to the AI unless the user switches it on.
     */
    var aiEnabled: Boolean
        get() = prefs.getBoolean("ai_enabled", false)
        set(value) = prefs.edit().putBoolean("ai_enabled", value).apply()
}
