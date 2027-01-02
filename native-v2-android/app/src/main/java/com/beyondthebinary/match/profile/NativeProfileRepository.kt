package com.beyondthebinary.match.profile

import android.content.Context
import android.util.Base64
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.network.withMatchNetworkTimeout
import com.beyondthebinary.match.security.EncryptedSessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class MatchProfileData(
    val userId: String = "",
    val displayName: String = "",
    val age: String = "",
    val genderIdentity: String = "",
    val interestedIn: String = "",
    val pronouns: String = "",
    val city: String = "",
    val bio: String = "",
    val interests: List<String> = emptyList(),
    val smoking: String = "Prefer not to say",
    val drinking: String = "Prefer not to say",
    val activityLevel: String = "Prefer not to say",
    val pets: String = "Prefer not to say",
    val children: String = "Prefer not to say",
    val shareInterests: Boolean = false,
    val shareLifestyle: Boolean = false,
    val relationshipIntention: String = "Still figuring it out",
    val communicationStyle: String = "Prefer not to say",
    val languages: String = "",
    val educationLevel: String = "Prefer not to say",
    val occupation: String = "",
    val favoriteMusic: String = "",
    val favoriteMovies: String = "",
    val favoriteFood: String = "",
    val shareProfileExtras: Boolean = false,
    val partnerSmoking: String = "any",
    val partnerDrinking: String = "any",
    val partnerActivity: String = "any",
    val partnerPets: String = "any",
    val partnerChildren: String = "any",
    val partnerIntention: String = "any",
    val partnerPreferenceModesJson: String = "{}",
    val isVerified: Boolean = false
)

class NativeProfileRepository(context: Context) {
    private val sessions = EncryptedSessionStore(context.applicationContext)

