package com.beyondthebinary.match.discover

import android.content.Context
import android.util.Base64
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.network.withMatchNetworkTimeout
import com.beyondthebinary.match.security.EncryptedSessionStore
import com.beyondthebinary.match.social.MatchCelebrationData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class DiscoverPerson(
    val id: String,
    val name: String,
    val age: Int,
    val bio: String,
    val city: String,
    val distanceKm: Double?,
    val verified: Boolean,
    val photos: List<String>,
    val viewOnly: Boolean,
    val premium: Boolean
)

data class DiscoverStory(val userId: String, val name: String, val photoUrl: String?)

data class DiscoverSnapshot(
    val people: List<DiscoverPerson>,
    val stories: List<DiscoverStory>,
    val isPremium: Boolean,
    val canRewind: Boolean,
    val hasSuperLike: Boolean,
    val likesCount: Int,
    val eventsCount: Int,
    val distance: Int,
    val minAge: Int,
    val maxAge: Int,
    val preferences: JSONObject
)

class NativeDiscoverRepository(context: Context) {
    private val app = context.applicationContext
    private val sessions = EncryptedSessionStore(app)

    suspend fun load(distanceOverride: Int? = null): DiscoverSnapshot = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            val saved = JSONObject(call(auth.token, "POST", "/rest/v1/rpc/get_my_discover_preferences", null))
            val prefs = saved.optJSONObject("preferences") ?: JSONObject()
            val premium = hasPremium(auth.userId, auth.token)
            val tier = runCatching {
                call(auth.token, "POST", "/rest/v1/rpc/match_plus_active_tier", null).trim().trim('"')
            }.getOrNull().orEmpty()
            val canRewind = premium || tier.isNotBlank() && tier != "null"
            val selectedDistance = distanceOverride ?: prefs.optInt("distance", 50).let { if (it <= 0) 20050 else it }
            val maxDistance = if (selectedDistance == 20050) {
                if (premium) 20050 else 50
            } else selectedDistance.coerceIn(10, 50)

            val minAge = prefs.optInt("minAge", 18).coerceIn(18, 99)
            val maxAge = prefs.optInt("maxAge", if (premium) 99 else 79).coerceIn(minAge, if (premium) 99 else 79)
            val city = prefs.optString("location").takeIf { it.isNotBlank() }
            val showMe = prefs.optString("showMe", "everyone")
            val roles = prefs.optJSONArray("rolePreferences") ?: JSONArray()
            val connectionGoal = prefs.optString("lookingFor").takeIf { it.isNotBlank() } ?: JSONObject.NULL
            val eligibleArgs = JSONObject()
                .put("p_max_distance_km", maxDistance.toDouble())
                .put("p_min_age", minAge)
                .put("p_max_age", maxAge)
                .put("p_city", city ?: JSONObject.NULL)
                .put("p_show_me", showMe)
                .put("p_role_preferences", roles)
                .put("p_verified_only", premium && prefs.optBoolean("verifiedOnly", false))
                .put("p_connection_goal", connectionGoal)
                .put("p_max_results", 100)
                .put("p_dating_lanes", JSONObject.NULL)
            val eligible = JSONArray(call(auth.token, "POST", "/rest/v1/rpc/matchmaking_eligible_candidate_ids_v2", eligibleArgs))
            val eligibleIds = (0 until eligible.length()).mapNotNull { eligible.optJSONObject(it)?.optString("user_id") }.toSet()

            val profilesArgs = JSONObject()
                .put("p_max_distance_km", maxDistance.toDouble())
                .put("p_min_age", minAge)
                .put("p_max_age", maxAge)
                .put("p_city", city ?: JSONObject.NULL)
            val profiles = JSONArray(call(auth.token, "POST", "/rest/v1/rpc/discover_profiles_secure", profilesArgs))
            val likes = JSONArray(call(auth.token, "GET", "/rest/v1/likes?select=liked_id&liker_id=eq.${enc(auth.userId)}"))
            val passes = JSONArray(call(auth.token, "GET", "/rest/v1/profile_passes?select=passed_id&passer_id=eq.${enc(auth.userId)}&created_at=gte.${enc(java.time.Instant.now().minusSeconds(86400).toString())}"))
            val excluded = (0 until likes.length()).mapNotNull { likes.optJSONObject(it)?.optString("liked_id") }.toMutableSet()
            (0 until passes.length()).mapNotNull { passes.optJSONObject(it)?.optString("passed_id") }.forEach(excluded::add)

