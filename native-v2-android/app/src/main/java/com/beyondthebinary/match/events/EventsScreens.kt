package com.beyondthebinary.match.events

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class MatchEvent(
    val id: String, val title: String, val description: String, val category: String,
    val city: String, val startsAt: String, val endsAt: String, val ticketPrice: Int,
    val whatsapp: String?, val response: String?
)
private data class EventTicket(val name: String, val description: String, val price: Int, val remaining: Int?)

private class NativeEventsRepository(context: Context) {
    private val app = context.applicationContext
    private val sessions = EncryptedSessionStore(context.applicationContext)
    private data class Auth(val id: String, val token: String)
    private fun auth(): Auth {
        if (!SupabaseConfiguration.isConfigured) error("Events are not configured.")
        val saved = sessions.load() ?: error("Your secure sign-in session is missing. Sign in again.")
        val token = JSONObject(saved).optString("access_token")
        val part = token.split(".").getOrNull(1) ?: error("Your sign-in session is invalid.")
        val payload = JSONObject(String(Base64.decode(part, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8))
        return Auth(payload.optString("sub").takeIf { it.isNotBlank() } ?: error("Your account could not be identified."), token)
    }
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun request(token: String, method: String, path: String, body: JSONObject? = null, prefer: String? = null): String {
        var c: HttpURLConnection? = null
        try {
            c = (URL(SupabaseConfiguration.url.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15000; readTimeout = 15000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                setRequestProperty("Authorization", "Bearer " + token)
                if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
                if (prefer != null) setRequestProperty("Prefer", prefer)
            }
            if (body != null) c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val result = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Events request failed (HTTP " + code + "): " + result.take(220))
            return result
        } finally { c?.disconnect() }
    }
    suspend fun load(): List<MatchEvent> = withMatchNetworkTimeout { withContext(Dispatchers.IO) {
        val a = auth()
        // RLS exposes only published, unexpired events in the member's private dating lane.
        val rows = JSONArray(request(a.token, "GET",
            "/rest/v1/match_events?select=id,title,description,category,city,starts_at,ends_at,ticket_price_ngn,organiser_whatsapp_url&status=eq.published&ends_at=gte." +
                enc(Instant.now().toString()) + "&order=starts_at.asc&limit=50"))
        val responses = JSONArray(request(a.token, "GET",
            "/rest/v1/match_event_responses?select=event_id,response&member_id=eq." + enc(a.id)))
        val responseMap = (0 until responses.length()).mapNotNull { responses.optJSONObject(it) }
            .associate { it.optString("event_id") to it.optString("response") }
        (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.map { row ->
            val id = row.optString("id")
            MatchEvent(id, row.optString("title"), row.optString("description"), row.optString("category"),
                row.optString("city"), row.optString("starts_at"), row.optString("ends_at"), row.optInt("ticket_price_ngn"),
                row.optString("organiser_whatsapp_url").takeIf { it.startsWith("https://") }, responseMap[id])
        }
    } }
    suspend fun tickets(eventId: String): List<EventTicket> = withContext(Dispatchers.IO) {
        val a = auth()
        val rows = JSONArray(request(a.token, "GET",
            "/rest/v1/match_event_ticket_types?select=name,description,price_ngn,quantity_total,quantity_sold&event_id=eq." +
                enc(eventId) + "&is_active=eq.true&order=price_ngn.asc"))
        (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.map { row ->
            val total = if (row.isNull("quantity_total")) null else row.optInt("quantity_total")
            EventTicket(row.optString("name"), row.optString("description"), row.optInt("price_ngn"),
                total?.let { (it - row.optInt("quantity_sold")).coerceAtLeast(0) })
        }
    }
    suspend fun respond(eventId: String, response: String) = withContext(Dispatchers.IO) {
        require(response == "interested" || response == "going")
        val a = auth()
        request(a.token, "POST", "/rest/v1/match_event_responses?on_conflict=event_id,member_id",
            JSONObject().put("event_id", eventId).put("member_id", a.id).put("response", response),
            "resolution=merge-duplicates,return=minimal")
    }
    suspend fun report(eventId: String, reason: String, details: String) = withContext(Dispatchers.IO) {
        val a = auth()
        request(a.token, "POST", "/rest/v1/match_event_reports",
            JSONObject().put("event_id", eventId).put("reporter_id", a.id).put("reason", reason)
                .put("details", details.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL), "return=minimal")
    }

    suspend fun isVerifiedOrganiser(): Boolean = withMatchNetworkTimeout { withContext(Dispatchers.IO) {
        val a = auth()
        val rows = JSONArray(request(a.token, "GET", "/rest/v1/profiles?select=is_verified&id=eq." + enc(a.id) + "&limit=1"))
        rows.optJSONObject(0)?.optBoolean("is_verified") == true
    } }

    suspend fun mySubmissions(): List<HostEventSubmission> = withMatchNetworkTimeout { withContext(Dispatchers.IO) {
        val a = auth()
        val rows = JSONArray(request(a.token, "GET", "/rest/v1/match_events?select=id,title,city,starts_at,ends_at,payment_status,status,admin_note&organiser_id=eq." + enc(a.id) + "&order=created_at.desc&limit=100"))
        (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.map { r ->
            HostEventSubmission(r.optString("id"), r.optString("title"), r.optString("city"), r.optString("starts_at"),
                r.optString("ends_at"), r.optString("payment_status"), r.optString("status"), r.optString("admin_note"))
        }
    } }

    suspend fun withdraw(eventId: String) = withMatchNetworkTimeout { withContext(Dispatchers.IO) {
        val a = auth()
        request(a.token, "DELETE", "/rest/v1/match_events?id=eq." + enc(eventId), prefer = "return=minimal")
    } }

    suspend fun submit(d: HostEventDraft) = withMatchNetworkTimeout { withContext(Dispatchers.IO) {
        val a = auth()
        val verified = JSONArray(request(a.token, "GET", "/rest/v1/profiles?select=is_verified&id=eq." + enc(a.id) + "&limit=1"))
            .optJSONObject(0)?.optBoolean("is_verified") == true
        require(verified) { "Verified membership is required before hosting an event." }
        require(d.title.trim().length in 3..100) { "Event name must be 3–100 characters." }
        require(d.description.trim().length in 20..2000) { "Description must be 20–2,000 characters." }
        require(d.city.trim().length in 2..100) { "Enter a city or area." }
        require(d.ticketPrice >= 100) { "The Match accepts paid events only. Ticket price must be at least ₦100." }
        require(d.startsAt.isAfter(java.time.LocalDateTime.now())) { "Choose a future start date and time." }
        require(d.endsAt.isAfter(d.startsAt)) { "The end time must be after the start time." }
        require(Regex("^https://(?:wa\\.me/\\d{8,15}|api\\.whatsapp\\.com/send\\?phone=\\d{8,15}(?:[?&][^\\s]*)?)$", RegexOption.IGNORE_CASE).matches(d.whatsapp.trim())) {
            "Enter a valid WhatsApp link, such as https://wa.me/2348012345678."
        }
        require(d.senderName.trim().length in 2..120 && d.reference.trim().length in 4..120) { "Enter the transfer sender name and reference." }
        require(d.vipPrice == null || d.vipPrice >= 100) { "VIP price must be at least ₦100." }
        require(d.vvipPrice == null || d.vvipPrice >= 100) { "VVIP price must be at least ₦100." }
        require(d.vipQty == null || d.vipQty in 1..100000) { "VIP quantity is invalid." }
        require(d.vvipQty == null || d.vvipQty in 1..100000) { "VVIP quantity is invalid." }
        var eventId = ""
        var objectKey = ""
        try {
            val payload = JSONObject().put("organiser_id", a.id).put("title", d.title.trim())
                .put("description", d.description.trim()).put("category", d.category)
                .put("venue", "Organiser shares venue details directly with attendees").put("city", d.city.trim())
                .put("organiser_whatsapp_url", d.whatsapp.trim())
                .put("starts_at", d.startsAt.atZone(ZoneId.systemDefault()).toInstant().toString())
                .put("ends_at", d.endsAt.atZone(ZoneId.systemDefault()).toInstant().toString())
                .put("ticket_price_ngn", d.ticketPrice).put("promotion_fee_ngn", 10000)
                .put("payment_status", "pending").put("status", "pending_review")
            val created = JSONArray(request(a.token, "POST", "/rest/v1/match_events?select=id", payload, "return=representation")).optJSONObject(0)
                ?: error("The event service did not return a submission ID.")
            eventId = created.optString("id")
            require(eventId.isNotBlank()) { "The event service returned an invalid submission ID." }

            d.posterUri?.let { uri ->
                val mime = app.contentResolver.getType(uri)?.lowercase() ?: error("Choose a JPG, PNG or WebP poster.")
                require(mime in setOf("image/jpeg", "image/png", "image/webp")) { "Poster must be JPG, PNG or WebP." }
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not open the selected poster.")
                require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) { "Poster must be 5 MB or smaller." }
                val name = (uri.lastPathSegment ?: "event-poster").substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(90)
                val response = rawRequest(a.token, "POST", "/functions/v1/b2-media-upload", bytes, mime,
                    headers = mapOf("x-action" to "upload-binary", "x-category" to "event_posters", "x-file-name" to name))
                objectKey = JSONObject(response).optString("objectKey")
                require(objectKey.startsWith("users/" + a.id + "/event_posters/") && !objectKey.contains("..") && !objectKey.contains("\\\\")) {
                    "The poster service returned an invalid private file reference."
                }
                request(a.token, "POST", "/rest/v1/match_event_poster_assets",
                    JSONObject().put("event_id", eventId).put("organiser_id", a.id).put("storage_path", "b2://" + objectKey), "return=minimal")
            }
            request(a.token, "POST", "/rest/v1/match_event_promotion_payments",
                JSONObject().put("event_id", eventId).put("organiser_id", a.id).put("amount_ngn", 10000)
                    .put("sender_name", d.senderName.trim()).put("transfer_reference", d.reference.trim()).put("payment_status", "pending"),
                "return=minimal")
            val tiers = JSONArray().put(JSONObject().put("event_id", eventId).put("name", "Regular")
                .put("description", "Standard event admission").put("price_ngn", d.ticketPrice))
            if (d.vipPrice != null) {
                val item = JSONObject().put("event_id", eventId).put("name", "VIP").put("description", "VIP event admission").put("price_ngn", d.vipPrice)
                d.vipQty?.let { item.put("quantity_total", it) }; tiers.put(item)
            }
            if (d.vvipPrice != null) {
                val item = JSONObject().put("event_id", eventId).put("name", "VVIP").put("description", "VVIP event admission").put("price_ngn", d.vvipPrice)
                d.vvipQty?.let { item.put("quantity_total", it) }; tiers.put(item)
            }
            rawRequest(a.token, "POST", SupabaseConfiguration.url.trimEnd('/') + "/rest/v1/match_event_ticket_types", tiers.toString().toByteArray(), "application/json", "return=minimal")
        } catch (failure: Exception) {
            if (eventId.isNotBlank()) runCatching { request(a.token, "DELETE", "/rest/v1/match_events?id=eq." + enc(eventId), prefer = "return=minimal") }
            if (objectKey.isNotBlank()) runCatching {
                rawRequest(a.token, "POST", "/functions/v1/b2-media-upload",
                    JSONObject().put("objectKey", objectKey).toString().toByteArray(), "application/json",
                    headers = mapOf("x-action" to "delete-upload", "x-category" to "event_posters"))
            }
            throw failure
        }
    } }

    private fun rawRequest(token: String, method: String, path: String, bytes: ByteArray, contentType: String,
        prefer: String? = null, headers: Map<String,String> = emptyMap()): String {
        var c: HttpURLConnection? = null
        try {
            val url = if (path.startsWith("https://")) path else SupabaseConfiguration.url.trimEnd('/') + path
            c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method; connectTimeout = 15000; readTimeout = 15000; doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("apikey", SupabaseConfiguration.publishableKey)
                setRequestProperty("Authorization", "Bearer " + token)
                setRequestProperty("Content-Type", contentType)
                if (prefer != null) setRequestProperty("Prefer", prefer)
                headers.forEach { (k,v) -> setRequestProperty(k,v) }
            }
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Event submission failed (HTTP $code): " + body.take(220))
            return body
        } finally { c?.disconnect() }
    }

}


private data class HostEventSubmission(val id:String,val title:String,val city:String,val startsAt:String,val endsAt:String,
    val paymentStatus:String,val status:String,val adminNote:String)
private data class HostEventDraft(val title:String,val description:String,val category:String,val city:String,val whatsapp:String,
    val startsAt:java.time.LocalDateTime,val endsAt:java.time.LocalDateTime,val ticketPrice:Int,val vipPrice:Int?,val vipQty:Int?,
    val vvipPrice:Int?,val vvipQty:Int?,val senderName:String,val reference:String,val posterUri:Uri?)

private fun eventDate(value: String): String = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a"))
}.getOrDefault(value)
private fun naira(value: Int) = "₦" + "%,d".format(value)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { NativeEventsRepository(context) }
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<MatchEvent>>(emptyList()) }
    var selected by remember { mutableStateOf<MatchEvent?>(null) }
    var tickets by remember { mutableStateOf<List<EventTicket>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("all") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var reportReason by remember { mutableStateOf("fake_event") }
    var reportDetails by remember { mutableStateOf("") }
    var reporting by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf("browse") }
    var mineRefresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        loading = true; error = ""
        try { events = repo.load() } catch (failure: Exception) { error = failure.message ?: "Events could not load." }
        finally { loading = false }
    }
    val filtered = events.filter {
        (query.isBlank() || (it.title + " " + it.description).contains(query, true)) &&
        (city.isBlank() || it.city.contains(city, true)) && (category == "all" || it.category == category)
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Events", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("browse" to "Explore", "host" to "Host event", "mine" to "My submissions").forEach { (key, label) ->
                FilterChip(selected = tab == key, onClick = { tab = key }, label = { Text(label) }, modifier = Modifier.weight(1f))
            }
        }
        when (tab) {
            "host" -> HostEventForm(repo) { tab = "mine"; mineRefresh++ }
            "mine" -> MyEventSubmissionsScreen(repo, mineRefresh)
            else -> {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search events") }, singleLine = true)
            OutlinedTextField(city, { city = it }, Modifier.fillMaxWidth(), label = { Text("Filter by city") }, singleLine = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("all", "social", "dating", "nightlife", "community", "online", "other").forEach { value ->
                    FilterChip(selected = category == value, onClick = { category = value },
                        label = { Text(if (value == "all") "All" else value.replaceFirstChar { it.uppercase() }) })
                }
            }
            if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
            when {
                loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                error.isNotBlank() -> Column(Modifier.weight(1f).fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { retry++ }) { Text("Retry") }
                }
                filtered.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (events.isEmpty()) "No published events in your community yet." else "No events match your search.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(filtered, key = { it.id }) { event ->
                        Card(onClick = {
                            selected = event; reportReason = "fake_event"; reportDetails = ""; notice = ""
                            scope.launch { tickets = runCatching { repo.tickets(event.id) }.getOrDefault(emptyList()) }
                        }) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(event.category.replaceFirstChar { it.uppercase() }, color = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.weight(1f))
                                    Text(if (runCatching { Instant.parse(event.startsAt).isAfter(Instant.now()) }.getOrDefault(false)) "UPCOMING" else "ONGOING",
                                        style = MaterialTheme.typography.labelSmall)
                                }
                                Text(event.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(event.description.take(180) + if (event.description.length > 180) "…" else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(event.city + " · " + eventDate(event.startsAt), style = MaterialTheme.typography.bodySmall)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (event.ticketPrice == 0) "Free entry" else "From " + naira(event.ticketPrice), fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = {
                                        selected = event; reportReason = "fake_event"; reportDetails = ""
                                        scope.launch { tickets = runCatching { repo.tickets(event.id) }.getOrDefault(emptyList()) }
                                    }) { Text("View details") }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    selected?.let { event ->
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(event.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(eventDate(event.startsAt) + " · " + event.city, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(event.description)
                Text("Exact venue details are shared privately by the organiser.", style = MaterialTheme.typography.bodySmall)
                Text("Ticket options", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (tickets.isEmpty()) Text("No ticket categories are published. Contact the organiser for details.")
                tickets.forEach {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(it.name, fontWeight = FontWeight.SemiBold); Text(it.description, style = MaterialTheme.typography.bodySmall) }
                        Column(horizontalAlignment = Alignment.End) { Text(naira(it.price), fontWeight = FontWeight.Bold); Text(it.remaining?.let { count -> count.toString() + " remaining" } ?: "Limited availability", style = MaterialTheme.typography.labelSmall) }
                    }
                }
                Text("Interested and Going responses are private. Other members and the organiser cannot see your choice.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch { try { repo.respond(event.id, "interested"); events = events.map { item -> if (item.id == event.id) item.copy(response = "interested") else item }; selected = event.copy(response = "interested"); notice = "Your response was saved privately." }
                            catch (failure: Exception) { notice = failure.message ?: "Could not save response." } }
                    }, modifier = Modifier.weight(1f)) { Text(if (event.response == "interested") "✓ Interested" else "Interested") }
                    Button(onClick = {
                        scope.launch { try { repo.respond(event.id, "going"); events = events.map { item -> if (item.id == event.id) item.copy(response = "going") else item }; selected = event.copy(response = "going"); notice = "Your response was saved privately." }
                            catch (failure: Exception) { notice = failure.message ?: "Could not save response." } }
                    }, modifier = Modifier.weight(1f)) { Text(if (event.response == "going") "✓ Going" else "Going") }
                }
                event.whatsapp?.let { link ->
                    OutlinedButton(onClick = { try { uriHandler.openUri(link) } catch (failure: Exception) { notice = "Could not open the organiser contact link." } }, modifier = Modifier.fillMaxWidth()) { Text("Contact organiser on WhatsApp") }
                    Text("You are leaving The Match to contact an independent organiser. The Match does not process or guarantee external ticket payments.", style = MaterialTheme.typography.labelSmall)
                }
                HorizontalDivider()
                Text("Report this event privately", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val reasons = listOf("fake_event" to "Fake event", "scam_or_payment" to "Scam or payment", "harassment" to "Harassment", "unsafe_location" to "Unsafe location", "misleading_information" to "Misleading information", "other" to "Other")
                var reasonExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = reasonExpanded, onExpandedChange = { reasonExpanded = it }) {
                    OutlinedTextField(value = reasons.first { it.first == reportReason }.second, onValueChange = {}, readOnly = true,
                        label = { Text("Reason") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = reasonExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded = reasonExpanded, onDismissRequest = { reasonExpanded = false }) {
                        reasons.forEach { item -> DropdownMenuItem(text = { Text(item.second) }, onClick = { reportReason = item.first; reasonExpanded = false }) }
                    }
                }
                OutlinedTextField(reportDetails, { reportDetails = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text("Details (optional)") }, minLines = 2)
                Button(enabled = !reporting, onClick = {
                    reporting = true
                    scope.launch { try { repo.report(event.id, reportReason, reportDetails); notice = "Your report was sent privately to the safety team." }
                        catch (failure: Exception) { notice = if (failure.message?.contains("23505") == true) "You have already reported this event." else failure.message ?: "Report could not be sent." }
                        finally { reporting = false } }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (reporting) "Sending…" else "Submit private report") }
                if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

}

@Composable
private fun HostEventForm(repo: NativeEventsRepository, onSubmitted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var verified by remember { mutableStateOf<Boolean?>(null) }
    var checking by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("social") }
    var city by remember { mutableStateOf("") }
    var whatsapp by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var vipPrice by remember { mutableStateOf("") }
    var vipQty by remember { mutableStateOf("") }
    var vvipPrice by remember { mutableStateOf("") }
    var vvipQty by remember { mutableStateOf("") }
    var sender by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var poster by remember { mutableStateOf<Uri?>(null) }
    var start by remember { mutableStateOf(java.time.LocalDateTime.now().plusDays(7).withHour(18).withMinute(0).withSecond(0).withNano(0)) }
    var end by remember { mutableStateOf(java.time.LocalDateTime.now().plusDays(7).withHour(22).withMinute(0).withSecond(0).withNano(0)) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { poster = it }
    LaunchedEffect(Unit) { checking = true; verified = runCatching { repo.isVerifiedOrganiser() }.getOrNull(); checking = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Host with The Match", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Verified members only. Your event is reviewed before it can appear to eligible members.")
        when {
            checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
            verified != true -> Card { Column(Modifier.padding(16.dp)) {
                Text(if (verified == false) "Complete face verification to host an event." else "Could not check verification.")
                if (verified == null) TextButton(onClick = { scope.launch { checking = true; verified = runCatching { repo.isVerifiedOrganiser() }.getOrNull(); checking = false } }) { Text("Retry") }
            } }
            else -> {
                OutlinedTextField(title,{title=it.take(100)},Modifier.fillMaxWidth(),label={Text("Event name")},singleLine=true)
                OutlinedTextField(description,{description=it.take(2000)},Modifier.fillMaxWidth(),label={Text("Description (20–2,000 characters)")},minLines=4)
                Text("Category",fontWeight=FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    listOf("social","dating","nightlife","community","online","other").forEach { v ->
                        FilterChip(selected=category==v,onClick={category=v},label={Text(v.replaceFirstChar{it.uppercase()})})
                    }
                }
                OutlinedTextField(city,{city=it.take(100)},Modifier.fillMaxWidth(),label={Text("City / area shown publicly")},singleLine=true)
                OutlinedTextField(whatsapp,{whatsapp=it.take(300)},Modifier.fillMaxWidth(),label={Text("Organiser WhatsApp link (https://wa.me/...)")},singleLine=true)
                Text("Event schedule",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                EventDateTimeField("Starts",start){start=it}
                EventDateTimeField("Ends",end){end=it}
                OutlinedTextField(price,{price=it.filter(Char::isDigit).take(9)},Modifier.fillMaxWidth(),label={Text("Regular ticket price (₦)")},singleLine=true)
                Text("Optional ticket upgrades",fontWeight=FontWeight.SemiBold)
                OutlinedTextField(vipPrice,{vipPrice=it.filter(Char::isDigit).take(9)},Modifier.fillMaxWidth(),label={Text("VIP price (₦)")},singleLine=true)
                OutlinedTextField(vipQty,{vipQty=it.filter(Char::isDigit).take(6)},Modifier.fillMaxWidth(),label={Text("VIP quantity (blank = unlimited)")},singleLine=true)
                OutlinedTextField(vvipPrice,{vvipPrice=it.filter(Char::isDigit).take(9)},Modifier.fillMaxWidth(),label={Text("VVIP price (₦)")},singleLine=true)
                OutlinedTextField(vvipQty,{vvipQty=it.filter(Char::isDigit).take(6)},Modifier.fillMaxWidth(),label={Text("VVIP quantity (blank = unlimited)")},singleLine=true)
                Text("Event poster (optional)",fontWeight=FontWeight.SemiBold)
                OutlinedButton(onClick={picker.launch("image/*")},modifier=Modifier.fillMaxWidth()){Text(if(poster==null)"Choose poster" else "Change poster")}
                poster?.let { uri ->
                    coil.compose.AsyncImage(model=uri,contentDescription="Event poster preview",modifier=Modifier.fillMaxWidth().heightIn(max=220.dp))
                    TextButton(onClick={poster=null}){Text("Remove poster")}
                }
                Card { Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text("Organiser promotion fee: ₦10,000",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
                    Text("MTN MoMo · JUSTICE TRUST UGOALA")
                    Text("Account: 0896939533",fontWeight=FontWeight.Bold)
                    Text("Transfer the promotion fee, then enter the sender name and reference. This is separate from attendee ticket payments.")
                } }
                OutlinedTextField(sender,{sender=it.take(120)},Modifier.fillMaxWidth(),label={Text("Name used for transfer")},singleLine=true)
                OutlinedTextField(reference,{reference=it.take(120)},Modifier.fillMaxWidth(),label={Text("Transfer reference")},singleLine=true)
                if(message.isNotBlank()) Text(message,color=if(message.startsWith("Submitted"))MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                Button(enabled=!busy,onClick={
                    val regular=price.toIntOrNull(); val vip=vipPrice.toIntOrNull(); val vvip=vvipPrice.toIntOrNull()
                    val vq=vipQty.toIntOrNull(); val vvq=vvipQty.toIntOrNull()
                    when {
                        regular==null -> message="Enter a valid regular ticket price."
                        vipPrice.isNotBlank()&&vip==null -> message="Enter a valid VIP price."
                        vvipPrice.isNotBlank()&&vvip==null -> message="Enter a valid VVIP price."
                        vipQty.isNotBlank()&&vq==null -> message="Enter a valid VIP quantity."
                        vvipQty.isNotBlank()&&vvq==null -> message="Enter a valid VVIP quantity."
                        else -> {
                            busy=true;message=""
                            scope.launch { try {
                                repo.submit(HostEventDraft(title,description,category,city,whatsapp,start,end,regular,
                                    if(vipPrice.isBlank())null else vip,if(vipQty.isBlank())null else vq,
                                    if(vvipPrice.isBlank())null else vvip,if(vvipQty.isBlank())null else vvq,sender,reference,poster))
                                message="Submitted. Your event remains private until payment review and admin approval."
                                onSubmitted()
                            } catch(e:Exception){message=e.message?:"Event submission failed."} finally{busy=false} }
                        }
                    }
                },modifier=Modifier.fillMaxWidth()){Text(if(busy)"Submitting…" else "Submit event for approval")}
            }
        }
    }
}

@Composable
private fun EventDateTimeField(label:String,value:java.time.LocalDateTime,onChange:(java.time.LocalDateTime)->Unit){
    val context=LocalContext.current
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text(label,fontWeight=FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(onClick={android.app.DatePickerDialog(context,{_,y,m,d->onChange(java.time.LocalDate.of(y,m+1,d).atTime(value.toLocalTime()))},value.year,value.monthValue-1,value.dayOfMonth).show()},modifier=Modifier.weight(1f)){
                Text(value.format(DateTimeFormatter.ofPattern("d MMM yyyy")))
            }
            OutlinedButton(onClick={android.app.TimePickerDialog(context,{_,h,m->onChange(value.withHour(h).withMinute(m))},value.hour,value.minute,false).show()},modifier=Modifier.weight(1f)){
                Text(value.format(DateTimeFormatter.ofPattern("h:mm a")))
            }
        }
    }
}

@Composable
private fun MyEventSubmissionsScreen(repo:NativeEventsRepository,refreshKey:Int){
    val scope=rememberCoroutineScope()
    var rows by remember{mutableStateOf<List<HostEventSubmission>>(emptyList())}
    var loading by remember{mutableStateOf(true)}
    var error by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf<HostEventSubmission?>(null)}
    var reload by remember{mutableIntStateOf(0)}
    LaunchedEffect(refreshKey,reload){loading=true;error="";try{rows=repo.mySubmissions()}catch(e:Exception){error=e.message?:"Could not load submissions."}finally{loading=false}}
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text("Your submissions",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Spacer(Modifier.weight(1f));TextButton(onClick={reload++}){Text("Refresh")}
        }
        when{
            loading->Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
            error.isNotBlank()->Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text(error,color=MaterialTheme.colorScheme.error);Button(onClick={reload++}){Text("Retry")}}
            rows.isEmpty()->Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){Text("No submissions yet. Events you host will appear here.")}
            else->LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(bottom=24.dp)){
                items(rows,key={it.id}){item->Card{Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Text(item.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Text(item.city+" · "+eventDate(item.startsAt),style=MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Payment: "+item.paymentStatus.replaceFirstChar{it.uppercase()})
                        Spacer(Modifier.weight(1f))
                        Text(item.status.replace('_',' ').replaceFirstChar{it.uppercase()},fontWeight=FontWeight.SemiBold,
                            color=when(item.status){"published"->MaterialTheme.colorScheme.primary;"rejected"->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurfaceVariant})
                    }
                    if(item.adminNote.isNotBlank())Text("Review note: "+item.adminNote,style=MaterialTheme.typography.bodySmall)
                    if(item.status=="pending_review"&&item.paymentStatus=="pending")OutlinedButton(enabled=busy!=item.id,onClick={confirm=item}){Text("Withdraw submission")}
                    if(item.status=="published")Text("Approved and visible to eligible members.",style=MaterialTheme.typography.bodySmall)
                }}}
            }
        }
    }
    confirm?.let{item->AlertDialog(onDismissRequest={confirm=null},title={Text("Withdraw this submission?")},
        text={Text("This removes the pending event submission. This cannot be undone.")},
        confirmButton={TextButton(onClick={confirm=null;busy=item.id;scope.launch{try{repo.withdraw(item.id);reload++}catch(e:Exception){error=e.message?:"Could not withdraw submission."}finally{busy=""}}}){Text("Withdraw")}},
        dismissButton={TextButton(onClick={confirm=null}){Text("Keep it")}})}
}
