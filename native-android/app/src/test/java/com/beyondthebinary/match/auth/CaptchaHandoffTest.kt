package com.beyondthebinary.match.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class CaptchaHandoffTest {
    private val state = "0123456789abcdef0123456789abcdef"

    @Test
    fun challengeUrlContainsOnlyValidatedState() {
        assertEquals(
            "https://match.beyondthebinarymedia.online/native-captcha/?state=$state",
            CaptchaHandoff.challengeUrl(state)
        )
    }

    @Test
    fun debugChallengeUrlUsesTheTestedPagesPreview() {
        assertEquals(
            "https://password-recovery-turnstile.the-match-a9g.pages.dev/native-captcha/?state=$state",
            CaptchaHandoff.challengeUrl(state, usePreview = true)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun challengeUrlRejectsMalformedState() {
        CaptchaHandoff.challengeUrl("not-a-state")
    }

    @Test
    fun readsTokenOnlyFromExpectedCallback() {
        val token = "turnstile.token-value_123"
        val url = "thematch://captcha-callback?state=$state&token=" +
            URLEncoder.encode(token, StandardCharsets.UTF_8.name()).replace("+", "%20")

        assertEquals(token, CaptchaHandoff.readToken(url, state))
    }

    @Test
    fun rejectsWrongSchemeHostAndState() {
        val token = "turnstile-token"
        assertNull(CaptchaHandoff.readToken("https://captcha-callback?state=$state&token=$token", state))
        assertNull(CaptchaHandoff.readToken("thematch://other?state=$state&token=$token", state))
        assertNull(CaptchaHandoff.readToken("thematch://captcha-callback?state=ffffffffffffffffffffffffffffffff&token=$token", state))
    }

    @Test
    fun rejectsDuplicateMissingAndExtraParameters() {
        assertNull(CaptchaHandoff.readToken("thematch://captcha-callback?state=$state&state=$state&token=x", state))
        assertNull(CaptchaHandoff.readToken("thematch://captcha-callback?state=$state", state))
        assertNull(CaptchaHandoff.readToken("thematch://captcha-callback?state=$state&token=x&extra=y", state))
    }

    @Test
    fun rejectsEmptyWhitespaceAndOversizedTokens() {
        assertNull(CaptchaHandoff.readToken("thematch://captcha-callback?state=$state&token=", state))
        assertNull(CaptchaHandoff.readToken("thematch://captcha-callback?state=$state&token=has%20space", state))
        val oversized = "x".repeat(CaptchaHandoff.TOKEN_MAX_LENGTH + 1)
        assertNull(CaptchaHandoff.readToken("thematch://captcha-callback?state=$state&token=$oversized", state))
    }

    @Test
    fun validatesFiveMinuteHandoffWindow() {
        assertTrue(CaptchaHandoff.isFresh(1_000L, 1_000L))
        assertTrue(CaptchaHandoff.isFresh(1_000L, 301_000L))
        assertFalse(CaptchaHandoff.isFresh(1_000L, 301_001L))
        assertFalse(CaptchaHandoff.isFresh(2_000L, 1_999L))
    }
}
