package com.beyondthebinary.match.social

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.security.EncryptedSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class MatchCelebrationData(val otherId: String, val myName: String, val myPhoto: String?, val otherName: String, val otherPhoto: String?)
data class SocialMember(val id: String, val name: String, val age: Int, val city: String, val photo: String?, val verified: Boolean, val isNew: Boolean = false)
data class LikesSnapshot(val canSeeLikes: Boolean, val incomingCount: Int, val incoming: List<SocialMember>, val outgoing: List<SocialMember>)
data class ChatLine(val id: String, val senderId: String, val body: String, val createdAt: String)
data class ConversationRow(val member: SocialMember, val preview: String, val unread: Int, val favorite: Boolean, val waitingForMe: Boolean, val createdAt: String)

class NativeSocialRepository(context: Context) {
    private val app = context.applicationContext
    private val sessions = EncryptedSessionStore(app)
    private data class Auth(val id: String, val token: String)
    private fun auth(): Auth {
        if (!SupabaseConfiguration.isConfigured) error("The Match is not configured.")
        val saved = sessions.load() ?: error("Your sign-in session is missing.")
        val token = JSONObject(saved).optString("access_token")
        val part = token.split(".").getOrNull(1) ?: error("Your session is invalid.")
        val payload = JSONObject(String(Base64.decode(part, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8))
        return Auth(payload.optString("sub").takeIf { it.isNotBlank() } ?: error("Your account could not be identified."), token)
    }
    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
    private fun call(token: String, method: String, path: String, body: JSONObject? = null, prefer: String? = null): String {
        var c: HttpURLConnection? = null
        try {
            c = (URL(SupabaseConfiguration.url.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method; connectTimeout = 15000; readTimeout = 15000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                setRequestProperty("Authorization", "Bearer " + token)
                if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
                if (prefer != null) setRequestProperty("Prefer", prefer)
            }
            if (body != null) c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Request failed (HTTP " + code + "): " + text.take(240))
            return text
        } finally { c?.disconnect() }
    }
    private fun signedPhoto(token: String, path: String): String? {
        if (!path.startsWith("b2://users/")) return null
        return JSONObject(call(token, "POST", "/functions/v1/b2-media",
            JSONObject().put("action", "create-download-url").put("objectKey", path.removePrefix("b2://"))))
            .optString("downloadUrl").takeIf { it.startsWith("https://") }
    }
    private fun activePremium(token: String, id: String): Boolean {
        val rows = JSONArray(call(token, "GET", "/rest/v1/premium_memberships?select=premium_until&user_id=eq." + enc(id) + "&limit=1"))
        val until = rows.optJSONObject(0)?.optString("premium_until").orEmpty()
        return runCatching { java.time.Instant.parse(until).isAfter(java.time.Instant.now()) }.getOrDefault(false)
    }
    private fun tier(token: String): String = runCatching { call(token, "POST", "/rest/v1/rpc/match_plus_active_tier").trim().trim('"') }.getOrDefault("")

    private fun profile(token: String, id: String): SocialMember? {
        val rows = JSONArray(call(token, "GET", "/rest/v1/profiles?select=id,display_name,age,city,is_verified,verification_level&id=eq." + enc(id) + "&limit=1"))
        val p = rows.optJSONObject(0) ?: return null
        val photos = JSONArray(call(token, "GET", "/rest/v1/profile_photos?select=storage_path&user_id=eq." + enc(id) + "&order=position.asc&limit=1"))
        // A temporary media-signing failure must not remove the whole conversation row.
        val photo = photos.optJSONObject(0)?.optString("storage_path")?.let { path ->
            runCatching { signedPhoto(token, path) }.getOrNull()
        }
        return SocialMember(id, p.optString("display_name", "Member"), p.optInt("age"), p.optString("city"),
            photo, p.optBoolean("is_verified") || p.optString("verification_level") in listOf("basic", "enhanced"))
    }

    suspend fun matches(): List<SocialMember> = withContext(Dispatchers.IO) {
        val a = auth()
        val sent = JSONArray(call(a.token, "GET", "/rest/v1/likes?select=liked_id,created_at&liker_id=eq." + enc(a.id) + "&order=created_at.desc"))
        val candidateIds = (0 until sent.length()).mapNotNull { sent.optJSONObject(it)?.optString("liked_id") }.distinct()
        val mutual = candidateIds.filter { id ->
            runCatching {
                call(a.token, "POST", "/rest/v1/rpc/check_mutual_like", JSONObject().put("p_other_user_id", id)).trim().toBoolean()
            }.getOrDefault(false)
        }
        val eligible = mutual.filter { id ->
            runCatching { call(a.token, "POST", "/rest/v1/rpc/can_interact_with_member", JSONObject().put("target_user_id", id)).trim().toBoolean() }.getOrDefault(false)
        }
        val messages = JSONArray(call(a.token, "GET", "/rest/v1/messages?select=sender_id,receiver_id&or=(sender_id.eq." + enc(a.id) + ",receiver_id.eq." + enc(a.id) + ")&limit=1000"))
        val chatted = mutableSetOf<String>()
        for (i in 0 until messages.length()) {
            val m = messages.optJSONObject(i) ?: continue
            val other = if (m.optString("sender_id") == a.id) m.optString("receiver_id") else m.optString("sender_id")
            if (other.isNotBlank()) chatted.add(other)
        }
        eligible.mapNotNull { id -> runCatching { profile(a.token, id)?.copy(isNew = id !in chatted) }.getOrNull() }
    }

    suspend fun likes(): LikesSnapshot = withContext(Dispatchers.IO) {
        val a = auth()
        val premium = activePremium(a.token, a.id)
        val liteRows = JSONArray(call(a.token, "GET", "/rest/v1/lite_memberships?select=lite_until&user_id=eq." + enc(a.id) + "&limit=1"))
        val liteUntil = liteRows.optJSONObject(0)?.optString("lite_until").orEmpty()
        val lite = runCatching { java.time.Instant.parse(liteUntil).isAfter(java.time.Instant.now()) }.getOrDefault(false)
        val tier = tier(a.token)
        val canSee = premium || lite || tier == "quarterly" || tier == "annual"
        if (!canSee) {
            val count = call(a.token, "POST", "/rest/v1/rpc/get_my_incoming_like_count").trim().toIntOrNull() ?: 0
            return@withContext LikesSnapshot(false, count, emptyList(), emptyList())
        }
        val incoming = JSONArray(call(a.token, "POST", "/rest/v1/rpc/get_my_visible_likes", JSONObject().put("p_direction", "incoming")))
        val outgoing = JSONArray(call(a.token, "POST", "/rest/v1/rpc/get_my_visible_likes", JSONObject().put("p_direction", "outgoing")))
        val incomingIds = (0 until incoming.length()).mapNotNull { incoming.optJSONObject(it)?.optString("member_id") }.distinct()
        val outgoingIds = (0 until outgoing.length()).mapNotNull { outgoing.optJSONObject(it)?.optString("member_id") }.distinct().toSet()
        val incomingMembers = incomingIds.mapNotNull { id -> runCatching { profile(a.token, id) }.getOrNull() }
        val outgoingMembers = outgoingIds.mapNotNull { id -> runCatching { profile(a.token, id) }.getOrNull() }
        LikesSnapshot(true, incomingMembers.size, incomingMembers.map { it.copy(isNew = it.id !in outgoingIds) }, outgoingMembers)
    }

    suspend fun likeBack(id: String): MatchCelebrationData? = withContext(Dispatchers.IO) {
        val a = auth()
        val target = profile(a.token, id) ?: error("This member is no longer available.")
        val insert = JSONObject().put("liker_id", a.id).put("liked_id", id)
        runCatching { call(a.token, "POST", "/rest/v1/likes", insert, "resolution=ignore-duplicates,return=minimal") }
            .recoverCatching { call(a.token, "POST", "/rest/v1/likes", insert, "return=minimal") }.getOrThrow()
        val mutual = call(a.token, "POST", "/rest/v1/rpc/check_mutual_like", JSONObject().put("p_other_user_id", id)).trim().toBoolean()
        if (!mutual) return@withContext null
        celebration(a, target)
    }

    suspend fun celebrationFor(id: String): MatchCelebrationData = withContext(Dispatchers.IO) {
        val a = auth()
        celebration(a, profile(a.token, id) ?: error("Your new match could not be loaded."))
    }

    private fun celebration(a: Auth, other: SocialMember): MatchCelebrationData {
        val mine = JSONArray(call(a.token, "GET", "/rest/v1/profiles?select=display_name&id=eq." + enc(a.id) + "&limit=1")).optJSONObject(0)
        val minePhoto = JSONArray(call(a.token, "GET", "/rest/v1/profile_photos?select=storage_path&user_id=eq." + enc(a.id) + "&order=position.asc&limit=1"))
            .optJSONObject(0)?.optString("storage_path")?.let { signedPhoto(a.token, it) }
        return MatchCelebrationData(other.id, mine?.optString("display_name") ?: "You", minePhoto, other.name, other.photo)
    }

    suspend fun declineLike(id: String) = withContext(Dispatchers.IO) {
        val a = auth()
        call(a.token, "DELETE", "/rest/v1/likes?liker_id=eq." + enc(id) + "&liked_id=eq." + enc(a.id), null, "return=minimal")
    }

    suspend fun messages(id: String): List<ChatLine> = withContext(Dispatchers.IO) {
        val a = auth()
        val filter = "or=(and(sender_id.eq." + enc(a.id) + ",receiver_id.eq." + enc(id) + "),and(sender_id.eq." + enc(id) + ",receiver_id.eq." + enc(a.id) + "))"
        val rows = JSONArray(call(a.token, "GET", "/rest/v1/messages?select=id,sender_id,body,created_at&" + filter + "&unsent_at=is.null&order=created_at.asc&limit=200"))
        (0 until rows.length()).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            ChatLine(row.optString("id"), if (row.optString("sender_id") == a.id) "me" else "other", row.optString("body"), row.optString("created_at"))
        }
    }

    suspend fun sendMessage(id: String, body: String) = withContext(Dispatchers.IO) {
        val trimmed = body.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= 500) { "Messages must contain between 1 and 500 characters." }
        val a = auth()
        call(a.token, "POST", "/rest/v1/messages",
            JSONObject().put("sender_id", a.id).put("receiver_id", id).put("body", trimmed), "return=minimal")
    }
    suspend fun conversationRows(): List<ConversationRow> = withContext(Dispatchers.IO) {
        val a = auth()
        val raw = JSONArray(call(a.token, "GET", "/rest/v1/messages?select=id,sender_id,receiver_id,body,created_at,read_at,unsent_at&or=(sender_id.eq." + enc(a.id) + ",receiver_id.eq." + enc(a.id) + ")&unsent_at=is.null&order=created_at.desc&limit=500"))
        val latest = linkedMapOf<String, JSONObject>()
        val unread = mutableMapOf<String, Int>()
        for (i in 0 until raw.length()) {
            val row = raw.optJSONObject(i) ?: continue
            val sender = row.optString("sender_id")
            val receiver = row.optString("receiver_id")
            val other = if (sender == a.id) receiver else sender
            if (other.isBlank() || other == a.id) continue
            if (!latest.containsKey(other)) latest[other] = row
            if (receiver == a.id && row.isNull("read_at")) unread[other] = (unread[other] ?: 0) + 1
        }
        // Keep favourites available even when the optional remote favourites table is
        // unavailable. This is device-local UI state and does not require a schema change.
        val favorites = app.getSharedPreferences("match_conversation_favorites", Context.MODE_PRIVATE)
            .getStringSet("user_" + a.id, emptySet())?.toSet().orEmpty()
        val conversations = linkedMapOf<String, ConversationRow>()
        latest.forEach { (id, row) ->
            val person = runCatching { profile(a.token, id) }.getOrNull() ?: return@forEach
            conversations[id] = ConversationRow(
                person,
                row.optString("body").ifBlank { "Media message" },
                unread[id] ?: 0,
                id in favorites,
                row.optString("sender_id") != a.id,
                row.optString("created_at")
            )
        }

        // Mutual matches with no messages yet are still valid chat starters.
        // These are real eligible members, not demo profiles or fabricated messages.
        val matchedMembers = runCatching { matches() }.getOrDefault(emptyList())
        matchedMembers.forEach { member ->
            if (!conversations.containsKey(member.id)) {
                conversations[member.id] = ConversationRow(
                    member = member,
                    preview = "You matched — say hello!",
                    unread = 0,
                    favorite = member.id in favorites,
                    waitingForMe = false,
                    createdAt = ""
                )
            }
        }
        conversations.values.sortedWith(
            compareByDescending<ConversationRow> { it.createdAt.isNotBlank() }
                .thenByDescending { it.createdAt }
                .thenBy { it.member.name.lowercase() }
        )
    }

