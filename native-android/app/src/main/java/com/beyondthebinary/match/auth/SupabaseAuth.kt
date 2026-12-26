package com.beyondthebinary.match.auth

import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Tokens are kept out of logs and are persisted only by SecureSessionStore. */
data class NativeAuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String
)

data class NativeAuthResult(
    val session: NativeAuthSession?,
    val userId: String?,
    val email: String?
) {
    val needsEmailConfirmation: Boolean get() = session == null && !userId.isNullOrBlank()
}

/**
 * Native Supabase Auth transport. The APK contains only the public publishable
 * key; service-role and CAPTCHA secrets remain server-side.
 */
class SupabaseAuth {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun signInWithPassword(
        email: String,
        password: String,
        onComplete: (Result<NativeAuthResult>) -> Unit
    ) = authRequest(
        path = "/auth/v1/token?grant_type=password",
        payload = JSONObject().put("email", email.trim()).put("password", password),
        onComplete = onComplete
    )

    fun refreshSession(
        refreshToken: String,
        onComplete: (Result<NativeAuthResult>) -> Unit
    ) = authRequest(
        path = "/auth/v1/token?grant_type=refresh_token",
        payload = JSONObject().put("refresh_token", refreshToken),
        onComplete = onComplete
    )

    fun signUp(
        email: String,
        password: String,
        answers: RegistrationAnswers,
        onComplete: (Result<NativeAuthResult>) -> Unit
    ) {
        val metadata = JSONObject().put(
            "registration_answers",
            JSONObject(answers.toMetadata())
        )
        val payload = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("data", metadata)
        authRequest("/auth/v1/signup?redirect_to=https%3A%2F%2Fmatch.beyondthebinarymedia.online%2F", payload, onComplete)
    }

    fun requestPasswordReset(
        email: String,
        captchaToken: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        executor.execute {
            val result = runCatching {
                val response = executeRequest(
                    "/auth/v1/recover",
                    JSONObject().put("email", email.trim()).put("captcha_token", captchaToken)
                )
                if (response.first !in 200..299) {
                    throw IllegalStateException(friendlyAuthError(response.second, response.first))
                }
            }
            mainHandler.post { onComplete(result) }
        }
    }

    private fun authRequest(
        path: String,
        payload: JSONObject,
        onComplete: (Result<NativeAuthResult>) -> Unit
    ) {
        executor.execute {
            val result = runCatching {
                val (status, body) = executeRequest(path, payload)
                if (status !in 200..299) {
                    throw IllegalStateException(friendlyAuthError(body, status))
                }
                val json = JSONObject(body)
                val user = json.optJSONObject("user")
                val userId = user?.optString("id")?.takeIf { it.isNotBlank() }
                val userEmail = user?.optString("email")?.takeIf { it.isNotBlank() }
                    ?: json.optString("email").takeIf { it.isNotBlank() }
                val accessToken = json.optString("access_token")
                val session = if (accessToken.isNotBlank()) {
                    NativeAuthSession(
                        accessToken = accessToken,
                        refreshToken = json.optString("refresh_token"),
                        expiresAt = System.currentTimeMillis() / 1000L + json.optLong("expires_in", 3600L),
                        userId = userId ?: throw IllegalStateException("The authentication response was incomplete."),
                        email = userEmail ?: ""
                    )
                } else null
                NativeAuthResult(session, userId, userEmail)
            }
            mainHandler.post { onComplete(result) }
        }
    }

    private fun executeRequest(path: String, payload: JSONObject): Pair<Int, String> {
        val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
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
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return status to response
        } finally {
            connection.disconnect()
        }
    }

    fun close() {
        executor.shutdown()
    }

    private fun friendlyAuthError(responseBody: String, status: Int): String {
        val json = runCatching { JSONObject(responseBody) }.getOrNull()
        val code = json?.optString("code").orEmpty()
            .ifBlank { json?.optString("error_code").orEmpty() }
        val description = json?.optString("msg").orEmpty()
            .ifBlank { json?.optString("message").orEmpty() }
        return when (code) {
            "captcha_failed" -> "Security verification failed. Please try again."
            "over_email_send_rate_limit" -> "Please wait before requesting another email."
            "over_request_rate_limit" -> "Too many attempts. Try again in a few minutes."
            "user_banned" -> "This account is restricted. Please contact The Match support."
            else -> when (status) {
                400, 401, 422 -> when {
                    description.contains("confirm", ignoreCase = true) ->
                        "Please confirm your email address before logging in."
                    description.contains("password", ignoreCase = true) ->
                        "The email or password is incorrect."
                    else -> "We couldn't complete that request. Check your details and try again."
                }
                429 -> "Too many attempts. Please wait a few minutes and try again."
                in 500..599 -> "The authentication service is temporarily unavailable. Please try again."
                else -> "We couldn't complete that request. Please try again."
            }
        }
    }
}
