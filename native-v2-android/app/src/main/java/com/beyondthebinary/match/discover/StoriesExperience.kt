package com.beyondthebinary.match.discover

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.security.EncryptedSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.UUID

private data class NativeStoryItem(
    val id: String,
    val userId: String,
    val mediaUrl: String,
    val mediaType: String,
    val caption: String,
    val createdAt: String,
    val isOwn: Boolean
)

private class NativeStoriesRepository(context: Context) {
    private val app = context.applicationContext
    private val sessions = EncryptedSessionStore(app)

    private data class Auth(val userId: String, val token: String)

    private fun auth(): Auth {
        if (!SupabaseConfiguration.isConfigured) throw IllegalStateException("Stories are not configured.")
        val saved = sessions.load() ?: throw IllegalStateException("Your secure sign-in session is missing. Please sign in again.")
        val token = JSONObject(saved).optString("access_token")
        val parts = token.split(".")
        if (parts.size < 2) throw IllegalStateException("Your sign-in session is invalid. Please sign in again.")
        val payload = JSONObject(String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8))
        val userId = payload.optString("sub")
        if (userId.isBlank()) throw IllegalStateException("Your account could not be identified. Please sign in again.")
        return Auth(userId, token)
    }

    suspend fun loadStories(userId: String): List<NativeStoryItem> = withContext(Dispatchers.IO) {
        val auth = auth()
        val now = enc(Instant.now().toString())
        val rows = JSONArray(request(auth.token, "GET",
            "/rest/v1/stories?select=id,user_id,media_url,media_type,caption,created_at,expires_at&user_id=eq.${enc(userId)}&expires_at=gt.$now&order=created_at.asc&limit=10"))
        val result = ArrayList<NativeStoryItem>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val path = row.optString("media_url")
            if (!path.startsWith("b2://users/${userId}/stories/")) continue
            val signed = request(auth.token, "POST", "/functions/v1/b2-media-access",
                JSONObject().put("category", "stories").put("objectKey", path.removePrefix("b2://")).toString())
            val url = JSONObject(signed).optString("downloadUrl")
            if (!url.startsWith("https://")) continue
            result.add(NativeStoryItem(
                row.optString("id"), row.optString("user_id"), url,
                row.optString("media_type", "image"), row.optString("caption"),
                row.optString("created_at"), userId == auth.userId
            ))
        }
        result
    }

    suspend fun recordView(storyId: String) = withContext(Dispatchers.IO) {
        val auth = auth()
        request(auth.token, "POST", "/rest/v1/story_views?on_conflict=story_id,viewer_id",
            JSONObject().put("story_id", storyId).put("viewer_id", auth.userId).toString(),
            "resolution=ignore-duplicates,return=minimal")
    }

    suspend fun react(storyId: String, emoji: String) = withContext(Dispatchers.IO) {
        val auth = auth()
        request(auth.token, "POST", "/rest/v1/story_reactions?on_conflict=story_id,user_id",
            JSONObject().put("story_id", storyId).put("user_id", auth.userId).put("reaction", emoji).toString(),
            "resolution=merge-duplicates,return=minimal")
    }

    suspend fun storyViewCount(storyId: String): Int = withContext(Dispatchers.IO) {
        val auth = auth()
        val rows = JSONArray(request(auth.token, "GET",
            "/rest/v1/story_views?select=id&story_id=eq.${enc(storyId)}&limit=10000"))
        rows.length()
    }

    suspend fun replyToStory(storyId: String, ownerId: String, message: String) = withContext(Dispatchers.IO) {
        val auth = auth()
        val clean = message.trim()
        require(clean.isNotEmpty() && clean.length <= 500) { "Replies must contain 1–500 characters." }
        request(auth.token, "POST", "/rest/v1/messages",
            JSONObject().put("sender_id", auth.userId).put("receiver_id", ownerId)
                .put("body", clean).put("story_id", storyId).toString(),
            "return=minimal")
    }

    suspend fun publish(uris: List<Uri>, audience: String, caption: String): Int = withContext(Dispatchers.IO) {
        val auth = auth()
        require(uris.isNotEmpty() && uris.size <= 10) { "Choose between one and ten photos or videos." }
        require(audience == "everyone" || audience == "matches") { "Choose who can see your Story." }
        require(caption.length <= 500) { "Captions can contain up to 500 characters." }
        val groupId = UUID.randomUUID().toString()
        val uploaded = mutableListOf<String>()
        try {
            val rows = JSONArray()
            for (uri in uris) {
                val mime = app.contentResolver.getType(uri)?.lowercase().orEmpty()
                require(mime in setOf("image/jpeg", "image/png", "image/webp", "video/mp4", "video/webm")) {
                    "Use JPG, PNG, WebP, MP4 or WebM files only."
                }
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("A selected file could not be opened.")
                require(bytes.isNotEmpty() && bytes.size <= 25 * 1024 * 1024) {
                    "Each photo or video must be 25 MB or smaller."
                }
                val fileName = (uri.lastPathSegment ?: "story-media").substringAfterLast('/')
                    .replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(90).ifBlank { "story-media" }
                val response = binaryUpload(auth.token, fileName, mime, bytes)
                val storagePath = JSONObject(response).optString("storagePath")
                require(storagePath.startsWith("b2://users/${auth.userId}/stories/") &&
                    !storagePath.contains("..") && !storagePath.contains("\\\\")) {
                    "The secure upload service returned an invalid Story reference."
                }
                uploaded.add(storagePath)
                rows.put(JSONObject()
                    .put("user_id", auth.userId)
                    .put("audience", audience)
                    .put("story_group_id", groupId)
                    .put("media_url", storagePath)
                    .put("media_type", if (mime.startsWith("video/")) "video" else "image")
                    .put("caption", caption)
                    .put("expires_at", Instant.now().plusSeconds(86400).toString()))
            }
            request(auth.token, "POST", "/rest/v1/stories", rows.toString(), "return=minimal")
            uris.size
        } catch (failure: Exception) {
            uploaded.forEach { path ->
                runCatching {
                    request(auth.token, "POST", "/functions/v1/b2-media-upload",
                        JSONObject().put("objectKey", path.removePrefix("b2://")).toString(),
                        extraHeaders = mapOf("x-category" to "stories", "x-action" to "delete-upload"))
                }
            }
            val message = failure.message.orEmpty()
            if (message.contains("FREE_STORY_LIMIT", true)) {
                throw IllegalStateException("Your free Story has already been used in the last 24 hours. Match Plus allows up to 3 daily; Quarterly and Annual include unlimited Stories.")
            }
            if (message.contains("STORY_DAILY_LIMIT", true)) {
                throw IllegalStateException("You've reached today's Match Plus Story limit. It resets at Lagos midnight.")
            }
            throw failure
        }
    }

    private fun binaryUpload(token: String, fileName: String, mime: String, bytes: ByteArray): String {
        val connection = (URL(SupabaseConfiguration.url.trimEnd('/') + "/functions/v1/b2-media-upload").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setFixedLengthStreamingMode(bytes.size)
            setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", mime)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("x-category", "stories")
            setRequestProperty("x-action", "upload-binary")
            setRequestProperty("x-file-name", fileName)
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(body).optString("error") }.getOrNull().orEmpty()
                throw IllegalStateException(message.ifBlank { "Story upload failed (HTTP $status)." })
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
            setRequestProperty("Authorization", "Bearer $token")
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
                    json.optString("error").ifBlank { json.optString("details").ifBlank { "Story request failed (HTTP $status)." } }
                }
                throw IllegalStateException(message.take(240))
            }
            return response
        } finally { connection.disconnect() }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryComposerDialog(onDismiss: () -> Unit, onPublished: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { NativeStoriesRepository(context) }
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var audience by remember { mutableStateOf("everyone") }
    var caption by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    val hasDraft = selected.isNotEmpty() || caption.isNotBlank()
    val requestClose = {
        if (busy) Unit else if (hasDraft) showDiscardConfirm = true else onDismiss()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        selected = uris.take(10)
        message = if (uris.size > 10) "Only the first ten selected files will be included." else ""
    }
    Dialog(onDismissRequest = { requestClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(16.dp).imePadding(),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text("Create a Story", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Choose up to 10 photos or videos. Stories disappear after 24 hours.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("image/jpeg", "image/png", "image/webp", "video/mp4", "video/webm")) },
                    enabled = !busy, modifier = Modifier.fillMaxWidth()
                ) { Text(if (selected.isEmpty()) "Choose photos or videos" else "Change selected media (${selected.size})") }
                if (selected.isNotEmpty()) {
                    Text(selected.joinToString("\n") { it.lastPathSegment?.substringAfterLast('/') ?: "Selected media" },
                        style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Text("Who can see your Story?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = audience == "everyone", onClick = { audience = "everyone" }, label = { Text("Everyone") })
                    FilterChip(selected = audience == "matches", onClick = { audience = "matches" }, label = { Text("My Matches") })
                }
                OutlinedTextField(
                    value = caption, onValueChange = { if (it.length <= 500) caption = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Caption (optional)") },
                    supportingText = { Text("${caption.length}/500") }, minLines = 2, maxLines = 4,
                    enabled = !busy
                )
                if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { requestClose() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Discard") }
                    Button(
                        onClick = {
                            busy = true
                            message = "Uploading and publishing…"
                            scope.launch {
                                try {
                                    val count = repository.publish(selected, audience, caption.trim())
                                    message = "Your Story with $count item(s) is live for 24 hours."
                                    onPublished()
                                } catch (failure: Exception) {
                                    message = failure.message ?: "Could not publish your Story. Please retry."
                                } finally { busy = false }
                            }
                        },
                        enabled = !busy && selected.isNotEmpty() && caption.length <= 500,
                        modifier = Modifier.weight(1f)
                    ) { Text(if (busy) "Publishing…" else "Share Story") }
                }
            }
        }
    }
    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard this Story?") },
            text = { Text("Your selected photos, videos and caption will be lost. Nothing has been published yet.") },
            confirmButton = {
                TextButton(onClick = {
                    selected = emptyList()
                    caption = ""
                    showDiscardConfirm = false
                    onDismiss()
                }) { Text("Discard Story") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text("Keep editing") }
            }
        )
    }
}

