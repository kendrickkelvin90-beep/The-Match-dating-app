package com.beyondthebinary.match

import android.os.Handler
import android.os.Looper
import com.beyondthebinary.match.BuildConfig
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beyondthebinary.match.auth.AuthSession
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

private val NotifyGold = Color(0xFFD5B36A)\nprivate val NotifyCream = Color(0xFFF5F0E8)\nprivate val NotifyMuted = Color(0xFFAAA2A8)\nprivate val NotifySurface = Color(0xFF171218)\n\nprivate data class MemberNotificationPreferences(
    val matches: Boolean = true,
    val likes: Boolean = true,
    val messages: Boolean = true
)

private class NativeNotificationPreferencesRepository {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun load(session: AuthSession, done: (Result<MemberNotificationPreferences>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val uid = URLEncoder.encode(session.userId, "UTF-8")
                val rows = JSONArray(request(
                    "GET",
                    "/rest/v1/member_push_notification_preferences?select=match_notifications,like_notifications,message_notifications&user_id=eq.$uid&limit=1",
                    session
                ))
                val row = rows.optJSONObject(0)
                if (row == null) MemberNotificationPreferences() else MemberNotificationPreferences(
                    matches = row.optBoolean("match_notifications", true),
                    likes = row.optBoolean("like_notifications", true),
                    messages = row.optBoolean("message_notifications", true)
                )
            }
            main.post { done(result) }
        }
    }

    fun save(session: AuthSession, prefs: MemberNotificationPreferences, done: (Result<Unit>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val body = JSONObject()
                    .put("user_id", session.userId)
                    .put("match_notifications", prefs.matches)
                    .put("like_notifications", prefs.likes)
                    .put("message_notifications", prefs.messages)
                    .put("updated_at", java.time.Instant.now().toString())
                request(
                    "POST",
                    "/rest/v1/member_push_notification_preferences?on_conflict=user_id",
                    session,
                    body
                )
                Unit
            }
            main.post { done(result) }
        }
    }

    private fun request(method: String, path: String, session: AuthSession, body: JSONObject? = null): String {
        val connection = (URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(message.ifBlank { "Notification settings couldn't be saved. Please try again." })
            }
            return text
        } finally {
            connection.disconnect()
        }
    }
}

@Composable
fun NativeNotificationSettingsScreen(session: AuthSession) {
    var preferences by androidx.compose.runtime.remember(session.userId) {
        androidx.compose.runtime.mutableStateOf(MemberNotificationPreferences())
    }
    var loading by androidx.compose.runtime.remember(session.userId) { androidx.compose.runtime.mutableStateOf(true) }
    var saving by androidx.compose.runtime.remember(session.userId) { androidx.compose.runtime.mutableStateOf(false) }
    var message by androidx.compose.runtime.remember(session.userId) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val repository = androidx.compose.runtime.remember { NativeNotificationPreferencesRepository() }

    androidx.compose.runtime.LaunchedEffect(session.userId) {
        repository.load(session) { result ->
            loading = false
            result.onSuccess { preferences = it }
                .onFailure { message = it.message ?: "Couldn't load notification settings." }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Notification preferences", color = NotifyCream, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("Choose which updates The Match can send you.", color = NotifyMuted, fontSize = 13.sp)
        if (loading) {
            CircularProgressIndicator(color = NotifyGold)
        } else {
            NotificationPreferenceRow("Matches", "Updates when you make a new connection.", preferences.matches) {
                preferences = preferences.copy(matches = it)
                message = null
            }
            NotificationPreferenceRow("Likes", "When someone likes your profile.", preferences.likes) {
                preferences = preferences.copy(likes = it)
                message = null
            }
            NotificationPreferenceRow("Messages", "When you receive a new message.", preferences.messages) {
                preferences = preferences.copy(messages = it)
                message = null
            }
            Button(
                onClick = {
                    saving = true
                    message = null
                    repository.save(session, preferences) { result ->
                        saving = false
                        message = if (result.isSuccess) "Your notification preferences are saved." else
                            result.exceptionOrNull()?.message ?: "Couldn't save your preferences."
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MemberGold, contentColor = Color(0xFF09070A))
            ) { Text(if (saving) "Saving…" else "Save preferences") }
        }
        message?.let {
            Text(it, color = if (it.contains("couldn't", true) || it.contains("Couldn't", true)) MaterialTheme.colorScheme.error else MemberGold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun NotificationPreferenceRow(title: String, description: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = NotifySurface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, color = MemberCream, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(description, color = MemberMuted, fontSize = 12.sp)
            }
            androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChecked)
        }
    }
}
