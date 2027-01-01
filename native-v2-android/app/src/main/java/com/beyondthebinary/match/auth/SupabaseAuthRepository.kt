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

data class SessionRestoreResult(
    val state: State,
    val message: String = ""
) {
    enum class State { RESTORED, SIGN_IN_REQUIRED, RETRY }
}

class SupabaseAuthRepository(context: Context) {
    private val sessions = EncryptedSessionStore(context.applicationContext)


    /**
     * Restores a previously encrypted Supabase session. Expiring access tokens are
     * rotated with the refresh token, and every restored access token is verified
     * against /auth/v1/user before the app enters its signed-in area.
     */
    suspend fun restoreSession(): SessionRestoreResult =
        withMatchNetworkTimeout {
            withContext(Dispatchers.IO) {
                if (!SupabaseConfiguration.isConfigured) {
                    return@withContext SessionRestoreResult(
                        SessionRestoreResult.State.RETRY,
                        "Authentication is not configured. Check your connection and try again."
                    )
                }
                val serialized = runCatching { sessions.load() }.getOrNull()
                    ?: return@withContext SessionRestoreResult(SessionRestoreResult.State.SIGN_IN_REQUIRED)
                val saved = runCatching { JSONObject(serialized) }.getOrNull()
                    ?: run {
                        runCatching { sessions.clear() }
                        return@withContext SessionRestoreResult(SessionRestoreResult.State.SIGN_IN_REQUIRED)
                    }
                val accessToken = saved.optString("access_token")
                val refreshToken = saved.optString("refresh_token")
                if (accessToken.isBlank() || refreshToken.isBlank()) {
                    runCatching { sessions.clear() }
                    return@withContext SessionRestoreResult(SessionRestoreResult.State.SIGN_IN_REQUIRED)
                }

                val expiresAt = saved.optLong("expires_at", 0L)
                val shouldRefresh = expiresAt > 0L && expiresAt <= (System.currentTimeMillis() / 1000L) + 60L
                if (!shouldRefresh) {
                    when (verifyAccessToken(accessToken)) {
                        200 -> return@withContext SessionRestoreResult(SessionRestoreResult.State.RESTORED)
                        401, 403 -> Unit // Access token expired or revoked; try the refresh token.
                        null -> return@withContext SessionRestoreResult(
                            SessionRestoreResult.State.RETRY,
                            "Couldn't verify your saved session. Check your connection and retry."
                        )
                        else -> return@withContext SessionRestoreResult(
                            SessionRestoreResult.State.RETRY,
                            "The sign-in service is temporarily unavailable. Please retry."
                        )
                    }
                }

                val refreshed = refreshSession(refreshToken)
                if (refreshed.first == null) {
                    val status = refreshed.second
                    if (status == 400 || status == 401 || status == 403) {
                        runCatching { sessions.clear() }
                        return@withContext SessionRestoreResult(SessionRestoreResult.State.SIGN_IN_REQUIRED)
                    }
                    return@withContext SessionRestoreResult(
                        SessionRestoreResult.State.RETRY,
                        "Couldn't refresh your saved session. Check your connection and retry."
                    )
                }
                val newSession = refreshed.first!!
                val newAccessToken = newSession.optString("access_token")
                val newRefreshToken = newSession.optString("refresh_token")
                if (newAccessToken.isBlank() || newRefreshToken.isBlank()) {
                    runCatching { sessions.clear() }
                    return@withContext SessionRestoreResult(SessionRestoreResult.State.SIGN_IN_REQUIRED)
                }
                runCatching { sessions.save(newSession.toString()) }.getOrElse {
                    return@withContext SessionRestoreResult(
                        SessionRestoreResult.State.RETRY,
                        "Your refreshed session couldn't be saved securely. Please retry."
                    )
                }
                when (verifyAccessToken(newAccessToken)) {
                    200 -> SessionRestoreResult(SessionRestoreResult.State.RESTORED)
                    401, 403 -> {
                        runCatching { sessions.clear() }
                        SessionRestoreResult(SessionRestoreResult.State.SIGN_IN_REQUIRED)
                    }
                    else -> SessionRestoreResult(
                        SessionRestoreResult.State.RETRY,
                        "Your session was refreshed, but couldn't be verified yet. Please retry."
                    )
                }
            }
        }

