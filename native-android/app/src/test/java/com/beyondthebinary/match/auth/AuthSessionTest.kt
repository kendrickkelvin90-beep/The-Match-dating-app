package com.beyondthebinary.match.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthSessionTest {
    private fun session(expiresAt: Long) = AuthSession(
        accessToken = "access",
        refreshToken = "refresh",
        tokenType = "bearer",
        expiresAtMillis = expiresAt,
        userId = "user-id",
        email = "member@example.com"
    )

    @Test
    fun sessionIsUsableOutsideTheRefreshSafetyWindow() {
        assertFalse(session(200_000L).isExpired(nowMillis = 100_000L))
    }

    @Test
    fun sessionRequestsRefreshInsideTheSafetyWindow() {
        assertTrue(session(150_000L).isExpired(nowMillis = 100_000L))
    }

    @Test
    fun sessionIsExpiredAfterItsExpiryTime() {
        assertTrue(session(90_000L).isExpired(nowMillis = 100_000L))
    }
}