            val rows = (0 until profiles.length()).mapNotNull { profiles.optJSONObject(it) }
                .filter { eligibleIds.contains(it.optString("id")) && !excluded.contains(it.optString("id")) }
                .take(20)
            val ids = rows.map { it.optString("id") }.filter { it.isNotBlank() }
            val photoRows = if (ids.isEmpty()) JSONArray() else JSONArray(call(
                auth.token, "GET",
                "/rest/v1/profile_photos?select=user_id,storage_path,position&user_id=in.(${ids.joinToString(",")})&order=position.asc"
            ))
            val photosByUser = mutableMapOf<String, MutableList<String>>()
            for (i in 0 until photoRows.length()) {
                val row = photoRows.optJSONObject(i) ?: continue
                val userId = row.optString("user_id")
                val storagePath = row.optString("storage_path")
                if (!ids.contains(userId) || !storagePath.startsWith("b2://users/$userId/")) continue
                val signed = runCatching {
                    JSONObject(call(auth.token, "POST", "/functions/v1/b2-media",
                        JSONObject().put("action", "create-download-url").put("objectKey", storagePath.removePrefix("b2://"))))
                        .optString("downloadUrl")
                }.getOrNull()
                if (!signed.isNullOrBlank() && signed.startsWith("https://")) photosByUser.getOrPut(userId) { mutableListOf() }.add(signed)
            }

            val premiumIds = if (ids.isEmpty()) emptySet() else runCatching {
                val result = JSONArray(call(auth.token, "POST", "/rest/v1/rpc/get_active_premium_member_ids",
                    JSONObject().put("p_user_ids", JSONArray(ids))))
                (0 until result.length()).mapNotNull { result.optJSONObject(it)?.optString("user_id") }.toSet()
            }.getOrDefault(emptySet())

            val people = rows.mapNotNull { row ->
                val id = row.optString("id")
                val photoList = photosByUser[id]?.toList().orEmpty()
                if (photoList.isEmpty()) return@mapNotNull null
                val canInteract = runCatching {
                    call(auth.token, "POST", "/rest/v1/rpc/member_can_interact_with_discover_profile",
                        JSONObject().put("target_user_id", id)).trim().toBoolean()
                }.getOrDefault(false)
                DiscoverPerson(
                    id = id,
                    name = row.optString("display_name").ifBlank { "The Match member" },
                    age = row.optInt("age"),
                    bio = row.optString("bio"),
                    city = row.optString("city"),
                    distanceKm = if (row.isNull("distance_km")) null else row.optDouble("distance_km"),
                    verified = row.optBoolean("is_verified") || row.optString("verification_level") in listOf("basic", "enhanced"),
                    photos = photoList,
                    viewOnly = !canInteract,
                    premium = premiumIds.contains(id)
                )
            }