    suspend fun favoriteConversation(id: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        val a = auth()
        val prefs = app.getSharedPreferences("match_conversation_favorites", Context.MODE_PRIVATE)
        val key = "user_" + a.id
        val saved = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (favorite) saved.add(id) else saved.remove(id)
        prefs.edit().putStringSet(key, saved).apply()
    }

}


private fun conversationTimeLabel(value: String): String {
    if (value.isBlank()) return ""
    return runCatching {
        val instant = java.time.Instant.parse(value)
        val now = java.time.Instant.now()
        val minutes = java.time.Duration.between(instant, now).toMinutes().coerceAtLeast(0)
        val zone = java.time.ZoneId.systemDefault()
        val date = instant.atZone(zone).toLocalDate()
        val today = java.time.LocalDate.now(zone)
        when {
            date == today && minutes < 60 -> "${minutes.coerceAtLeast(1)}m"
            date == today -> "${(minutes / 60).coerceAtLeast(1)}h"
            date == today.minusDays(1) -> "Yesterday"
            else -> java.time.format.DateTimeFormatter.ofPattern("EEE", java.util.Locale.getDefault())
                .withZone(zone).format(instant)
        }
    }.getOrDefault("")
}

@Composable
fun ConversationInboxScreen(onBack: () -> Unit, onChat: (String, String) -> Unit) {
    val context = LocalContext.current
    val repo = remember(context) { NativeSocialRepository(context) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<ConversationRow>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(refresh) {
        busy = true
        error = ""
        try {
            rows = kotlinx.coroutines.withTimeoutOrNull(30_000L) { repo.conversationRows() }
                ?: throw IllegalStateException("Messages are taking too long to load. Please try again.")
        } catch (e: Exception) {
            error = e.message ?: "Messages could not load."
        } finally {
            busy = false
        }
    }

    val shown = when (filter) {
        "Unread" -> rows.filter { it.unread > 0 }
        "Favourites" -> rows.filter { it.favorite }
        else -> rows
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 16.dp)
    ) {
        Text(
            "Messages",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp,
            modifier = Modifier.fillMaxWidth().height(44.dp).wrapContentHeight(Alignment.CenterVertically)
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Unread", "Favourites").forEach { label ->
                val selected = filter == label
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) Brush.horizontalGradient(listOf(Color(0xFFE0143C), Color(0xFFFF2E93)))
                            else Brush.horizontalGradient(listOf(Color(0xFF0E0C0D), Color(0xFF0E0C0D)))
                        )
                        .then(
                            if (selected) Modifier else Modifier.background(Color(0xFF0E0C0D), RoundedCornerShape(999.dp))
                        )
                        .border(1.dp, if (selected) Color.Transparent else Color(0xFF2C2628), RoundedCornerShape(999.dp))
                        .clickable { filter = label }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        label,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (busy) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().height(2.dp),
                color = Color(0xFFFF2E93),
                trackColor = Color(0xFF262224)
            )
        }

        if (error.isNotBlank()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0E0C0D)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(error, color = Color(0xFFFFA0B2), fontSize = 13.sp)
                Text(
                    "Retry",
                    color = Color(0xFFFF2E93),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { refresh++ }.padding(vertical = 4.dp)
                )
            }
        }

        if (!busy && error.isBlank() && shown.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    when (filter) {
                        "Unread" -> "No unread messages."
                        "Favourites" -> "No favourite conversations yet."
                        else -> "Your conversations will appear here."
                    },
                    color = Color(0xFFA8A3A6),
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp)
            ) {
                items(shown, key = { it.member.id }) { row ->
                    Row(
                        Modifier.fillMaxWidth().height(76.dp)
                            .clickable { onChat(row.member.id, row.member.name) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFFE0143C), Color(0xFFFF2E93))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!row.member.photo.isNullOrBlank()) {
                                AsyncImage(
                                    model = row.member.photo,
                                    contentDescription = row.member.name,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text(
                                    row.member.name.take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                row.member.name,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                row.preview,
                                color = Color(0xFFA8A3A6),
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            if (row.favorite) "★" else "☆",
                            color = if (row.favorite) Color(0xFFFF2E93) else Color(0xFF8F888C),
                            fontSize = 23.sp,
                            modifier = Modifier.clickable {
                                val next = !row.favorite
                                rows = rows.map { if (it.member.id == row.member.id) it.copy(favorite = next) else it }
                                scope.launch { runCatching { repo.favoriteConversation(row.member.id, next) } }
                            }.padding(horizontal = 3.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                conversationTimeLabel(row.createdAt),
                                color = Color(0xFFA8A3A6),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (row.unread > 0) {
                                Box(
                                    Modifier.clip(RoundedCornerShape(999.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color(0xFFE0143C), Color(0xFFFF2E93))
                                            )
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        if (row.unread > 99) "99+" else row.unread.toString(),
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF151213)))
                }
            }
        }
    }
}