@Composable
fun StoryViewerDialog(userId: String, memberName: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { NativeStoriesRepository(context) }
    val scope = rememberCoroutineScope()
    var stories by remember { mutableStateOf<List<NativeStoryItem>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var reactionNotice by remember { mutableStateOf("") }
    var replyText by remember { mutableStateOf("") }
    var replyBusy by remember { mutableStateOf(false) }
    var viewCount by remember { mutableIntStateOf(0) }
    var segmentProgress by remember { mutableFloatStateOf(0f) }
    var reload by remember { mutableIntStateOf(0) }
    val current = stories.getOrNull(index)

    LaunchedEffect(userId, reload) {
        loading = true
        error = ""
        try {
            stories = repository.loadStories(userId)
            index = 0
            if (stories.isEmpty()) error = "This member has no active Stories."
        } catch (failure: Exception) {
            error = failure.message ?: "Stories couldn't be loaded."
        } finally { loading = false }
    }
    LaunchedEffect(current?.id) {
        if (current != null) {
            segmentProgress = 0f
            replyText = ""
            if (!current.isOwn) {
                runCatching { repository.recordView(current.id) }
                viewCount = 0
            } else {
                viewCount = runCatching { repository.storyViewCount(current.id) }.getOrDefault(0)
            }
            repeat(100) { step ->
                delay(100)
                segmentProgress = (step + 1) / 100f
            }
            if (index < stories.lastIndex) index++ else onDismiss()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color(0xFFC9A24B))
                error.isNotBlank() -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(error, color = Color.White)
                    OutlinedButton(onClick = { reload++ }) { Text("Retry") }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                current != null -> {
                    if (current.mediaType == "video") {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { viewContext ->
                                VideoView(viewContext).apply {
                                    setVideoURI(Uri.parse(current.mediaUrl))
                                    setOnPreparedListener { player -> player.isLooping = true; start() }
                                    setOnErrorListener { _, _, _ -> reactionNotice = "This video format couldn't be played on this device."; true }
                                }
                            },
                            update = { view -> if (!view.isPlaying) view.start() }
                        )
                    } else {
                        AsyncImage(model = current.mediaUrl, contentDescription = "Story by $memberName",
                            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = 12.dp, start = 12.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        stories.forEachIndexed { i, _ ->
                            LinearProgressIndicator(
                                progress = { if (i < index) 1f else if (i == index) segmentProgress else 0f },
                                modifier = Modifier.weight(1f).height(3.dp),
                                color = Color.White, trackColor = Color.White.copy(alpha = .28f)
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth().align(Alignment.TopStart).padding(top = 28.dp, start = 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(memberName, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
                    }
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxHeight().clickable {
                            if (index > 0) index-- else onDismiss()
                        })
                        Box(Modifier.weight(1f).fillMaxHeight().clickable {
                            if (index < stories.lastIndex) index++ else onDismiss()
                        })
                    }
                    if (current.caption.isNotBlank()) {
                        Text(current.caption, color = Color.White,
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .padding(bottom = if (current.isOwn) 58.dp else 132.dp)
                                .background(Color.Black.copy(alpha = .45f)).padding(16.dp))
                    }
                    if (current.isOwn) {
                        Surface(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                            shape = RoundedCornerShape(20.dp), color = Color.Black.copy(alpha = .62f)
                        ) {
                            Text(viewCount.toString() + (if (viewCount == 1) " view" else " views"),
                                color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
                        }
                    } else {
                        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf("❤️", "🔥", "😂", "👏", "😍").forEach { emoji ->
                                Surface(shape = CircleShape, color = Color.Black.copy(alpha = .62f)) {
                                    Text(emoji, modifier = Modifier.clickable {
                                        scope.launch {
                                            try {
                                                repository.react(current.id, emoji)
                                                reactionNotice = "Reaction sent " + emoji
                                            } catch (failure: Exception) {
                                                reactionNotice = failure.message ?: "Couldn't send reaction."
                                            }
                                        }
                                    }.padding(10.dp))
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = replyText,
                                onValueChange = { if (it.length <= 500) replyText = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("Reply to " + memberName + "…") },
                                singleLine = true,
                                enabled = !replyBusy,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(alpha = .55f),
                                    focusedPlaceholderColor = Color.White.copy(alpha = .7f),
                                    unfocusedPlaceholderColor = Color.White.copy(alpha = .7f)
                                )
                            )
                            Button(
                                enabled = !replyBusy && replyText.isNotBlank(),
                                onClick = {
                                    replyBusy = true
                                    scope.launch {
                                        try {
                                            repository.replyToStory(current.id, current.userId, replyText)
                                            replyText = ""
                                            reactionNotice = "Reply sent to " + memberName
                                        } catch (failure: Exception) {
                                            reactionNotice = failure.message ?: "Couldn't send your reply."
                                        } finally { replyBusy = false }
                                    }
                                }
                            ) { Text(if (replyBusy) "…" else "Send") }
                        }
                    }
                    if (reactionNotice.isNotBlank()) {
                        Text(reactionNotice, color = Color.White,
                            modifier = Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = if (current.isOwn) 60.dp else 124.dp))
                    }
                }
            }
        }
    }
}
