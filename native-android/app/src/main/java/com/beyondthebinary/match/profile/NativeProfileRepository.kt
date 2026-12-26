package com.beyondthebinary.match.profile

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import com.beyondthebinary.match.auth.AuthSession
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

data class MemberProfile(
    val id: String,
    val displayName: String,
    val age: Int?,
    val genderIdentity: String,
    val interestedIn: String,
    val pronouns: String,
    val city: String,
    val bio: String
)

data class MemberProfilePhoto(
    val id: String,
    val storagePath: String,
    val position: Int,
    val downloadUrl: String
)

data class ProfileSnapshot(
    val profile: MemberProfile,
    val photos: List<MemberProfilePhoto>,
    val serverDetailsComplete: Boolean
) {
    val hasRequiredPhotos: Boolean
        get() = photos.size >= 2 && photos.any { it.position == 0 }

    val isComplete: Boolean
        get() = serverDetailsComplete && hasRequiredPhotos
}

data class ProfileInput(
    val displayName: String,
    val age: Int,
    val city: String,
    val bio: String,
    val pronouns: String
) {
    fun validationError(): String? {
        val name = displayName.trim()
        val location = city.trim()
        val description = bio.trim()
        if (name.length !in 2..60 || name.equals("member", true) || name.equals("unknown", true) ||
            name.equals("not listed", true) || name.none { it.isLetter() }
        ) return "Enter a display name that people can recognise."
        if (age !in 18..120) return "The Match is for adults aged 18 and above."
        if (location.isBlank() || location.length > 100 || location.equals("not listed", true)) {
            return "Enter the city where you are based."
        }
        if (description.isBlank() || description.length > 500 ||
            description.equals("not listed", true) ||
            description.equals("no description added yet.", true)
        ) return "Add a short profile bio (up to 500 characters)."
        if (PHONE_NUMBER_PATTERN.containsMatchIn(description)) {
            return "Please don't include a phone number in your public profile bio."
        }
        if (pronouns.trim().length > 40) return "Keep pronouns under 40 characters."
        return null
    }

    private companion object {
        val PHONE_NUMBER_PATTERN = Regex("""(?<!\\w)\\+?\\d[\\d\\s().-]{6,}\\d(?!\\w)""")
    }
}

