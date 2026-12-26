package com.beyondthebinary.match.auth

import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Minimal native Supabase Auth transport for password recovery.
 *
 * Only the public publishable key is shipped in the APK. The CAPTCHA secret
 * remains in Supabase Auth settings and is never included in this client.
 */
class SupabaseAuth {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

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
                    val stream = if (status in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }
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

    private fun friendlyAuthError(responseBody: String, status: Int): String {
        val json = runCatching { JSONObject(responseBody) }.getOrNull()
        val code = json?.optString("code").orEmpty()
            .ifBlank { json?.optString("error_code").orEmpty() }
        return when (code) {
            "captcha_failed" -> "Security verification failed. Please try again."
            "over_email_send_rate_limit" -> "Please wait before requesting another reset email."
            "over_request_rate_limit" -> "Too many attempts. Try again in a few minutes."
            else -> when (status) {
                400, 422 -> "We couldn't process that request. Check the email address and try again."
                429 -> "Too many attempts. Please wait a few minutes and try again."
                in 500..599 -> "The password recovery service is temporarily unavailable. Please try again."
                else -> "We couldn't send the reset request. Please try again."
            }
        }
    }
}
