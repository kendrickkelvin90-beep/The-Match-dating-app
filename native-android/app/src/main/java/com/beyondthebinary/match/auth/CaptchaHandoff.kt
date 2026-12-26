package com.beyondthebinary.match.auth

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Validates the short-lived browser-to-app Turnstile handoff.
 *
 * The returned token is NOT trusted locally. Supabase Auth must validate it
 * with the configured CAPTCHA secret when resetPasswordForEmail is called.
 */
object CaptchaHandoff {
    const val CALLBACK_SCHEME = "thematch"
    const val CALLBACK_HOST = "captcha-callback"
    const val TOKEN_MAX_LENGTH = 2048
    const val TOKEN_TTL_MILLIS = 5 * 60 * 1000L

    private const val PRODUCTION_CHALLENGE_URL =
        "https://match.beyondthebinarymedia.online/native-captcha/"
    private const val PREVIEW_CHALLENGE_URL =
        "https://password-recovery-turnstile.the-match-a9g.pages.dev/native-captcha/"

    private val statePattern = Regex("^[a-f0-9]{32}$", RegexOption.IGNORE_CASE)

    fun createState(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
    }

    fun challengeUrl(state: String, usePreview: Boolean = false): String {
        require(statePattern.matches(state)) { "Invalid CAPTCHA handoff state" }
        val baseUrl = if (usePreview) PREVIEW_CHALLENGE_URL else PRODUCTION_CHALLENGE_URL
        return "$baseUrl?state=$state"
    }

    /**
     * Returns the one-time token only for the expected callback and state.
     * Rejects malformed URLs, duplicate/missing parameters, stale state
     * (checked by the caller), and oversized or whitespace-containing tokens.
     */
    fun readToken(callbackUrl: String, expectedState: String): String? {
        if (!statePattern.matches(expectedState)) return null

        val uri = try {
            URI(callbackUrl)
        } catch (_: Exception) {
            return null
        }

        if (!uri.scheme.equals(CALLBACK_SCHEME, ignoreCase = true)) return null
        if (!uri.host.equals(CALLBACK_HOST, ignoreCase = true)) return null
        if (uri.rawPath.orEmpty().isNotEmpty()) return null
        if (uri.rawFragment != null || uri.rawUserInfo != null || uri.port != -1) return null

        val parameters = parseQuery(uri.rawQuery ?: return null) ?: return null
        if (parameters.keys != setOf("state", "token")) return null

        val returnedState = parameters["state"] ?: return null
        val token = parameters["token"] ?: return null
        val stateMatches = MessageDigest.isEqual(
            expectedState.lowercase().toByteArray(StandardCharsets.US_ASCII),
            returnedState.lowercase().toByteArray(StandardCharsets.US_ASCII)
        )
        if (!stateMatches) return null
        if (token.isBlank() || token.length > TOKEN_MAX_LENGTH) return null
        if (token.any(Char::isWhitespace)) return null

        return token
    }

    fun isFresh(createdAtMillis: Long, nowMillis: Long): Boolean {
        val age = nowMillis - createdAtMillis
        return age in 0..TOKEN_TTL_MILLIS
    }

    private fun parseQuery(rawQuery: String): Map<String, String>? {
        val values = linkedMapOf<String, String>()
        for (part in rawQuery.split("&")) {
            if (part.isEmpty()) return null
            val separator = part.indexOf('=')
            if (separator <= 0) return null
            val key = decode(part.substring(0, separator)) ?: return null
            val value = decode(part.substring(separator + 1)) ?: return null
            if (values.put(key, value) != null) return null
        }
        return values
    }

    private fun decode(value: String): String? = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        null
    }
}
