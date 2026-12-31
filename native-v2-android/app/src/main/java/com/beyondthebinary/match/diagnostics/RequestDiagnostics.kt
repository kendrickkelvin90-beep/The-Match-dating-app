package com.beyondthebinary.match.diagnostics

data class FailedRequest(
    val host: String,
    val statusCode: Int?,
    val message: String,
    val durationMillis: Long
)

object RequestDiagnostics {
    @Volatile
    var lastFailure: FailedRequest? = null
        private set

    fun recordFailure(host: String, statusCode: Int?, message: String, durationMillis: Long) {
        lastFailure = FailedRequest(
            host = host,
            statusCode = statusCode,
            message = message.take(240),
            durationMillis = durationMillis.coerceAtLeast(0L)
        )
    }
}
