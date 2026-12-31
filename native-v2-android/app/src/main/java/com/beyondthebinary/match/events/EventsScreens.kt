package com.beyondthebinary.match.events

import android.content.Context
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
}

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