            val inventory = JSONArray(call(auth.token, "GET",
                "/rest/v1/coin_store_inventory?select=item_code,quantity&user_id=eq.${enc(auth.userId)}&item_code=in.(super_like_1,super_like_5)&quantity=gt.0"))
            val hasInventory = inventory.length() > 0
            val hasSuperLike = hasInventory || premium
            val likesCount = runCatching {
                count(auth.token, "/rest/v1/likes?select=id&liked_id=eq.${enc(auth.userId)}")
            }.getOrDefault(0)
            val eventsCount = runCatching {
                count(auth.token, "/rest/v1/match_events?select=id&status=eq.published&ends_at=gte.${enc(java.time.Instant.now().toString())}")
            }.getOrDefault(0)
            val stories = loadStories(auth.token)
            DiscoverSnapshot(people, stories, premium, canRewind, hasSuperLike, likesCount, eventsCount,
                selectedDistance, minAge, maxAge, prefs)
        }
    }

    suspend fun saveDistance(distance: Int, preferences: JSONObject) = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            val updated = JSONObject(preferences.toString()).put("distance", distance)
            call(auth.token, "POST", "/rest/v1/rpc/save_my_discover_preferences",
                JSONObject().put("p_preferences", updated).put("p_show_online", true))
        }
    }

    suspend fun pass(person: DiscoverPerson) = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            val allowed = call(auth.token, "POST", "/rest/v1/rpc/member_can_interact_with_discover_profile",
                JSONObject().put("target_user_id", person.id)).trim().toBoolean()
            if (!allowed) throw IllegalStateException("This profile is view-only or is no longer eligible.")
            call(auth.token, "POST", "/rest/v1/profile_passes?on_conflict=passer_id,passed_id",
                JSONObject().put("passer_id", auth.userId).put("passed_id", person.id), "resolution=merge-duplicates,return=minimal")
        }
    }

    suspend fun like(person: DiscoverPerson): Boolean = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            val allowed = call(auth.token, "POST", "/rest/v1/rpc/member_can_interact_with_discover_profile",
                JSONObject().put("target_user_id", person.id)).trim().toBoolean()
            if (!allowed) throw IllegalStateException("This profile is view-only or is no longer eligible.")
            call(auth.token, "POST", "/rest/v1/likes",
                JSONObject().put("liker_id", auth.userId).put("liked_id", person.id), "return=minimal")
            runCatching {
                call(auth.token, "POST", "/rest/v1/rpc/check_mutual_like", JSONObject().put("p_other_user_id", person.id)).trim().toBoolean()
            }.getOrDefault(false)
        }
    }

    suspend fun superLike(person: DiscoverPerson): Boolean = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            val nonce = "discover-super-like:${auth.userId}:${person.id}:${UUID.randomUUID()}".take(120)
            val result = JSONObject(call(auth.token, "POST", "/rest/v1/rpc/send_super_like",
                JSONObject().put("p_target_user_id", person.id).put("p_idempotency_key", nonce)))
            result.optBoolean("matched")
        }
    }

    suspend fun rewind(): String = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            JSONObject(call(auth.token, "POST", "/rest/v1/rpc/rewind_my_last_swipe", null)).optString("action")
        }
    }

    suspend fun matchCelebration(person: DiscoverPerson): MatchCelebrationData = withContext(Dispatchers.IO) {
        val a = auth()
        val ownProfile = JSONArray(call(a.token, "GET", "/rest/v1/profiles?select=display_name&id=eq." + enc(a.userId) + "&limit=1")).optJSONObject(0)
        val ownPhotoPath = JSONArray(call(a.token, "GET", "/rest/v1/profile_photos?select=storage_path&user_id=eq." + enc(a.userId) + "&order=position.asc&limit=1"))
            .optJSONObject(0)?.optString("storage_path")
        val ownPhoto = ownPhotoPath?.let { path ->
            runCatching {
                JSONObject(call(a.token, "POST", "/functions/v1/b2-media",
                    JSONObject().put("action", "create-download-url").put("objectKey", path.removePrefix("b2://"))))
                    .optString("downloadUrl").takeIf { it.startsWith("https://") }
            }.getOrNull()
        }
        MatchCelebrationData(person.id, ownProfile?.optString("display_name") ?: "You", ownPhoto,
            person.name, person.photos.firstOrNull())
    }

    private fun loadStories(token: String): List<DiscoverStory> {
        val stories = JSONArray(call(token, "GET", "/rest/v1/stories?select=user_id,created_at,expires_at&expires_at=gt.${enc(java.time.Instant.now().toString())}&order=created_at.desc&limit=60"))
        val userIds = (0 until stories.length()).mapNotNull { stories.optJSONObject(it)?.optString("user_id") }.distinct().take(30)
        if (userIds.isEmpty()) return emptyList()
        val profiles = JSONArray(call(token, "GET", "/rest/v1/profiles?select=id,display_name&id=in.(${userIds.joinToString(",")})"))
        val names = (0 until profiles.length()).mapNotNull { profiles.optJSONObject(it) }.associate { it.optString("id") to it.optString("display_name").ifBlank { "Member" } }
        val photos = JSONArray(call(token, "GET", "/rest/v1/profile_photos?select=user_id,storage_path&position=eq.0&user_id=in.(${userIds.joinToString(",")})"))
        val avatarPaths = (0 until photos.length()).mapNotNull { photos.optJSONObject(it) }.associate { it.optString("user_id") to it.optString("storage_path") }
        return userIds.map { id ->
            val url = avatarPaths[id]?.let { path ->
                runCatching { JSONObject(call(token, "POST", "/functions/v1/b2-media",
                    JSONObject().put("action", "create-download-url").put("objectKey", path.removePrefix("b2://")))).optString("downloadUrl") }.getOrNull()
            }
            DiscoverStory(id, names[id] ?: "Member", url)
        }
    }

    private data class Auth(val userId: String, val token: String)
    private fun auth(): Auth {
        if (!SupabaseConfiguration.isConfigured) throw IllegalStateException("Discover is not configured.")
        val saved = sessions.load() ?: throw IllegalStateException("Your sign-in session is missing. Please sign in again.")
        val token = JSONObject(saved).optString("access_token")
        val parts = token.split(".")
        if (parts.size < 2) throw IllegalStateException("Your sign-in session is invalid. Please sign in again.")
        val payload = JSONObject(String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8))
        val userId = payload.optString("sub")
        if (userId.isBlank()) throw IllegalStateException("Your account could not be identified.")
        return Auth(userId, token)
    }

    private fun hasPremium(userId: String, token: String): Boolean {
        val rows = JSONArray(call(token, "GET", "/rest/v1/premium_memberships?select=premium_until&user_id=eq.${enc(userId)}&limit=1"))
        val expiry = rows.optJSONObject(0)?.optString("premium_until").orEmpty()
        val legacy = runCatching { java.time.Instant.parse(expiry).isAfter(java.time.Instant.now()) }.getOrDefault(false)
        if (legacy) return true
        val tier = runCatching { call(token, "POST", "/rest/v1/rpc/match_plus_active_tier", null).trim().trim('"') }.getOrNull()
        return tier == "quarterly" || tier == "annual"
    }

    private fun count(token: String, path: String): Int {
        var range = ""
        call(token, "GET", path, null, "count=exact", onHeaders = { range = it })
        return range.substringAfterLast('/').toIntOrNull() ?: 0
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun call(
        token: String,
        method: String,
        path: String,
        body: JSONObject? = null,
        prefer: String? = null,
        onHeaders: ((String) -> Unit)? = null
    ): String {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(SupabaseConfiguration.url.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                if (prefer != null) setRequestProperty("Prefer", prefer)
            }
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            onHeaders?.invoke(connection.getHeaderField("Content-Range").orEmpty())
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(response).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(message.ifBlank { "Discover request failed (HTTP $code)." })
            }
            return response
        } finally {
            connection?.disconnect()
        }
    }
}
