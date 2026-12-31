package com.beyondthebinary.match.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class RequestDiagnosticsTest {
    @Test
    fun recordsOnlySafeRequestSummaryFields() {
        RequestDiagnostics.recordFailure(
            host = "rxbdmgzmwhjnkcclyrcq.supabase.co",
            statusCode = 503,
            message = "Service unavailable",
            durationMillis = 1200
        )
        val failure = RequestDiagnostics.lastFailure
        assertEquals("rxbdmgzmwhjnkcclyrcq.supabase.co", failure?.host)
        assertEquals(503, failure?.statusCode)
        assertEquals(1200L, failure?.durationMillis)
    }
}