    suspend fun load(): MatchProfileData {
        val auth = authContext()
        val profilePath = "/rest/v1/profiles?select=id,display_name,age,gender_identity,interested_in,pronouns,city,bio,is_verified,verification_level&id=eq." + encode(auth.userId) + "&limit=1"
        val detailsPath = "/rest/v1/member_dating_details?select=interests,smoking,drinking,activity_level,pets,children,share_interests,share_lifestyle,relationship_intention,communication_style,languages,education_level,occupation,favorite_music,favorite_movies,favorite_food,share_profile_extras,partner_preferences,partner_preference_modes&user_id=eq." + encode(auth.userId) + "&limit=1"
        val profileRows = send(auth.accessToken, "GET", profilePath) as JSONArray
        val detailsRows = send(auth.accessToken, "GET", detailsPath) as JSONArray
        val p = profileRows.optJSONObject(0) ?: JSONObject()
        val d = detailsRows.optJSONObject(0) ?: JSONObject()
        val partner = d.optJSONObject("partner_preferences") ?: JSONObject()
        val interests = d.optJSONArray("interests")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it).takeIf { value -> value.isNotBlank() } }
        } ?: emptyList()
        return MatchProfileData(
            userId = auth.userId,
            displayName = p.optString("display_name"),
            age = if (p.has("age") && !p.isNull("age")) p.optInt("age").toString() else "",
            genderIdentity = p.optString("gender_identity"),
            interestedIn = p.optString("interested_in"),
            pronouns = p.optString("pronouns"),
            city = p.optString("city"),
            bio = p.optString("bio"),
            isVerified = p.optBoolean("is_verified") || p.optString("verification_level") in listOf("basic", "enhanced"),
            interests = interests,
            smoking = d.optString("smoking", "Prefer not to say"),
            drinking = d.optString("drinking", "Prefer not to say"),
            activityLevel = d.optString("activity_level", "Prefer not to say"),
            pets = d.optString("pets", "Prefer not to say"),
            children = d.optString("children", "Prefer not to say"),
            shareInterests = d.optBoolean("share_interests", false),
            shareLifestyle = d.optBoolean("share_lifestyle", false),
            relationshipIntention = d.optString("relationship_intention", "Still figuring it out"),
            communicationStyle = d.optString("communication_style", "Prefer not to say"),
            languages = d.optJSONArray("languages")?.let { a -> (0 until a.length()).joinToString(", ") { a.optString(it) } } ?: "",
            educationLevel = d.optString("education_level", "Prefer not to say"),
            occupation = d.optString("occupation"),
            favoriteMusic = d.optString("favorite_music"),
            favoriteMovies = d.optString("favorite_movies"),
            favoriteFood = d.optString("favorite_food"),
            shareProfileExtras = d.optBoolean("share_profile_extras", false),
            partnerSmoking = partner.optString("smoking", "any"),
            partnerDrinking = partner.optString("drinking", "any"),
            partnerActivity = partner.optString("activity_level", "any"),
            partnerPets = partner.optString("pets", "any"),
            partnerChildren = partner.optString("children", "any"),
            partnerIntention = partner.optString("relationship_intention", "any"),
            partnerPreferenceModesJson = d.optJSONObject("partner_preference_modes")?.toString() ?: "{}"
        )
    }

    suspend fun save(profile: MatchProfileData) {
        val auth = authContext()
        if (profile.userId.isNotBlank() && profile.userId != auth.userId) throw IllegalStateException("The signed-in account changed. Reload your profile and try again.")
        val displayName = profile.displayName.trim()
        if (displayName.isBlank() || displayName.none { it.isLetter() }) throw IllegalArgumentException("Enter a display name containing at least one letter.")
        val age = profile.age.toIntOrNull()
        if (age == null || age !in 18..120) throw IllegalArgumentException("The Match is for adults aged 18 and above.")
        if (profile.genderIdentity.isBlank() || profile.interestedIn.isBlank()) throw IllegalArgumentException("Your registration identity details could not be loaded. Please sign in again.")
        if (profile.city.isBlank()) throw IllegalArgumentException("Please enter your city.")
        if (profile.bio.isBlank()) throw IllegalArgumentException("Please tell members a little about yourself.")
        if (profile.bio.length > 1000) throw IllegalArgumentException("Your bio must be 1,000 characters or fewer.")
        if (Regex("""(?:\+?\d[\d\s().-]{7,}\d)""").containsMatchIn(profile.bio)) throw IllegalArgumentException("For your safety, phone numbers are not allowed in profile details.")
        if (profile.interests.size > 10) throw IllegalArgumentException("Choose no more than 10 interests.")
        val languages = profile.languages.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (languages.size > 8) throw IllegalArgumentException("Choose no more than 8 languages.")

        val profileBody = JSONObject()
            .put("id", auth.userId)
            .put("display_name", displayName)
            .put("age", age)
            .put("gender_identity", profile.genderIdentity)
            .put("interested_in", profile.interestedIn)
            .put("pronouns", if (profile.pronouns.isBlank()) JSONObject.NULL else profile.pronouns)
            .put("city", profile.city.trim())
            .put("bio", profile.bio.trim())
        send(auth.accessToken, "POST", "/rest/v1/profiles?on_conflict=id", profileBody, "resolution=merge-duplicates,return=minimal")

        val interests = JSONArray()
        profile.interests.distinct().forEach { interests.put(it) }
        val partner = JSONObject()
            .put("smoking", profile.partnerSmoking)
            .put("drinking", profile.partnerDrinking)
            .put("activity_level", profile.partnerActivity)
            .put("pets", profile.partnerPets)
            .put("children", profile.partnerChildren)
            .put("relationship_intention", profile.partnerIntention)
        val languagesArray = JSONArray()
        languages.forEach { languagesArray.put(it) }
        val modes = runCatching { JSONObject(profile.partnerPreferenceModesJson) }.getOrElse { JSONObject() }
        val detailsBody = JSONObject()
            .put("user_id", auth.userId)
            .put("interests", interests)
            .put("smoking", profile.smoking)
            .put("drinking", profile.drinking)
            .put("activity_level", profile.activityLevel)
            .put("pets", profile.pets)
            .put("children", profile.children)
            .put("share_interests", profile.shareInterests)
            .put("share_lifestyle", profile.shareLifestyle)
            .put("relationship_intention", profile.relationshipIntention)
            .put("communication_style", profile.communicationStyle)
            .put("languages", languagesArray)
            .put("education_level", profile.educationLevel)
            .put("occupation", profile.occupation.trim())
            .put("favorite_music", profile.favoriteMusic.trim())
            .put("favorite_movies", profile.favoriteMovies.trim())
            .put("favorite_food", profile.favoriteFood.trim())
            .put("share_profile_extras", profile.shareProfileExtras)
            .put("partner_preferences", partner)
            .put("partner_preference_modes", modes)
        send(auth.accessToken, "POST", "/rest/v1/member_dating_details?on_conflict=user_id", detailsBody, "resolution=merge-duplicates,return=minimal")
    }

    private data class AuthContext(val userId: String, val accessToken: String)

    private suspend fun authContext(): AuthContext = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            if (!SupabaseConfiguration.isConfigured) throw IllegalStateException("The profile service is not configured. Please try again later.")
            val serialized = sessions.load() ?: throw IllegalStateException("Your secure sign-in session is missing. Please sign in again.")
            val token = JSONObject(serialized).optString("access_token")
            if (token.isBlank()) throw IllegalStateException("Your sign-in session has expired. Please sign in again.")
            val parts = token.split(".")
            if (parts.size < 2) throw IllegalStateException("Your sign-in session is invalid. Please sign in again.")
            val payload = JSONObject(String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8))
            val userId = payload.optString("sub")
            if (userId.isBlank()) throw IllegalStateException("Your account could not be identified. Please sign in again.")
            AuthContext(userId, token)
        }
    }

    private suspend fun send(
        accessToken: String,
        method: String,
        path: String,
        body: JSONObject? = null,
        prefer: String? = null
    ): Any = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(SupabaseConfiguration.url.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                    setRequestProperty("Authorization", "Bearer $accessToken")
                    if (body != null) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        if (prefer != null) setRequestProperty("Prefer", prefer)
                    }
                }
                if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val error = runCatching { JSONObject(responseText) }.getOrElse { JSONObject() }
                    val message = error.optString("message").ifBlank {
                        error.optString("hint").ifBlank { error.optString("details").ifBlank { "Profile request failed (HTTP " + status + ")." } }
                    }
                    throw IllegalStateException(message.take(220))
                }
                when {
                    responseText.isBlank() -> JSONObject()
                    responseText.trimStart().startsWith("[") -> JSONArray(responseText)
                    else -> JSONObject(responseText)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is IllegalStateException) throw error
                throw IllegalStateException("Couldn't reach The Match profile service. Check your connection and retry.")
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
