package com.beyondthebinary.match.network

import com.beyondthebinary.match.BuildConfig
import kotlinx.coroutines.withTimeout

const val NETWORK_TIMEOUT_MILLIS = 15_000L

suspend fun <T> withMatchNetworkTimeout(block: suspend () -> T): T =
    withTimeout(NETWORK_TIMEOUT_MILLIS) { block() }

object SupabaseConfiguration {
    val url: String get() = BuildConfig.SUPABASE_URL
    val publishableKey: String get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    val isConfigured: Boolean
        get() = url.startsWith("https://") && publishableKey.isNotBlank()
}
