package com.beyondthebinary.match.auth

import android.content.Context
import com.beyondthebinary.match.diagnostics.RequestDiagnostics
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.network.withMatchNetworkTimeout
import com.beyondthebinary.match.security.EncryptedSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class AuthResult(val success: Boolean, val message: String, val needsEmailConfirmation: Boolean = false)

class SupabaseAuthRepository(context: Context) {
    private val sessions = EncryptedSessionStore(context.applicationContext)

    suspend fun signUp(email: String, password: String): AuthResult =
        request("/auth/v1/signup", JSONObject().put("email", email).put("password", password), persistSession = true)

    suspend fun signIn(email: String, password: String): AuthResult =
        request("/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", password), persistSession = true)

    suspend fun sendPasswordReset(email: String): AuthResult {
        val redirect = URLEncoder.encode("com.beyondthebinary.match://auth/callback", "UTF-8")
        return request(
            "/auth/v1/recover?redirect_to=$redirect",
            JSONObject().put("email", email),
            persistSession = false
        )
    }

    suspend fun updatePassword(accessToken: String, password: String): AuthResult =
        withMatchNetworkTimeout {
            withContext(Dispatchers.IO) {
                val started = System.nanoTime()
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(SupabaseConfiguration.url.trimEnd('/') + "/auth/v1/user").openConnection() as HttpURLConnection).apply {
                        requestMethod = "PUT"
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                        setRequestProperty("Authorization", "Bearer $accessToken")
                    }
                    connection.outputStream.use { it.write(JSONObject().put("password", password).toString().toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status in 200..299) AuthResult(true, "Password updated. Sign in with your new password.")
                    else {
                        val response = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
                        val message = response.optString("message").ifBlank { response.optString("msg").ifBlank { "Password update failed (HTTP $status)." } }
                        RequestDiagnostics.recordFailure(URL(SupabaseConfiguration.url).host, status, message, (System.nanoTime() - started) / 1_000_000)
                        AuthResult(false, message.take(180))
                    }
                } catch (error: Exception) {
                    RequestDiagnostics.recordFailure(URL(SupabaseConfiguration.url).host, null, error.message ?: "Password update failed.", (System.nanoTime() - started) / 1_000_000)
                    AuthResult(false, "Couldn't update your password securely. The link may have expired; request a new one.")
                } finally { connection?.disconnect() }
            }
        }

    suspend fun resendSignupConfirmation(email: String): AuthResult =
        request(
            "/auth/v1/resend",
            JSONObject().put("type", "signup").put("email", email),
            persistSession = false
        )

    private suspend fun request(path: String, body: JSONObject, persistSession: Boolean): AuthResult =
        withMatchNetworkTimeout {
            withContext(Dispatchers.IO) {
                if (!SupabaseConfiguration.isConfigured) {
                    return@withContext AuthResult(false, "Authentication is not configured yet. The app's Supabase publishable key must be added securely to GitHub Actions.")
                }
                val started = System.nanoTime()
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(SupabaseConfiguration.url.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                        setRequestProperty("Authorization", "Bearer " + SupabaseConfiguration.publishableKey)
                    }
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val response = runCatching { JSONObject(responseText) }.getOrElse { JSONObject() }
                    if (status !in 200..299) {
                        val message = response.optString("msg").ifBlank {
                            response.optString("message").ifBlank {
                                response.optString("error_description").ifBlank { "Authentication request failed (HTTP $status)." }
                            }
                        }
                        RequestDiagnostics.recordFailure(URL(SupabaseConfiguration.url).host, status, message, (System.nanoTime() - started) / 1_000_000)
                        AuthResult(false, message.take(180))
                    } else {
                        if (persistSession && response.has("access_token") && response.has("refresh_token")) {
                            sessions.save(response.toString())
                        }
                        if (persistSession && !response.has("access_token")) {
                            AuthResult(true, "Account created. Check your email to confirm your address before signing in.", needsEmailConfirmation = true)
                        } else if (path.contains("/token?")) {
                            AuthResult(true, "Signed in successfully.")
                        } else if (path.contains("/recover")) {
                            AuthResult(true, "If an account exists for this email, a password reset link has been sent.")
                        } else if (path.contains("/resend")) {
                            AuthResult(true, "A new confirmation email has been requested. Check your inbox and spam folder.")
                        } else if (path == "/auth/v1/signup") {
                            AuthResult(true, "Account created and signed in.")
                        } else {
                            AuthResult(true, "Account created. Check your email for confirmation.", needsEmailConfirmation = true)
                        }
                    }
                } catch (error: Exception) {
                    val message = error.message?.take(160) ?: "Network request failed."
                    RequestDiagnostics.recordFailure(URL(SupabaseConfiguration.url).host, null, message, (System.nanoTime() - started) / 1_000_000)
                    AuthResult(false, "Couldn't reach The Match securely. Check your connection and try again.")
                } finally {
                    connection?.disconnect()
                }
            }
        }
}