    /** Returns HTTP status, or null when the request could not reach Supabase. */
    private fun verifyAccessToken(token: String): Int? {
        var connection: HttpURLConnection? = null
        val started = System.nanoTime()
        return try {
            connection = (URL(SupabaseConfiguration.url.trimEnd('/') + "/auth/v1/user").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                setRequestProperty("Authorization", "Bearer $token")
            }
            val status = connection.responseCode
            if (status !in 200..299 && status !in listOf(401, 403)) {
                val message = runCatching {
                    connection?.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                }.getOrDefault("Session verification failed.")
                RequestDiagnostics.recordFailure(
                    URL(SupabaseConfiguration.url).host, status, message,
                    (System.nanoTime() - started) / 1_000_000
                )
            }
            status
        } catch (error: Exception) {
            RequestDiagnostics.recordFailure(
                URL(SupabaseConfiguration.url).host, null, error.message ?: "Session verification failed.",
                (System.nanoTime() - started) / 1_000_000
            )
            null
        } finally {
            connection?.disconnect()
        }
    }

    /** Pair of refreshed JSON session (if successful) and HTTP status. */
    private fun refreshSession(refreshToken: String): Pair<JSONObject?, Int?> {
        var connection: HttpURLConnection? = null
        val started = System.nanoTime()
        return try {
            connection = (URL(SupabaseConfiguration.url.trimEnd('/') + "/auth/v1/token?grant_type=refresh_token").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                setRequestProperty("Authorization", "Bearer " + SupabaseConfiguration.publishableKey)
            }
            connection.outputStream.use {
                it.write(JSONObject().put("refresh_token", refreshToken).toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status in 200..299) {
                Pair(runCatching { JSONObject(responseText) }.getOrNull(), status)
            } else {
                val response = runCatching { JSONObject(responseText) }.getOrElse { JSONObject() }
                val message = response.optString("message").ifBlank {
                    response.optString("msg").ifBlank { "Session refresh failed (HTTP $status)." }
                }
                RequestDiagnostics.recordFailure(
                    URL(SupabaseConfiguration.url).host, status, message,
                    (System.nanoTime() - started) / 1_000_000
                )
                Pair(null, status)
            }
        } catch (error: Exception) {
            RequestDiagnostics.recordFailure(
                URL(SupabaseConfiguration.url).host, null, error.message ?: "Session refresh failed.",
                (System.nanoTime() - started) / 1_000_000
            )
            Pair(null, null)
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun signUp(email: String, password: String, registrationAnswers: JSONObject): AuthResult {
        val metadata = JSONObject().put("registration_answers", registrationAnswers)
        val redirect = URLEncoder.encode("com.beyondthebinary.match://auth/callback", "UTF-8")
        return request(
            "/auth/v1/signup?redirect_to=$redirect",
            JSONObject().put("email", email).put("password", password).put("data", metadata),
            persistSession = true
        )
    }

    /** Starts Supabase's hosted Google OAuth flow and returns to the native app callback. */
    fun googleOAuthUrl(): String? {
        if (!SupabaseConfiguration.isConfigured) return null
        val redirect = URLEncoder.encode("com.beyondthebinary.match://auth/callback", "UTF-8")
        return SupabaseConfiguration.url.trimEnd('/') +
            "/auth/v1/authorize?provider=google&redirect_to=$redirect"
    }

    /** Validates and securely stores the session returned by Supabase after Google OAuth. */
    suspend fun acceptOAuthTokens(accessToken: String, refreshToken: String, expiresIn: Long): AuthResult =
        withMatchNetworkTimeout {
            withContext(Dispatchers.IO) {
                if (!SupabaseConfiguration.isConfigured) {
                    return@withContext AuthResult(false, "Google sign-in is not configured. Please try email sign-in.")
                }
                if (accessToken.isBlank() || refreshToken.isBlank()) {
                    return@withContext AuthResult(false, "Google sign-in did not return a complete session. Please try again.")
                }
                var connection: HttpURLConnection? = null
                val started = System.nanoTime()
                try {
                    connection = (URL(SupabaseConfiguration.url.trimEnd('/') + "/auth/v1/user").openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                        setRequestProperty("Authorization", "Bearer $accessToken")
                    }
                    val status = connection.responseCode
                    val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) {
                        val response = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
                        val message = response.optString("message").ifBlank {
                            response.optString("error_description").ifBlank { "Google sign-in could not be verified (HTTP $status)." }
                        }
                        RequestDiagnostics.recordFailure(URL(SupabaseConfiguration.url).host, status, message, (System.nanoTime() - started) / 1_000_000)
                        return@withContext AuthResult(false, message.take(180))
                    }
                    val user = JSONObject(body)
                    if (!persistRegistrationAnswers(accessToken, user)) {
                        return@withContext AuthResult(false, "Your account is signed in, but we couldn't save your dating preferences yet. Please retry sign-in so we can finish setting up your dating lane.")
                    }
                    val session = JSONObject()
                        .put("access_token", accessToken)
                        .put("refresh_token", refreshToken)
                        .put("token_type", "bearer")
                        .put("expires_in", expiresIn)
                        .put("expires_at", System.currentTimeMillis() / 1000L + expiresIn)
                        .put("user", user)
                    sessions.save(session.toString())
                    AuthResult(true, "Signed in successfully.")
                } catch (error: Exception) {
                    RequestDiagnostics.recordFailure(URL(SupabaseConfiguration.url).host, null, error.message ?: "Google sign-in failed.", (System.nanoTime() - started) / 1_000_000)
                    AuthResult(false, "Couldn't complete Google sign-in securely. Please retry.")
                } finally {
                    connection?.disconnect()
                }
            }
        }

    /**
     * Mirrors the website's existing persistPendingRegistrationAnswers() path.
     * The existing member_onboarding RLS policy permits an authenticated member
     * to upsert only their own row. No schema, policy, or lane-classifier changes.
     */
    private fun persistRegistrationAnswers(accessToken: String, user: JSONObject): Boolean {
        val metadata = user.optJSONObject("user_metadata") ?: return true
        val answers = metadata.optJSONObject("registration_answers") ?: return true
        if (answers.length() == 0) return true

        var connection: HttpURLConnection? = null
        val started = System.nanoTime()
        return try {
            val now = java.time.Instant.now().toString()
            val safetyAccepted = answers.optString("respect_boundaries") == "yes" &&
                answers.optString("community_safety") == "yes"
            val payload = JSONObject()
                .put("user_id", user.optString("id"))
                .put("current_step", 3)
                .put("answers", answers)
                .put("safety_accepted", safetyAccepted)
                .put("terms_accepted", answers.optString("terms_accepted") == "yes")
                .put("age_confirmed", answers.optString("age_confirmed") == "yes")
                .put("completed_at", now)
                .put("updated_at", now)

            connection = (URL(SupabaseConfiguration.url.trimEnd('/') +
                "/rest/v1/member_onboarding?on_conflict=user_id").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal")
                setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            connection.outputStream.use {
                it.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            if (status in 200..299) {
                // Match the website: clear the temporary sensitive Auth metadata
                // only after the existing onboarding row has been saved.
                clearPendingRegistrationAnswers(accessToken)
                metadata.put("registration_answers", JSONObject.NULL)
                true
            } else {
                val message = runCatching {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull().orEmpty().ifBlank { "Registration answers could not be saved (HTTP $status)." }
                RequestDiagnostics.recordFailure(
                    URL(SupabaseConfiguration.url).host, status, message,
                    (System.nanoTime() - started) / 1_000_000
                )
                false
            }
        } catch (error: Exception) {
            RequestDiagnostics.recordFailure(
                URL(SupabaseConfiguration.url).host, null,
                error.message ?: "Registration answers could not be saved.",
                (System.nanoTime() - started) / 1_000_000
            )
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun clearPendingRegistrationAnswers(accessToken: String) {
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
            connection.outputStream.use {
                it.write(JSONObject().put("data", JSONObject().put("registration_answers", JSONObject.NULL))
                    .toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                RequestDiagnostics.recordFailure(
                    URL(SupabaseConfiguration.url).host, status,
                    "Saved onboarding answers, but temporary Auth metadata could not be cleared.",
                    0
                )
            }
        } catch (error: Exception) {
            RequestDiagnostics.recordFailure(
                URL(SupabaseConfiguration.url).host, null,
                error.message ?: "Temporary Auth metadata could not be cleared.", 0
            )
        } finally {
            connection?.disconnect()
        }
    }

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

    suspend fun resendSignupConfirmation(email: String): AuthResult {
        val redirect = URLEncoder.encode("com.beyondthebinary.match://auth/callback", "UTF-8")
        return request(
            "/auth/v1/resend?redirect_to=$redirect",
            JSONObject().put("type", "signup").put("email", email),
            persistSession = false
        )
    }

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
                            val accessToken = response.optString("access_token")
                            val user = response.optJSONObject("user") ?: JSONObject()
                            if (!persistRegistrationAnswers(accessToken, user)) {
                                return@withContext AuthResult(false, "Your account is signed in, but we couldn't save your dating preferences yet. Please retry sign-in so we can finish setting up your dating lane.")
                            }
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
                        } else if (path.startsWith("/auth/v1/signup")) {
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
