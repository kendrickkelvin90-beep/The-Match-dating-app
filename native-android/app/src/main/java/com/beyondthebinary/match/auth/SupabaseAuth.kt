package com.beyondthebinary.match.auth

import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.concurrent.Executors

class MemberRestrictedException(message: String) : IllegalStateException(message)

/**
 * Native Supabase Auth and member-bootstrap transport.
 * Only the public publishable key is shipped in the APK. Never put the
 * service-role key or Turnstile secret in this client.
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

    fun exchangeOAuthCode(
        authCode: String,
        codeVerifier: String,
        onComplete: (Result<AuthSession>) -> Unit
    ) {
        val body = JSONObject()
            .put("auth_code", authCode)
            .put("code_verifier", codeVerifier)
        executeJson("/auth/v1/token?grant_type=pkce", body, null) { result ->
            onComplete(result.map(::parseSession))
        }
    }

    fun signUp(
        email: String,
        password: String,
        registrationMetadata: Map<String, String>,
        onComplete: (Result<SignUpResult>) -> Unit
    ) {
        val metadata = JSONObject()
        registrationMetadata.forEach { (key, value) -> metadata.put(key, value) }
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("data", JSONObject().put("registration_answers", metadata))

        executeJson("/auth/v1/signup", body, null) { result ->
            onComplete(result.map { response ->
                val session = if (response.has("access_token") && response.has("refresh_token")) {
                    parseSession(response)
                } else {
                    null
                }
                SignUpResult(session = session, emailConfirmationRequired = session == null)
            })
        }
    }

    fun refreshSession(
        refreshToken: String,
        fallbackRegistrationAnswers: Map<String, String> = emptyMap(),
        onComplete: (Result<AuthSession>) -> Unit
    ) {
        val body = JSONObject().put("refresh_token", refreshToken)
        executeJson("/auth/v1/token?grant_type=refresh_token", body, null) { result ->
            onComplete(result.map { response ->
                val refreshed = parseSession(response)
                if (refreshed.registrationAnswers.isEmpty() && fallbackRegistrationAnswers.isNotEmpty()) {
                    refreshed.copy(registrationAnswers = fallbackRegistrationAnswers)
                } else {
                    refreshed
                }
            })
        }
    }

    fun signOut(accessToken: String, onComplete: (Result<Unit>) -> Unit) {
        executeJson("/auth/v1/logout", JSONObject(), accessToken) { result ->
            onComplete(result.map { Unit })
        }
    }

    /**
     * Completes the safe part of the existing web post-auth bootstrap:
     * persist pending registration answers/private contact details, create
     * the member's empty profile row if needed, then check account moderation.
     */
    fun bootstrapMember(session: AuthSession, onComplete: (Result<AuthSession>) -> Unit) {
        executor.execute {
            val result = runCatching {
                enforceMemberModeration(session)
                val current = persistPendingRegistrationAnswers(session)
                ensureProfileRow(current)
                current
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun requestPasswordReset(
        email: String,
        redirectTo: String,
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
                        .put("redirect_to", redirectTo)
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

    fun updatePassword(accessToken: String, newPassword: String, onComplete: (Result<Unit>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/user")
                val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    connectTimeout = 20_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    setRequestProperty("Authorization", "Bearer $accessToken")
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    connection.outputStream.use {
                        it.write(JSONObject().put("password", newPassword).toString().toByteArray(Charsets.UTF_8))
                    }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) throw IllegalStateException(friendlyAuthError(responseBody, status))
                } finally { connection.disconnect() }
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun loadDiscoverProfiles(
        session: AuthSession,
        onComplete: (Result<List<DiscoverProfile>>) -> Unit
    ) {
        executor.execute {
            val result = runCatching {
                val response = requestRest(
                    method = "POST",
                    path = "/rest/v1/rpc/discover_profiles_secure",
                    body = JSONObject()
                        .put("p_max_distance_km", 20050)
                        .put("p_min_age", 18)
                        .put("p_max_age", 79)
                        .put("p_city", JSONObject.NULL),
                    accessToken = session.accessToken
                )
                val rows = JSONArray(response)
                buildList {
                    for (index in 0 until rows.length()) {
                        val row = rows.optJSONObject(index) ?: continue
                        val id = row.optString("id")
                        if (id.isBlank()) continue
                        add(
                            DiscoverProfile(
                                id = id,
                                displayName = row.optString("display_name").ifBlank { "Member" },
                                age = row.optInt("age").takeIf { row.has("age") && !row.isNull("age") },
                                genderIdentity = row.optString("gender_identity").takeIf { it.isNotBlank() && it != "null" },
                                interestedIn = row.optString("interested_in").takeIf { it.isNotBlank() && it != "null" },
                                bio = row.optString("bio").takeIf { it.isNotBlank() && it != "null" },
                                city = row.optString("city").takeIf { it.isNotBlank() && it != "null" },
                                verified = row.optBoolean("is_verified", false),
                                distanceKm = row.optDouble("distance_km").takeIf { !it.isNaN() && !row.isNull("distance_km") }
                            )
                        )
                    }
                }
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun likeProfile(session: AuthSession, profileId: String, onComplete: (Result<Unit>) -> Unit) {
        executor.execute {
            val result = runCatching {
                requestRest(
                    method = "POST",
                    path = "/rest/v1/likes",
                    body = JSONObject().put("liker_id", session.userId).put("liked_id", profileId),
                    accessToken = session.accessToken,
                    prefer = "return=minimal"
                )
                Unit
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun passProfile(session: AuthSession, profileId: String, onComplete: (Result<Unit>) -> Unit) {
        executor.execute {
            val result = runCatching {
                requestRest(
                    method = "POST",
                    path = "/rest/v1/profile_passes",
                    body = JSONObject().put("passer_id", session.userId).put("passed_id", profileId),
                    accessToken = session.accessToken,
                    prefer = "return=minimal"
                )
                Unit
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun close() {
        executor.shutdown()
    }

    private fun persistPendingRegistrationAnswers(session: AuthSession): AuthSession {
        val pending = session.registrationAnswers
        if (pending.isEmpty()) return session

        val answers = JSONObject()
        pending.forEach { (key, value) -> answers.put(key, value) }
        val phoneNumber = answers.optString("phone_number").takeIf { it.isNotBlank() && it != "null" }
        val recoveryEmail = answers.optString("recovery_email").takeIf { it.isNotBlank() && it != "null" }
        answers.remove("phone_number")
        answers.remove("recovery_email")

        val now = Instant.now().toString()
        val onboarding = JSONObject()
            .put("user_id", session.userId)
            .put("current_step", 3)
            .put("answers", answers)
            .put("safety_accepted", answers.optString("safety_commitment") == "yes")
            .put("terms_accepted", answers.optString("terms_accepted") == "yes")
            .put("age_confirmed", answers.optString("age_confirmed") == "yes")
            .put("completed_at", now)
            .put("updated_at", now)

        requestRest(
            method = "POST",
            path = "/rest/v1/member_onboarding?on_conflict=user_id",
            body = onboarding,
            accessToken = session.accessToken,
            prefer = "resolution=merge-duplicates,return=minimal"
        )

        if (phoneNumber != null || recoveryEmail != null) {
            val privateDetails = JSONObject()
                .put("user_id", session.userId)
                .put("phone_number", phoneNumber ?: JSONObject.NULL)
                .put("recovery_email", recoveryEmail ?: JSONObject.NULL)
                .put("updated_at", now)
            requestRest(
                method = "POST",
                path = "/rest/v1/member_private_details?on_conflict=user_id",
                body = privateDetails,
                accessToken = session.accessToken,
                prefer = "resolution=merge-duplicates,return=minimal"
            )
        }

        // Clearing temporary auth metadata is best-effort, matching the web flow.
        // If this fails, retain the encrypted copy so the idempotent upsert can retry.
        val cleared = runCatching {
            requestRest(
                method = "PUT",
                path = "/auth/v1/user",
                body = JSONObject().put("data", JSONObject().put("registration_answers", JSONObject.NULL)),
                accessToken = session.accessToken
            )
        }.isSuccess
        return if (cleared) session.copy(registrationAnswers = emptyMap()) else session
    }

    private fun ensureProfileRow(session: AuthSession) {
        val response = requestRest(
            method = "GET",
            path = "/rest/v1/profiles?select=id&id=eq.${session.userId}&limit=1",
            accessToken = session.accessToken
        )
        val rows = JSONArray(response)
        if (rows.length() > 0) return

        requestRest(
            method = "POST",
            path = "/rest/v1/profiles",
            body = JSONObject()
                .put("id", session.userId)
                .put("display_name", "Member"),
            accessToken = session.accessToken,
            prefer = "return=minimal"
        )
    }

    private fun enforceMemberModeration(session: AuthSession) {
        try {
            val response = requestRest(
                method = "GET",
                path = "/rest/v1/member_moderation?select=status,reason,expires_at&user_id=eq.${session.userId}&limit=1",
                accessToken = session.accessToken
            )
            val row = JSONArray(response).optJSONObject(0) ?: return
            val status = row.optString("status")
            if (status == "banned") {
                throw MemberRestrictedException(
                    "This account has been permanently banned from The Match. Contact support if you believe this is an error."
                )
            }
            if (status == "suspended") {
                val expiry = row.optString("expires_at")
                val active = runCatching { Instant.parse(expiry).toEpochMilli() > System.currentTimeMillis() }
                    .getOrDefault(false)
                if (active) {
                    throw MemberRestrictedException(
                        "This account is temporarily suspended. Please try again after the suspension ends."
                    )
                }
            }
        } catch (restricted: MemberRestrictedException) {
            throw restricted
        } catch (_: Exception) {
            // As in the existing web client, a temporary moderation-read failure
            // does not lock a member out. Supabase Auth bans still block sign-in.
        }
    }

    private fun requestRest(
        method: String,
        path: String,
        accessToken: String,
        body: JSONObject? = null,
        prefer: String? = null
    ): String {
        val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            if (!prefer.isNullOrBlank()) setRequestProperty("Prefer", prefer)
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException(friendlyAuthError(responseBody, status))
            }
            return responseBody
        } finally {
            connection.disconnect()
        }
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
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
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

    private fun parseSession(
        response: JSONObject,
        fallbackRegistrationAnswers: Map<String, String> = emptyMap()
    ): AuthSession {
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
        val metadataAnswers = user.optJSONObject("user_metadata")
            ?.optJSONObject("registration_answers")
            ?.let { json ->
                buildMap {
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        put(key, json.optString(key))
                    }
                }
            }.orEmpty()
        return AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            tokenType = response.optString("token_type", "bearer"),
            expiresAtMillis = expiresAtMillis,
            userId = userId,
            email = user.optString("email").takeIf { it.isNotBlank() && it != "null" },
            registrationAnswers = metadataAnswers.ifEmpty { fallbackRegistrationAnswers }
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
