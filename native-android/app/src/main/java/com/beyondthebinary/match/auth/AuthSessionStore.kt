package com.beyondthebinary.match.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores Supabase access and refresh tokens encrypted with an Android Keystore AES-GCM key.
 * No token is written to plaintext preferences, files, logs, or backups.
 */
class AuthSessionStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun save(session: AuthSession) {
        val payload = JSONObject()
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("token_type", session.tokenType)
            .put("expires_at", session.expiresAtMillis)
            .put("user_id", session.userId)
            .put("email", session.email)
            .put("registration_answers", JSONObject().apply {
                session.registrationAnswers.forEach { (key, value) -> put(key, value) }
            })
            .toString()
            .toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(payload)
        val saved = preferences.edit()
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_DATA, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .commit()
        check(saved) { "Could not securely save the sign-in session." }
    }

    @Synchronized
    fun load(): AuthSession? {
        val encodedIv = preferences.getString(KEY_IV, null) ?: return null
        val encodedData = preferences.getString(KEY_DATA, null) ?: return null
        return try {
            val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
            val encrypted = Base64.decode(encodedData, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val json = JSONObject(String(cipher.doFinal(encrypted), Charsets.UTF_8))
            val accessToken = json.getString("access_token")
            val refreshToken = json.getString("refresh_token")
            val userId = json.getString("user_id")
            if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank()) {
                clear()
                return null
            }
            AuthSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                tokenType = json.optString("token_type", "bearer"),
                expiresAtMillis = json.optLong("expires_at", 0L),
                userId = userId,
                email = json.optString("email").takeIf { it.isNotBlank() && it != "null" },
                registrationAnswers = json.optJSONObject("registration_answers")?.let { answers ->
                    buildMap {
                        val keys = answers.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            put(key, answers.optString(key))
                        }
                    }
                }.orEmpty()
            )
        } catch (_: Exception) {
            clear()
            null
        }
    }

    @Synchronized
    fun clear() {
        preferences.edit().clear().commit()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFERENCES_NAME = "the_match_secure_auth_session"
        const val KEY_ALIAS = "the_match_supabase_session_aes_gcm_v1"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val KEY_IV = "session_iv"
        const val KEY_DATA = "session_ciphertext"
    }
}
