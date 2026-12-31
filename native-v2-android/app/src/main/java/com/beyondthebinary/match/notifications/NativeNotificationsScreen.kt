package com.beyondthebinary.match.notifications

import android.content.Context
import android.util.Base64
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.network.withMatchNetworkTimeout
import com.beyondthebinary.match.security.EncryptedSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant

enum class NotificationRoute { CHAT, INBOX, MATCHES, LIKES, EVENTS, DISCOVER, PROFILE }

data class NotificationDestination(
    val route: NotificationRoute,
    val userId: String = "",
    val userName: String = ""
)

private data class MatchNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val relatedUserId: String,
    val isRead: Boolean,
    val createdAt: String,
    val actionUrl: String
) {
    fun destination(): NotificationDestination {
        val action = actionUrl.lowercase()
        return when {
            type == "message" && relatedUserId.isNotBlank() ->
                NotificationDestination(NotificationRoute.CHAT, relatedUserId, title)
            type == "message" -> NotificationDestination(NotificationRoute.INBOX)
            type == "match" || action.contains("#matches") ->
                NotificationDestination(NotificationRoute.MATCHES)
            type == "like" || action.contains("#likes") ->
                NotificationDestination(NotificationRoute.LIKES)
            type == "event_published" || action.contains("events") ->
                NotificationDestination(NotificationRoute.EVENTS)
            type == "story_uploaded" || type == "story_limit" || action.contains("stories") ->
                NotificationDestination(NotificationRoute.DISCOVER)
            type == "profile_viewed" || action.contains("profile") ->
                NotificationDestination(NotificationRoute.PROFILE)
            action.contains("#messages") -> NotificationDestination(NotificationRoute.INBOX)
            else -> NotificationDestination(NotificationRoute.PROFILE)
        }
    }

    fun category(): String = when (type) {
        "message" -> "Messages"
        "match" -> "Matches"
        "like" -> "Likes"
        "story_uploaded", "story_limit" -> "Stories"
        "event_published" -> "Events"
        "new_member_suggestion", "member_welcome_back" -> "Discover"
        "profile_viewed" -> "Profile"
        else -> "Account"
    }

    fun safeTitle(): String = if (type == "like") "Someone likes you" else title
    fun safeBody(): String = if (type == "like") "Someone liked your profile. Open Likes to see what's available." else body
    fun symbol(): String = when (type) {
        "message" -> "✉"
        "match" -> "♥"
        "like" -> "♡"
        "story_uploaded", "story_limit" -> "◉"
        "event_published" -> "▣"
        "profile_viewed" -> "◉"
        else -> "•"
    }
}

private class NativeNotificationsRepository(context: Context) {
    private val sessions = EncryptedSessionStore(context.applicationContext)

    private data class Auth(val userId: String, val token: String)

    suspend fun load(): List<MatchNotification> = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            val rows = JSONArray(call(
                auth.token,
                "GET",
                "/rest/v1/notifications?select=id,type,title,body,related_user_id,is_read,created_at,action_url&user_id=eq.${enc(auth.userId)}&order=created_at.desc&limit=100"
            ))
            (0 until rows.length()).mapNotNull { index ->
                val row = rows.optJSONObject(index) ?: return@mapNotNull null
                val type = row.optString("type")
                MatchNotification(
                    id = row.optString("id"),
                    type = type,
                    title = if (type == "like") "Someone likes you" else row.optString("title").ifBlank { "The Match" },
                    body = if (type == "like") "Someone liked your profile. Open Likes to see what's available." else row.optString("body"),
                    relatedUserId = if (type == "message") row.optString("related_user_id") else "",
                    isRead = row.optBoolean("is_read"),
                    createdAt = row.optString("created_at"),
                    actionUrl = row.optString("action_url")
                )
            }
        }
    }

    suspend fun markRead(id: String) = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            call(
                auth.token, "PATCH",
                "/rest/v1/notifications?id=eq.${enc(id)}&user_id=eq.${enc(auth.userId)}",
                JSONObject().put("is_read", true), "return=minimal"
            )
        }
    }

    suspend fun markAllRead() = withMatchNetworkTimeout {
        withContext(Dispatchers.IO) {
            val auth = auth()
            call(
                auth.token, "PATCH",
                "/rest/v1/notifications?user_id=eq.${enc(auth.userId)}&is_read=eq.false",
                JSONObject().put("is_read", true), "return=minimal"
            )
        }
    }

    private fun auth(): Auth {
        if (!SupabaseConfiguration.isConfigured) throw IllegalStateException("Notifications are not configured.")
        val saved = sessions.load() ?: throw IllegalStateException("Your sign-in session is missing. Please sign in again.")
        val token = JSONObject(saved).optString("access_token")
        val parts = token.split(".")
        if (parts.size < 2) throw IllegalStateException("Your sign-in session is invalid. Please sign in again.")
        val payload = JSONObject(String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8))
        val userId = payload.optString("sub")
        if (userId.isBlank()) throw IllegalStateException("Your account could not be identified.")
        return Auth(userId, token)
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun call(token: String, method: String, path: String, body: JSONObject? = null, prefer: String? = null): String {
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
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(response).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(message.ifBlank { "Notifications request failed (HTTP $code)." })
            }
            return response
        } finally {
            connection?.disconnect()
        }
    }
}

