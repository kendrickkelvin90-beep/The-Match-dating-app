package com.beyondthebinary.match.auth

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

/** CAPTCHA handoff is used only for native password-reset requests. */
object CaptchaHandoff {
    const val CALLBACK_SCHEME = "thematch"
    const val CALLBACK_HOST = "captcha-callback"
    private const val TOKEN_MAX_LENGTH = 2048
    private const val TOKEN_TTL_MILLIS = 5 * 60 * 1000L
    private const val PRODUCTION_URL = "https://match.beyondthebinarymedia.online/native-captcha/"
    private const val PREVIEW_URL = "https://password-recovery-turnstile.the-match-a9g.pages.dev/native-captcha/"
    private val statePattern = Regex("^[a-f0-9]{32}$")

    fun createState(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun challengeUrl(state: String, usePreview: Boolean = false): String {
        require(statePattern.matches(state))
        val base = if (usePreview) PREVIEW_URL else PRODUCTION_URL
        return "$base?state=$state"
    }

    fun readToken(callbackUrl: String, expectedState: String): String? {
        if (!statePattern.matches(expectedState)) return null
        val uri = runCatching { URI(callbackUrl) }.getOrNull() ?: return null
        if (!uri.scheme.equals(CALLBACK_SCHEME, true) || !uri.host.equals(CALLBACK_HOST, true)) return null
        if (uri.rawPath.orEmpty().isNotEmpty() || uri.rawFragment != null || uri.rawUserInfo != null || uri.port != -1) return null
        val params = linkedMapOf<String, String>()
        for (part in (uri.rawQuery ?: return null).split("&")) {
            val i = part.indexOf('=')
            if (i <= 0) return null
            val key = runCatching { URLDecoder.decode(part.substring(0, i), StandardCharsets.UTF_8.name()) }.getOrNull() ?: return null
            val value = runCatching { URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8.name()) }.getOrNull() ?: return null
            if (params.put(key, value) != null) return null
        }
        if (params.keys != setOf("state", "token") || params["state"] != expectedState) return null
        return params["token"]?.takeIf { it.isNotBlank() && it.length <= TOKEN_MAX_LENGTH && it.none(Char::isWhitespace) }
    }

    fun isFresh(createdAtMillis: Long, nowMillis: Long): Boolean =
        nowMillis - createdAtMillis in 0..TOKEN_TTL_MILLIS
}
