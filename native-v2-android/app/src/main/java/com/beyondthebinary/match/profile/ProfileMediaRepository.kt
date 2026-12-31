package com.beyondthebinary.match.profile

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.network.withMatchNetworkTimeout
import com.beyondthebinary.match.security.EncryptedSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ProfilePhotoItem(
    val id: String,
    val storagePath: String,
    val position: Int,
    val downloadUrl: String
)

data class FaceVerificationStatus(
    val state: String,
    val message: String = ""
)

class ProfileMediaRepository(context: Context) {
    private val app = context.applicationContext
    private val sessions = EncryptedSessionStore(app)

    suspend fun loadPhotos(): List<ProfilePhotoItem> = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = authContext()
            val rows = JSONArray(request(
                auth.token,
                "GET",
                "/rest/v1/profile_photos?select=id,storage_path,position&user_id=eq." + enc(auth.userId) + "&order=position.asc,id.asc"
            ))
            val result = ArrayList<ProfilePhotoItem>()
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("id")
                val path = row.optString("storage_path")
                if (id.isBlank() || !path.startsWith("b2://users/" + auth.userId + "/")) continue
                val key = path.removePrefix("b2://")
                val signed = request(
                    auth.token,
                    "POST",
                    "/functions/v1/b2-media",
                    JSONObject().put("action", "create-download-url").put("objectKey", key).toString()
                )
                val url = JSONObject(signed).optString("downloadUrl")
                if (url.startsWith("https://")) result.add(ProfilePhotoItem(id, path, row.optInt("position"), url))
            }
            result
        }
    }

    suspend fun addPhoto(uri: Uri) = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = authContext()
            val mime = app.contentResolver.getType(uri)?.lowercase()
                ?: throw IllegalArgumentException("Choose a JPG, PNG or WebP image.")
            require(mime in setOf("image/jpeg", "image/png", "image/webp")) { "Use JPG, PNG or WebP only." }
            val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("The selected photo couldn't be opened.")
            require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) { "Each photo must be 5 MB or smaller." }
            val name = (uri.lastPathSegment ?: "profile-photo").substringAfterLast('/')
                .replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(90).ifBlank { "profile-photo" }
            val upload = binaryUpload(
                auth.token,
                "/functions/v1/b2-media",
                mapOf(
                    "x-action" to "upload-file",
                    "x-file-name" to URLEncoder.encode(name, "UTF-8")
                ),
                mime,
                bytes
            )
            val key = JSONObject(upload).optString("objectKey")
            require(key.startsWith("users/" + auth.userId + "/") && !key.contains("..") && !key.contains("\\")) {
                "The photo service returned an invalid upload reference."
            }
            try {
                request(
                    auth.token,
                    "POST",
                    "/rest/v1/rpc/add_my_profile_photo",
                    JSONObject().put("p_storage_path", "b2://" + key).toString()
                )
            } catch (error: Exception) {
                runCatching {
                    request(
                        auth.token, "POST", "/functions/v1/b2-media",
                        JSONObject().put("action", "delete-upload").put("objectKey", key).toString()
                    )
                }
                throw error
            }
        }
    }

    suspend fun makeMain(photoId: String) = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = authContext()
            request(
                auth.token,
                "POST",
                "/rest/v1/rpc/set_my_main_profile_photo",
                JSONObject().put("p_photo_id", photoId).toString()
            )
        }
    }

    // The website's owner-scoped RPC promotes one photo to position zero while
    // preserving the relative order of the others. Applying this from the
    // requested last item to first item yields any requested final ordering
    // without introducing a new database function or changing schema/RLS.
    suspend fun reorderPhotos(orderedPhotos: List<ProfilePhotoItem>) {
        require(orderedPhotos.size in 2..7) { "A profile must keep between two and seven photos." }
        require(orderedPhotos.map { it.id }.distinct().size == orderedPhotos.size) {
            "The photo order contains a duplicate."
        }
        for (photo in orderedPhotos.asReversed()) {
            makeMain(photo.id)
        }
    }

    suspend fun deletePhoto(photo: ProfilePhotoItem) = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = authContext()
            val returned = request(
                auth.token,
                "POST",
                "/rest/v1/rpc/delete_my_profile_photo",
                JSONObject().put("p_photo_id", photo.id).toString()
            ).trim().trim('"')
            if (returned != photo.storagePath) {
                throw IllegalStateException("The photo record changed unexpectedly. The storage file was left untouched.")
            }
            val key = photo.storagePath.removePrefix("b2://")
            val cleanup = request(
                auth.token,
                "POST",
                "/functions/v1/b2-media",
                JSONObject().put("action", "delete-upload").put("objectKey", key).toString()
            )
            if (!JSONObject(cleanup).optBoolean("deleted")) {
                throw IllegalStateException("The photo was removed from your profile, but its private file could not be cleaned up.")
            }
        }
    }

    suspend fun loadVerificationStatus(): FaceVerificationStatus = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = authContext()
            val profileRows = JSONArray(request(
                auth.token, "GET",
                "/rest/v1/profiles?select=is_verified,verification_level&id=eq." + enc(auth.userId) + "&limit=1"
            ))
            val profile = profileRows.optJSONObject(0) ?: JSONObject()
            val level = profile.optString("verification_level", "none")
            val verified = profile.optBoolean("is_verified") || level == "basic" || level == "enhanced"
            if (verified) return@withContext FaceVerificationStatus("approved", "Your profile has been verified by The Match team.")
            val requests = JSONArray(request(
                auth.token, "GET",
                "/rest/v1/verification_requests?select=*&user_id=eq." +
                    enc(auth.userId) + "&order=created_at.desc&limit=1"
            ))
            val latest = requests.optJSONObject(0) ?: return@withContext FaceVerificationStatus("not_submitted", "You have not submitted a face scan yet.")
            when (latest.optString("status").lowercase()) {
                "approved" -> FaceVerificationStatus("approved", "Your profile has been verified by The Match team.")
                "pending" -> FaceVerificationStatus("pending", "Your face scan has been submitted and is under review.")
                "rejected" -> {
                    val reason = listOf("reviewer_note", "rejection_reason", "admin_note", "review_note")
                        .firstNotNullOfOrNull { key -> latest.optString(key).takeIf { it.isNotBlank() && it != "null" } }
                    FaceVerificationStatus("rejected", if (reason.isNullOrBlank()) "Your previous scan was not approved. You can submit a new scan." else "Reason: " + reason)
                }
                else -> FaceVerificationStatus("not_submitted", "You have not submitted a face scan yet.")
            }
        }
    }

    suspend fun submitVerification(jpeg: ByteArray) = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = authContext()
            require(jpeg.isNotEmpty() && jpeg.size <= 5 * 1024 * 1024) {
                "The captured scan must be a JPEG of 5 MB or smaller. Please retake it."
            }
            val existing = JSONArray(request(
                auth.token, "GET",
                "/rest/v1/verification_requests?select=id&user_id=eq." + enc(auth.userId) + "&status=eq.pending&limit=1"
            ))
            if (existing.length() > 0) throw IllegalStateException("Your request is already pending review.")
            val uploaded = binaryUpload(
                auth.token,
                "/functions/v1/b2-media-upload",
                mapOf(
                    "x-category" to "verification_selfies",
                    "x-action" to "upload-binary",
                    "x-file-name" to "verification-selfie.jpg"
                ),
                "image/jpeg",
                jpeg
            )
            val storagePath = JSONObject(uploaded).optString("storagePath")
            require(storagePath.startsWith("b2://users/" + auth.userId + "/verification_selfies/")) {
                "The verification service returned an invalid upload reference."
            }
            try {
                request(
                    auth.token,
                    "POST",
                    "/rest/v1/verification_requests",
                    JSONObject()
                        .put("user_id", auth.userId)
                        .put("selfie_path", storagePath)
                        .put("status", "pending")
                        .toString(),
                    "return=minimal"
                )
            } catch (error: Exception) {
                runCatching {
                    request(
                        auth.token,
                        "POST",
                        "/functions/v1/b2-media-upload",
                        JSONObject().put("objectKey", storagePath.removePrefix("b2://")).toString(),
                        extraHeaders = mapOf("x-category" to "verification_selfies", "x-action" to "delete-upload")
                    )
                }
                throw error
            }
        }
    }

    private data class Auth(val userId: String, val token: String)

    private fun authContext(): Auth {
        if (!SupabaseConfiguration.isConfigured) throw IllegalStateException("The secure media service is not configured.")
        val saved = sessions.load() ?: throw IllegalStateException("Your secure sign-in session is missing. Please sign in again.")
        val token = JSONObject(saved).optString("access_token")
        val parts = token.split(".")
        if (parts.size < 2) throw IllegalStateException("Your sign-in session is invalid. Please sign in again.")
        val normalized = parts[1].replace('-', '+').replace('_', '/')
        val payload = JSONObject(String(Base64.decode(normalized, Base64.DEFAULT), Charsets.UTF_8))
        val userId = payload.optString("sub")
        if (userId.isBlank()) throw IllegalStateException("Your account could not be identified. Please sign in again.")
        return Auth(userId, token)
    }

    private fun binaryUpload(
        token: String,
        path: String,
        headers: Map<String, String>,
        mime: String,
        bytes: ByteArray
    ): String {
        val connection = (URL(SupabaseConfiguration.url.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setFixedLengthStreamingMode(bytes.size)
            setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Content-Type", mime)
            setRequestProperty("Accept", "application/json")
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(body).optString("error") }.getOrNull().orEmpty()
                throw IllegalStateException(message.ifBlank { "Secure upload failed (HTTP " + status + ")." })
            }
            return body
        } finally { connection.disconnect() }
    }

    private fun request(
        token: String,
        method: String,
        path: String,
        body: String? = null,
        prefer: String? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ): String {
        val connection = (URL(SupabaseConfiguration.url.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Accept", "application/json")
            extraHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (prefer != null) setRequestProperty("Prefer", prefer)
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val json = runCatching { JSONObject(response) }.getOrElse { JSONObject() }
                val message = json.optString("message").ifBlank {
                    json.optString("error").ifBlank { json.optString("details").ifBlank { "Request failed (HTTP " + status + ")." } }
                }
                throw IllegalStateException(message.take(220))
            }
            return response
        } finally { connection.disconnect() }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
