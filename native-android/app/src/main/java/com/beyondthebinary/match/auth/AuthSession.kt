package com.beyondthebinary.match.auth

/** A Supabase Auth session. Tokens must only be persisted through AuthSessionStore. */
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val expiresAtMillis: Long,
    val userId: String,
    val email: String?,
    val registrationAnswers: Map<String, String> = emptyMap()
) {
    fun isExpired(nowMillis: Long = System.currentTimeMillis(), safetyWindowMillis: Long = 60_000L): Boolean =
        expiresAtMillis <= nowMillis + safetyWindowMillis
}

data class SignUpResult(
    val session: AuthSession?,
    val emailConfirmationRequired: Boolean
)