class NativeProfileRepository(private val contentResolver: ContentResolver) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun load(session: AuthSession, callback: (Result<ProfileSnapshot>) -> Unit) {
        runAsync(callback) {
            loadBlocking(session)
        }
    }

    fun save(session: AuthSession, input: ProfileInput, callback: (Result<ProfileSnapshot>) -> Unit) {
        runAsync(callback) {
            val body = JSONObject()
                .put("display_name", input.displayName.trim())
                .put("age", input.age)
                .put("city", input.city.trim())
                .put("bio", input.bio.trim())
                .put("pronouns", input.pronouns.trim())
                .put("updated_at", java.time.Instant.now().toString())
            request(
                method = "PATCH",
                path = "/rest/v1/profiles?id=eq.${session.userId}",
                session = session,
                body = body,
                prefer = "return=minimal"
            )
            loadBlocking(session)
        }
    }

    fun uploadPhoto(session: AuthSession, uri: Uri, callback: (Result<ProfileSnapshot>) -> Unit) {
        runAsync(callback) {
            val existing = loadBlocking(session)
            if (existing.photos.size >= 7) {
                throw IllegalStateException("You can add up to seven profile photos.")
            }

            val mimeType = contentResolver.getType(uri)?.lowercase()
                ?: throw IllegalStateException("Choose a JPG, PNG or WebP image.")
            val normalizedMime = if (mimeType == "image/jpg") "image/jpeg" else mimeType
            if (normalizedMime !in ALLOWED_IMAGE_TYPES) {
                throw IllegalStateException("Only JPG, PNG and WebP profile photos are supported.")
            }

            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("The selected photo could not be opened.")
            if (bytes.isEmpty() || bytes.size > MAX_PHOTO_BYTES) {
                throw IllegalStateException("Choose a photo smaller than 5 MB.")
            }

            val filename = queryDisplayName(uri) ?: "profile-photo"
            val encodedName = URLEncoder.encode(filename, "UTF-8").replace("+", "%20")
            val uploadResponse = requestRaw(
                method = "POST",
                path = "/functions/v1/b2-media",
                session = session,
                bytes = bytes,
                contentType = normalizedMime,
                headers = mapOf("x-action" to "upload-file", "x-file-name" to encodedName)
            )
            val objectKey = JSONObject(uploadResponse).optString("objectKey")
            if (objectKey.isBlank() || !objectKey.startsWith("users/${session.userId}/")) {
                throw IllegalStateException("The media service returned an invalid upload reference.")
            }

            try {
                request(
                    method = "POST",
                    path = "/rest/v1/rpc/add_my_profile_photo",
                    session = session,
                    body = JSONObject().put("p_storage_path", "b2://$objectKey")
                )
            } catch (saveError: Exception) {
                runCatching {
                    request(
                        method = "POST",
                        path = "/functions/v1/b2-media",
                        session = session,
                        body = JSONObject().put("action", "delete-upload").put("objectKey", objectKey)
                    )
                }
                throw saveError
            }

            loadBlocking(session)
        }
    }

    fun setMainPhoto(
        session: AuthSession,
        photoId: String,
        callback: (Result<ProfileSnapshot>) -> Unit
    ) {
        runAsync(callback) {
            request(
                method = "POST",
                path = "/rest/v1/rpc/set_my_main_profile_photo",
                session = session,
                body = JSONObject().put("p_photo_id", photoId)
            )
            loadBlocking(session)
        }
    }

    fun deletePhoto(
        session: AuthSession,
        photoId: String,
        callback: (Result<ProfileSnapshot>) -> Unit
    ) {
        runAsync(callback) {
            val response = request(
                method = "POST",
                path = "/rest/v1/rpc/delete_my_profile_photo",
                session = session,
                body = JSONObject().put("p_photo_id", photoId)
            )
            val storagePath = runCatching { JSONTokener(response).nextValue() as? String }
                .getOrNull()
                ?: throw IllegalStateException("The photo record could not be removed safely.")
            if (!storagePath.startsWith("b2://users/${session.userId}/")) {
                throw IllegalStateException("The photo reference was unexpected. Its storage file was left untouched.")
            }
            val objectKey = storagePath.removePrefix("b2://")
            val cleanup = runCatching {
                request(
                    method = "POST",
                    path = "/functions/v1/b2-media",
                    session = session,
                    body = JSONObject().put("action", "delete-upload").put("objectKey", objectKey)
                )
            }
            val snapshot = loadBlocking(session)
            if (cleanup.isFailure) {
                throw IllegalStateException("The photo was removed from your profile, but its private storage file needs cleanup.")
            }
            snapshot
        }
    }

    fun close() {
        executor.shutdown()
    }

    private fun loadBlocking(session: AuthSession): ProfileSnapshot {
        val profileJson = JSONArray(
            request(
                method = "GET",
                path = "/rest/v1/profiles?select=id,display_name,age,gender_identity,interested_in,pronouns,city,bio&id=eq.${session.userId}&limit=1",
                session = session
            )
        ).optJSONObject(0) ?: throw IllegalStateException("Your member profile could not be found.")

        val profile = MemberProfile(
            id = profileJson.optString("id"),
            displayName = profileJson.optString("display_name"),
            age = profileJson.optInt("age").takeIf { it > 0 },
            genderIdentity = profileJson.optString("gender_identity"),
            interestedIn = profileJson.optString("interested_in"),
            pronouns = profileJson.optString("pronouns"),
            city = profileJson.optString("city"),
            bio = profileJson.optString("bio")
        )

        val rows = JSONArray(
            request(
                method = "GET",
                path = "/rest/v1/profile_photos?select=id,storage_path,position&user_id=eq.${session.userId}&order=position.asc,id.asc",
                session = session
            )
        )
        val photos = buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val storagePath = row.optString("storage_path")
                val id = row.optString("id")
                if (id.isBlank() || storagePath.isBlank()) continue
                add(
                    MemberProfilePhoto(
                        id = id,
                        storagePath = storagePath,
                        position = row.optInt("position"),
                        downloadUrl = resolvePhotoUrl(session, storagePath)
                    )
                )
            }
        }

        val completeResponse = request(
            method = "POST",
            path = "/rest/v1/rpc/is_match_profile_complete",
            session = session,
            body = JSONObject().put("target_user_id", session.userId)
        )
        val detailsComplete = completeResponse.trim().equals("true", ignoreCase = true)
        return ProfileSnapshot(profile, photos, detailsComplete)
    }

    private fun resolvePhotoUrl(session: AuthSession, storagePath: String): String {
        if (storagePath.startsWith("b2://")) {
            val objectKey = storagePath.removePrefix("b2://")
            val response = request(
                method = "POST",
                path = "/functions/v1/b2-media",
                session = session,
                body = JSONObject().put("action", "create-download-url").put("objectKey", objectKey)
            )
            return JSONObject(response).optString("downloadUrl")
                .takeIf { it.startsWith("https://") }
                ?: throw IllegalStateException("A profile photo could not be loaded.")
        }

        val encodedPath = storagePath.split("/").joinToString("/") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        val response = request(
            method = "POST",
            path = "/storage/v1/object/sign/profile-photos/$encodedPath",
            session = session,
            body = JSONObject().put("expiresIn", 120)
        )
        val signedPath = JSONObject(response).optString("signedURL")
        if (signedPath.isBlank()) throw IllegalStateException("A profile photo could not be loaded.")
        return if (signedPath.startsWith("https://")) signedPath
        else BuildConfig.SUPABASE_URL.trimEnd('/') + signedPath
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun request(
        method: String,
        path: String,
        session: AuthSession,
        body: JSONObject? = null,
        prefer: String? = null
    ): String = requestRaw(
        method = method,
        path = path,
        session = session,
        bytes = body?.toString()?.toByteArray(Charsets.UTF_8),
        contentType = if (body == null) null else "application/json; charset=utf-8",
        headers = emptyMap(),
        prefer = prefer
    )

    private fun requestRaw(
        method: String,
        path: String,
        session: AuthSession,
        bytes: ByteArray? = null,
        contentType: String? = null,
        headers: Map<String, String> = emptyMap(),
        prefer: String? = null
    ): String {
        val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path)
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 25_000
            readTimeout = 25_000
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            if (bytes != null) {
                doOutput = true
                if (contentType != null) setRequestProperty("Content-Type", contentType)
                setFixedLengthStreamingMode(bytes.size)
            }
            if (prefer != null) setRequestProperty("Prefer", prefer)
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        try {
            if (bytes != null) connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(response).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                throw IllegalStateException(message ?: "The profile request could not be completed. Please try again.")
            }
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun <T> runAsync(callback: (Result<T>) -> Unit, block: () -> T) {
        executor.execute {
            val result = runCatching(block)
            mainHandler.post { callback(result) }
        }
    }

    private companion object {
        const val MAX_PHOTO_BYTES = 5 * 1024 * 1024
        val ALLOWED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp")
    }
}