@Composable
fun MatchesScreen(onBack: () -> Unit, onChat: (String, String) -> Unit, onInbox: () -> Unit) {
    val context = LocalContext.current
    val repo = remember(context) { NativeSocialRepository(context) }
    var people by remember { mutableStateOf<List<SocialMember>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(retry) {
        busy = true
        error = ""
        try {
            val result = kotlinx.coroutines.withTimeoutOrNull(30_000L) { repo.matches() }
            if (result == null) {
                error = "Matches are taking too long to load. Check your connection and try again."
            } else {
                people = result
            }
        } catch (e: Exception) {
            error = e.message ?: "Your matches could not be loaded."
        } finally {
            busy = false
        }
    }

    val newMatches = people.filter { it.isNew }
    val rows = people.chunked(2)

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Matches",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp
            )
        }

        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Color(0xFFFF2E93),
                trackColor = Color(0xFF262224)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (error.isNotBlank()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF171214))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text("Couldn't load matches", color = Color.White, fontWeight = FontWeight.Bold)
                        Text(error, color = Color(0xFFFFA0B2), fontSize = 12.sp)
                        TextButton(onClick = { retry++ }, contentPadding = PaddingValues(0.dp)) {
                            Text("Try again", color = Color(0xFFFF2E93), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Text(
                    "New matches",
                    color = Color(0xFFA8A3A6),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 5.dp, bottom = 1.dp)
                )
            }

            if (newMatches.isNotEmpty()) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(newMatches, key = { "new-" + it.id }) { person ->
                            Column(
                                modifier = Modifier.width(64.dp).clickable { onChat(person.id, person.name) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier.size(64.dp)
                                        .background(
                                            Brush.linearGradient(listOf(Color(0xFFE0143C), Color(0xFFFF2E93))),
                                            CircleShape
                                        )
                                        .padding(3.dp)
                                        .background(Color.Black, CircleShape)
                                        .padding(3.dp)
                                        .clip(CircleShape)
                                ) {
                                    if (!person.photo.isNullOrBlank()) {
                                        AsyncImage(
                                            model = person.photo,
                                            contentDescription = person.name,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize()
                                                .background(Color(0xFF32101F), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                person.name.take(1).uppercase(),
                                                color = Color.White,
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                                Text(
                                    person.name,
                                    color = Color(0xFFD8D2D5),
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    Text(
                        if (busy) "Finding your new connections…" else "Your new matches will appear here",
                        color = Color(0xFF8F888C),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }

            item {
                Text(
                    "All matches",
                    color = Color(0xFFA8A3A6),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 7.dp, bottom = 1.dp)
                )
            }

            if (rows.isNotEmpty()) {
                items(rows, key = { row -> row.joinToString("-") { it.id } }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { person ->
                            Box(
                                modifier = Modifier.weight(1f)
                                    .height(220.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF3A0F22), Color(0xFFE0143C), Color(0xFFFF2E93))
                                        )
                                    )
                                    .clickable { onChat(person.id, person.name) }
                            ) {
                                if (!person.photo.isNullOrBlank()) {
                                    AsyncImage(
                                        model = person.photo,
                                        contentDescription = person.name,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            person.name.take(1).uppercase(),
                                            color = Color.White.copy(alpha = 0.16f),
                                            fontSize = 90.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier.fillMaxSize().background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.84f))
                                        )
                                    )
                                )
                                if (person.isNew) {
                                    Box(
                                        modifier = Modifier.align(Alignment.TopStart)
                                            .padding(10.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color(0xFFE0143C), Color(0xFFFF2E93))
                                                )
                                            )
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text("NEW", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                                    Text(
                                        person.name + if (person.age > 0) ", ${person.age}" else "",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    if (person.city.isNotBlank()) {
                                        Text(
                                            person.city,
                                            color = Color.White.copy(alpha = 0.82f),
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        if (row.size == 1) {
                            Spacer(Modifier.weight(1f).height(220.dp))
                        }
                    }
                }
            } else {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF0E0C0D))
                            .padding(horizontal = 20.dp, vertical = 25.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("♡", color = Color(0xFFFF2E93), fontSize = 38.sp)
                        Text(
                            if (busy) "Loading your matches…" else "Your matches will appear here",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (busy) "Your connections are being retrieved."
                            else "When you and another member like each other, you'll find the connection here.",
                            color = Color(0xFFA8A3A6),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LikesScreen(onBack: () -> Unit, onUpgrade: () -> Unit, onChat: (String, String) -> Unit, onMatch: (MatchCelebrationData) -> Unit) {
    val context = LocalContext.current
    val repo = remember { NativeSocialRepository(context) }
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<LikesSnapshot?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        busy = true; error = ""
        try { data = repo.likes() } catch (e: Exception) { error = e.message ?: "Likes could not load." }
        finally { busy = false }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Likes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) { Text(error, color = MaterialTheme.colorScheme.error); Button(onClick = { retry++ }) { Text("Retry") } }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.secondary)
        if (!busy && error.isBlank() && data?.canSeeLikes == false) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("♛  🔒", style = MaterialTheme.typography.displaySmall)
                    Text(if (data?.incomingCount == 1) "Someone likes you" else data?.incomingCount.toString() + " people like you", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(3) {
                                Box(Modifier.size(76.dp).blur(12.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(0xFFB98C42), Color(0xFF3B2934)))))
                            }
                        }
                    }
                    Text("Unlock incoming likes and full profile photos with the eligible memberships shown on the website.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = onUpgrade) { Text("Explore membership") }
                }
            }
        }
        if (data?.canSeeLikes == true) {
            Text("People who like you", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(data?.incoming ?: emptyList(), key = { it.id }) { p ->
                    Card {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(p.photo, contentDescription = p.name, modifier = Modifier.size(68.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontWeight = FontWeight.Bold)
                                Text("Interested in you", style = MaterialTheme.typography.bodySmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (p.isNew) Text("NEW", color = Color(0xFFC9A24B), style = MaterialTheme.typography.labelSmall)
                                Button(onClick = {
                                    scope.launch {
                                        try {
                                            val match = repo.likeBack(p.id)
                                            if (match != null) onMatch(match) else { message = "Like sent. You'll match when they have liked you too."; retry++ }
                                        } catch (e: Exception) { message = e.message ?: "Could not send like." }
                                    }
                                }) { Text("Like back") }
                                TextButton(onClick = {
                                    scope.launch { try { repo.declineLike(p.id); message = "Like removed."; retry++ } catch (e: Exception) { message = e.message ?: "Could not remove like." } }
                                }) { Text("Decline") }
                            }
                        }
                    }
                }
                item { Text("People you've liked", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
                items(data?.outgoing ?: emptyList(), key = { "out-" + it.id }) { p ->
                    Card {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(p.photo, contentDescription = p.name, modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) { Text(p.name, fontWeight = FontWeight.Bold); Text("You liked this member", style = MaterialTheme.typography.bodySmall) }
                            TextButton(onClick = { onChat(p.id, p.name) }) { Text("Chat") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MatchCelebrationScreen(data: MatchCelebrationData, onSendMessage: () -> Unit, onContinue: () -> Unit) {
    Column(
        Modifier.fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF3A0820), Color.Black), radius = 760f))
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.width(214.dp).height(120.dp)) {
            CelebrationAvatar(data.myPhoto, data.myName, Modifier.align(Alignment.CenterStart))
            CelebrationAvatar(data.otherPhoto, data.otherName, Modifier.align(Alignment.CenterEnd))
        }
        Row(
            Modifier.padding(top = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("It's a ", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
            Text("Match!", color = Color(0xFFFF2E93), fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
        }
        Text(
            "You and ${data.otherName} like each other.",
            color = Color(0xFFA8A3A6), fontSize = 14.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 22.dp)
        )
        Box(
            Modifier.fillMaxWidth().height(56.dp).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFFE0143C), Color(0xFFFF2E93))))
                .clickable(onClick = onSendMessage),
            contentAlignment = Alignment.Center
        ) {
            Text("Send a message", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().height(56.dp).clip(CircleShape)
                .background(Color(0xFF0E0C0D))
                .clickable(onClick = onContinue),
            contentAlignment = Alignment.Center
        ) {
            Text("Keep exploring", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CelebrationAvatar(photo: String?, name: String, modifier: Modifier = Modifier) {
    Box(
        modifier.size(120.dp).shadow(14.dp, CircleShape)
            .clip(CircleShape).background(Color(0xFF1B1020))
            .border(4.dp, Color(0xFFFF2E93), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!photo.isNullOrBlank()) {
            AsyncImage(
                model = photo,
                contentDescription = name,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(name.take(1).uppercase(), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
fun ConversationScreen(userId: String, userName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { NativeSocialRepository(context) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    var messages by remember { mutableStateOf<List<ChatLine>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(userId, reload) {
        busy = true
        error = ""
        try {
            messages = repo.messages(userId)
        } catch (e: Exception) {
            error = e.message ?: "Conversation could not load."
        } finally {
            busy = false
        }
    }

    // Keep the conversation current without requiring the member to leave and reopen it.
    LaunchedEffect(userId) {
        while (true) {
            delay(15000)
            try {
                messages = repo.messages(userId)
                if (error.isNotBlank()) error = ""
            } catch (e: Exception) {
                error = e.message ?: "Messages could not refresh. Tap refresh to retry."
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun sendCurrentMessage() {
        val body = draft.trim()
        if (body.isEmpty() || sending) return
        sending = true
        error = ""
        scope.launch {
            try {
                repo.sendMessage(userId, body)
                draft = ""
                messages = repo.messages(userId)
                keyboard?.hide()
            } catch (e: Exception) {
                error = e.message ?: "Message could not send. Please retry."
            } finally {
                sending = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Text(userName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f), maxLines = 1)
            TextButton(enabled = !busy, onClick = { reload++ }) { Text("Refresh") }
        }
        if (busy && messages.isEmpty()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (!busy && messages.isEmpty() && error.isBlank()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Say hello and start the conversation.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                items(messages, key = { it.id }) { line ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (line.senderId == "me") Arrangement.End else Arrangement.Start
                    ) {
                        Text(
                            line.body,
                            modifier = Modifier.widthIn(max = 300.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (line.senderId == "me") MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            color = if (line.senderId == "me") MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(500) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Write a message…") },
                maxLines = 6,
                supportingText = { Text(draft.length.toString() + "/500") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendCurrentMessage() })
            )
            Button(
                enabled = draft.isNotBlank() && !sending,
                onClick = { sendCurrentMessage() },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (sending) "Sending…" else "Send")
            }
        }
    }
}
