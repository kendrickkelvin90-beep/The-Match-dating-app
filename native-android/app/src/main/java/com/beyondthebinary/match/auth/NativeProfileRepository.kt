package com.beyondthebinary.match.auth

import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

data class EditableMemberProfile(
    val displayName: String,
    val bio: String,
    val city: String
)

/**
 * Uses the signed-in member's access token and existing profiles table.
 * Row-level security remains the authority for which profile can be edited.
 */
class NativeProfileRepository {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun load(session: AuthSession, callback: (Result<EditableMemberProfile>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val userId = URLEncoder.encode(session.userId, "UTF-8")
                val response = request(
                    "GET",
                    "/rest/v1/profiles?select=display_name,bio,city&id=eq.$userId&limit=1",
                    session
                )
                val row = JSONArray(response).optJSONObject(0)
                    ?: throw IllegalStateException("Your profile could not be found.")
                EditableMemberProfile(
                    displayName = row.optString("display_name").takeUnless { it == "null" }.orEmpty(),
                    bio = row.optString("bio").takeUnless { it == "null" }.orEmpty(),
                    city = row.optString("city").takeUnless { it == "null" }.orEmpty()
                )
            }
            mainHandler.post { callback(result) }
        }
    }

    fun save(
        session: AuthSession,
        profile: EditableMemberProfile,
        callback: (Result<Unit>) -> Unit
    ) {
        executor.execute {
            val result = runCatching {
                val name = profile.displayName.trim()
                val bio = profile.bio.trim()
                val city = profile.city.trim()
                require(name.isNotBlank()) { "Enter the name you want members to see." }
                require(name.length <= 60) { "Your display name must be 60 characters or fewer." }
                require(bio.length <= 500) { "Your bio must be 500 characters or fewer." }
                require(city.length <= 100) { "Your city must be 100 characters or fewer." }

                val userId = URLEncoder.encode(session.userId, "UTF-8")
                val body = JSONObject()
                    .put("display_name", name)
                    .put("bio", bio.ifBlank { JSONObject.NULL })
                    .put("city", city.ifBlank { JSONObject.NULL })
                request(
                    "PATCH",
                    "/rest/v1/profiles?id=eq.$userId",
                    session,
                    body
                )
                Unit
            }
            mainHandler.post { callback(result) }
        }
    }

    fun close() = executor.shutdown()

    private fun request(
        method: String,
        path: String,
        session: AuthSession,
        body: JSONObject? = null
    ): String {
        val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Prefer", "return=minimal")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    val json = JSONObject(response)
                    json.optString("message").ifBlank { json.optString("hint") }
                }.getOrNull().orEmpty()
                throw IllegalStateException(
                    detail.ifBlank { "We couldn't access your profile. Please try again." }
                )
            }
            return response
        } finally {
            connection.disconnect()
        }
    }
}