@Composable
fun NativeNotificationsScreen(
    onBack: () -> Unit,
    onOpen: (NotificationDestination) -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { NativeNotificationsRepository(context) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<MatchNotification>>(emptyList()) }
    var selected by remember { mutableStateOf("All") }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        error = ""
        try { rows = repository.load() }
        catch (failure: Exception) { error = failure.message ?: "Notifications couldn't load. Please retry." }
        loading = false
        busy = false
    }

    val unread = rows.count { !it.isRead }
    val categories = listOf("All", "Messages", "Matches", "Likes", "Stories", "Events", "Discover", "Profile", "Account")
    val visible = if (selected == "All") rows else rows.filter { it.category() == selected }
    var pushEnabled by remember(context) { mutableStateOf(com.beyondthebinary.match.notifications.NativePushManager.hasPermission(context)) }
    val pushPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pushEnabled = granted
        if (granted) com.beyondthebinary.match.notifications.NativePushManager.registerToken(context)
        else notice = "Notifications are off. You can enable them in Android Settings."
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back") }
            Column(Modifier.weight(1f)) {
                Text("Notifications", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(if (unread == 0) "You're all caught up" else "$unread unread", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (unread > 0 && !busy) {
                TextButton(onClick = {
                    busy = true
                    scope.launch {
                        try { repository.markAllRead(); notice = "All notifications marked as read."; reload++ }
                        catch (failure: Exception) { busy = false; notice = failure.message ?: "Couldn't update notifications." }
                    }
                }) { Text("Mark all read") }
            }
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            categories.forEach { category ->
                FilterChip(selected = selected == category, onClick = { selected = category }, label = { Text(category) })
            }
        }

        if (!com.beyondthebinary.match.notifications.NativePushManager.isConfigured(context)) {
            Text("In-app alerts are ready. Phone push still needs The Match Firebase Android configuration.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        } else if (!pushEnabled) {
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33) pushPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else { pushEnabled = true; com.beyondthebinary.match.notifications.NativePushManager.registerToken(context) }
            }) { Text("Enable phone notifications") }
        } else {
            Text("Phone notifications are enabled on this device.", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        }
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)

        when {
            loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error.isNotBlank() -> Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error, color = MaterialTheme.colorScheme.error)
                Button(onClick = { reload++ }) { Text("Retry") }
            }
            visible.isEmpty() -> Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No notifications here yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("New activity will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { reload++ }) { Text("Refresh") }
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(visible, key = { it.id }) { notification ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) {
                            busy = true
                            scope.launch {
                                runCatching { repository.markRead(notification.id) }
                                    .onFailure { notice = "Opened notification, but its read status couldn't be updated." }
                                onOpen(notification.destination())
                                busy = false
                                if (!notification.isRead) reload++
                                }
                            },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (notification.isRead) MaterialTheme.colorScheme.surface
                                else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .55f)
                        )
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) { Text(notification.symbol(), style = MaterialTheme.typography.titleLarge) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(notification.safeTitle(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(notification.safeBody(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(notification.createdAt.toNotificationTime(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!notification.isRead) Box(Modifier.size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
            }
        }
    }
}

private fun String.toNotificationTime(): String = runCatching {
    val minutes = Duration.between(Instant.parse(this), Instant.now()).toMinutes().coerceAtLeast(0)
    when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 1440 -> "${minutes / 60} hr ago"
        minutes < 10080 -> "${minutes / 1440} days ago"
        else -> Instant.parse(this).toString().take(10)
    }
}.getOrDefault(this.take(10))
