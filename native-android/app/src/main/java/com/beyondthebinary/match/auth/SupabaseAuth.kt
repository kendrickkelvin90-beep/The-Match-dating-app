package com.beyondthebinary.match.auth

import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Native Supabase Auth transport. Only the public publishable key is shipped
 * in the APK. Never put the service-role key or Turnstile secret in this client.
 */
class SupabaseAuth {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun signIn(email: String, password: String, onComplete: (Result<AuthSession>) -> Unit) {
        val body = JSONObject().put("email", email.trim()).put("password", password)
        executeJson("/auth/v1/token?grant_type=password", body, null) { result ->
            onComplete(result.map(::parseSession))
        }
    }

    fun signUp(
        email: String,
        password: String,
        registrationMetadata: Map<String, String>,
        captchaToken: String,
        onComplete: (Result<SignUpResult>) -> Unit
    ) {
        val metadata = JSONObject()
        registrationMetadata.forEach { (key, value) -> metadata.put(key, value) }
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("data", JSONObject().put("registration_answers", metadata))
            .put("captcha_token", captchaToken)

        executeJson("/auth/v1/signup", body, null) { result ->
            onComplete(result.map { response ->
                val session = if (response.has("access_token") && response.has("refresh_token")) {
                    parseSession(response)
                } else {
                    null
                }
                SignUpResult(
                    session = session,
                    emailConfirmationRequired = session == null
                )
            })
        }
    }

    fun refreshSession(refreshToken: String, onComplete: (Result<AuthSession>) -> Unit) {
        val body = JSONObject().put("refresh_token", refreshToken)
        executeJson("/auth/v1/token?grant_type=refresh_token", body, null) { result ->
            onComplete(result.map(::parseSession))
        }
    }

    fun signOut(accessToken: String, onComplete: (Result<Unit>) -> Unit) {
        executeJson("/auth/v1/logout", JSONObject(), accessToken) { result ->
            onComplete(result.map { Unit })
        }
    }

    fun requestPasswordReset(
        email: String,
        captchaToken: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        executor.execute {
            val result = runCatching {
                val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/recover")
                val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }

                try {
                    val body = JSONObject()
                        .put("email", email.trim())
                        .put("captcha_token", captchaToken)
                        .toString()
                        .toByteArray(Charsets.UTF_8)

                    connection.outputStream.use { it.write(body) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                    if (status !in 200..299) {
                        throw IllegalStateException(friendlyAuthError(responseBody, status))
                    }
                } finally {
                    connection.disconnect()
                }
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun close() {
        executor.shutdown()
    }

    private fun executeJson(
        path: String,
        body: JSONObject,
        bearerToken: String?,
        onComplete: (Result<JSONObject>) -> Unit
    ) {
        executor.execute {
            val result = runCatching {
                val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
                val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    if (!bearerToken.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $bearerToken")
                    }
                }

                try {
                    connection.outputStream.use {
                        it.write(body.toString().toByteArray(Charsets.UTF_8))
                    }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) {
                        throw IllegalStateException(friendlyAuthError(responseBody, status))
                    }
                    if (responseBody.isBlank()) JSONObject() else JSONObject(responseBody)
                } finally {
                    connection.disconnect()
                }
            }
            mainHandler.post { onComplete(result) }
        }
    }

    private fun parseSession(response: JSONObject): AuthSession {
        val user = response.optJSONObject("user")
            ?: throw IllegalStateException("The authentication service returned an incomplete session.")
        val accessToken = response.optString("access_token")
        val refreshToken = response.optString("refresh_token")
        val userId = user.optString("id")
        if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank()) {
            throw IllegalStateException("The authentication service returned an incomplete session.")
        }
        val expiresAtSeconds = response.optLong("expires_at", 0L)
        val expiresInSeconds = response.optLong("expires_in", 3600L)
        val expiresAtMillis = if (expiresAtSeconds > 0L) {
            expiresAtSeconds * 1000L
        } else {
            System.currentTimeMillis() + expiresInSeconds.coerceAtLeast(0L) * 1000L
        }
        return AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            tokenType = response.optString("token_type", "bearer"),
            expiresAtMillis = expiresAtMillis,
            userId = userId,
            email = user.optString("email").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun friendlyAuthError(responseBody: String, status: Int): String {
        val json = runCatching { JSONObject(responseBody) }.getOrNull()
        val code = json?.optString("code").orEmpty()
            .ifBlank { json?.optString("error_code").orEmpty() }
        val message = json?.optString("msg").orEmpty()
            .ifBlank { json?.optString("message").orEmpty() }
            .ifBlank { json?.optString("error_description").orEmpty() }
        return when (code) {
            "invalid_credentials" -> "Email or password is incorrect."
            "email_not_confirmed" -> "Please confirm your email address before signing in."
            "user_already_exists" -> "An account with this email already exists. Try signing in."
            "weak_password" -> "Choose a stronger password that meets the account requirements."
            "captcha_failed" -> "Security verification failed. Please try again."
            "over_email_send_rate_limit" -> "Please wait before requesting another email."
            "over_request_rate_limit" -> "Too many attempts. Try again in a few minutes."
            else -> when (status) {
                400, 422 -> message.takeIf { it.isNotBlank() }
                    ?: "We couldn't process that request. Check your details and try again."
                401 -> "Email or password is incorrect."
                429 -> "Too many attempts. Please wait a few minutes and try again."
                in 500..599 -> "The authentication service is temporarily unavailable. Please try again."
                else -> "We couldn't complete that request. Please try again."
            }
        }
    }
}
