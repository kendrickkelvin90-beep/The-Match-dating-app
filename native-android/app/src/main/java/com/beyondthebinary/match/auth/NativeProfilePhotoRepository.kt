package com.beyondthebinary.match.auth

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

data class NativeProfilePhoto(
    val id: String,
    val storagePath: String,
    val position: Int,
    val downloadUrl: String?
)

/**
 * Native profile-photo transport for the existing private Backblaze B2 flow.
 * Uploads go through the existing authenticated b2-media Edge Function;
 * photo rows and ordering are managed by owner-scoped database RPCs.
 */
class NativeProfilePhotoRepository(private val context: Context) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun load(session: AuthSession, callback: (Result<List<NativeProfilePhoto>>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val userId = URLEncoder.encode(session.userId, "UTF-8")
                val response = rest(
                    "GET",
                    "/rest/v1/profile_photos?select=id,storage_path,position&user_id=eq.$userId&order=position.asc",
                    session
                )
                val rows = JSONArray(response)
                buildList {
                    for (i in 0 until rows.length()) {
                        val row = rows.optJSONObject(i) ?: continue
                        val photoId = row.optString("id")
                        val storagePath = row.optString("storage_path")
                        if (photoId.isBlank() || !storagePath.startsWith("b2://users/${session.userId}/")) continue
                        val objectKey = storagePath.removePrefix("b2://")
                        val downloadUrl = runCatching { signedDownload(session, objectKey) }.getOrNull()
                        add(NativeProfilePhoto(photoId, storagePath, row.optInt("position"), downloadUrl))
                    }
                }
            }
            mainHandler.post { callback(result) }
        }
    }

    fun upload(session: AuthSession, uri: Uri, callback: (Result<Unit>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val mime = context.contentResolver.getType(uri)?.lowercase()
                    ?: throw IllegalStateException("Choose a JPG, PNG or WebP image.")
                require(mime in setOf("image/jpeg", "image/png", "image/webp")) {
                    "Choose a JPG, PNG or WebP image."
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("The selected photo couldn't be opened.")
                require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) {
                    "Each photo must be no larger than 5 MB."
                }
                val name = (uri.lastPathSegment ?: "profile-photo").substringAfterLast('/')
                    .replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(90)
                val objectKey = uploadBinary(session, bytes, mime, name)
                require(objectKey.startsWith("users/${session.userId}/") &&
                    !objectKey.contains("..") && !objectKey.contains("\\")) {
                    "The storage service returned an invalid photo path."
                }
                rest(
                    "POST",
                    "/rest/v1/rpc/add_my_profile_photo",
                    session,
                    JSONObject().put("p_storage_path", "b2://$objectKey")
                )
                Unit
            }
            mainHandler.post { callback(result) }
        }
    }

    fun setMain(session: AuthSession, photoId: String, callback: (Result<Unit>) -> Unit) {
        executor.execute {
            val result = runCatching {
                rest(
                    "POST",
                    "/rest/v1/rpc/set_my_main_profile_photo",
                    session,
                    JSONObject().put("p_photo_id", photoId)
                )
                Unit
            }
            mainHandler.post { callback(result) }
        }
    }

    fun close() = executor.shutdown()

    private fun uploadBinary(session: AuthSession, bytes: ByteArray, mime: String, fileName: String): String {
        val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/b2-media")
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30_000
            readTimeout = 60_000
            doOutput = true
            setFixedLengthStreamingMode(bytes.size)
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Content-Type", mime)
            setRequestProperty("x-action", "upload-file")
            setRequestProperty("x-file-name", URLEncoder.encode(fileName, "UTF-8"))
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(body).optString("error") }.getOrNull().orEmpty()
                throw IllegalStateException(detail.ifBlank { "Photo upload failed. Please try again." })
            }
            val key = JSONObject(body).optString("objectKey")
            if (key.isBlank()) throw IllegalStateException("Storage did not confirm the uploaded photo.")
            return key
        } finally {
            connection.disconnect()
        }
    }

    private fun signedDownload(session: AuthSession, objectKey: String): String {
        val response = functionJson(
            session,
            JSONObject().put("action", "create-download-url").put("objectKey", objectKey)
        )
        return response.optString("downloadUrl").takeIf { it.startsWith("https://") }
            ?: throw IllegalStateException("Photo access could not be authorized.")
    }

    private fun functionJson(session: AuthSession, body: JSONObject): JSONObject {
        val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/b2-media")
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(response).optString("error") }.getOrNull().orEmpty()
                throw IllegalStateException(message.ifBlank { "Photo access could not be authorized." })
            }
            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun rest(method: String, path: String, session: AuthSession, body: JSONObject? = null): String {
        val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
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
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    val json = JSONObject(response)
                    json.optString("message").ifBlank { json.optString("hint") }.ifBlank { json.optString("details") }
                }.getOrNull().orEmpty()
                throw IllegalStateException(detail.ifBlank { "We couldn't update your profile photos." })
            }
            return response
        } finally {
            connection.disconnect()
        }
    }
}
