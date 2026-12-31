package com.beyondthebinary.match.nearby

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.os.CancellationSignal
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.beyondthebinary.match.network.SupabaseConfiguration
import com.beyondthebinary.match.security.EncryptedSessionStore
import com.beyondthebinary.match.social.NativeSocialRepository
import com.beyondthebinary.match.social.MatchCelebrationData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume

data class NearbyPin(val id: String, val latitude: Double, val longitude: Double, val area: String)
data class NearbyMember(val id: String, val name: String, val age: Int, val city: String, val area: String, val distanceKm: Double?, val verified: Boolean, val photo: String?, val bio: String)
data class NearbySnapshot(val pins: List<NearbyPin>, val members: List<NearbyMember>, val canViewCards: Boolean, val centerLatitude: Double?, val centerLongitude: Double?)

class NearbyRepository(context: Context) {
    private val app = context.applicationContext
    private val sessions = EncryptedSessionStore(app)
    private data class Auth(val id: String, val token: String)

    private fun auth(): Auth {
        if (!SupabaseConfiguration.isConfigured) error("Nearby is not configured.")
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
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 15000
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
            if (code !in 200..299) error("Nearby request failed (HTTP " + code + "): " + text.take(240))
            return text
        } finally { c?.disconnect() }
    }

    private fun signedPhoto(token: String, storagePath: String): String? {
        if (!storagePath.startsWith("b2://users/")) return null
        val json = JSONObject(call(token, "POST", "/functions/v1/b2-media",
            JSONObject().put("action", "create-download-url").put("objectKey", storagePath.removePrefix("b2://"))))
        return json.optString("downloadUrl").takeIf { it.startsWith("https://") }
    }

    suspend fun refreshApproximateLocation(): Pair<Double, Double> = withContext(Dispatchers.IO) {
        val a = auth()
        val profile = JSONArray(call(a.token, "GET", "/rest/v1/profiles?select=location_sharing&id=eq." + enc(a.id) + "&limit=1"))
            .optJSONObject(0) ?: error("Your profile could not be loaded.")
        if (!profile.optBoolean("location_sharing")) error("Turn on Location Sharing in your profile before using Nearby.")
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            error("Allow approximate location to update your Nearby area.")
        }
        val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val location = getApproximateLocation(manager) ?: error("No approximate location is available yet. Turn on Location services and try again.")
        if (!location.latitude.isFinite() || !location.longitude.isFinite() || location.accuracy > 5000f) {
            error("Your approximate location is not accurate enough yet. Please try again.")
        }
        var city: String? = null
        var state: String? = null
        runCatching {
            val geo = JSONObject(call(a.token, "POST", "/functions/v1/nearby-reverse-geocode",
                JSONObject().put("latitude", location.latitude).put("longitude", location.longitude)))
            city = geo.optString("city").takeIf { it.isNotBlank() && it != "null" }
            state = geo.optString("state").takeIf { it.isNotBlank() && it != "null" }
        }
        call(a.token, "POST", "/rest/v1/rpc/save_my_nearby_location",
            JSONObject().put("p_lat", location.latitude).put("p_lon", location.longitude)
                .put("p_city", city ?: JSONObject.NULL).put("p_state", state ?: JSONObject.NULL))
        call(a.token, "POST", "/rest/v1/rpc/save_my_discovery_location",
            JSONObject().put("p_lat", location.latitude).put("p_lon", location.longitude).put("p_enabled", true))
        location.latitude to location.longitude
    }

    private suspend fun getApproximateLocation(manager: LocationManager): Location? {
        val cached = runCatching { manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
            ?: runCatching { manager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) }.getOrNull()
        if (cached != null && System.currentTimeMillis() - cached.time < 24L * 60L * 60L * 1000L) return cached
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return suspendCancellableCoroutine { continuation ->
                val signal = CancellationSignal()
                continuation.invokeOnCancellation { signal.cancel() }
                runCatching {
                    LocationManagerCompat.getCurrentLocation(manager, LocationManager.NETWORK_PROVIDER, signal, ContextCompat.getMainExecutor(app)) { result ->
                        if (continuation.isActive) continuation.resume(result)
                    }
                }.onFailure { if (continuation.isActive) continuation.resume(cached) }
            }
        }
        return cached
    }

    suspend fun load(radiusKm: Int, center: Pair<Double, Double>? = null): NearbySnapshot = withContext(Dispatchers.IO) {
        val a = auth()
        val radius = radiusKm.coerceIn(10, 50)
        val markers = JSONArray(call(a.token, "POST", "/rest/v1/rpc/nearby_map_markers_secure",
            JSONObject().put("p_max_distance_km", radius.toDouble())))
        val pins = (0 until markers.length()).mapNotNull { i ->
            val row = markers.optJSONObject(i) ?: return@mapNotNull null
            val lat = row.optDouble("map_latitude", Double.NaN)
            val lon = row.optDouble("map_longitude", Double.NaN)
            if (!lat.isFinite() || !lon.isFinite()) return@mapNotNull null
            val area = listOf(row.optString("nearby_current_city"), row.optString("nearby_current_state"))
                .filter { it.isNotBlank() && it != "null" }.distinct().joinToString(", ")
            NearbyPin(row.optString("id"), lat, lon, area)
        }
        val premiumRows = JSONArray(call(a.token, "GET", "/rest/v1/premium_memberships?select=premium_until&user_id=eq." + enc(a.id) + "&limit=1"))
        val expiry = premiumRows.optJSONObject(0)?.optString("premium_until").orEmpty()
        val legacyPremium = runCatching { java.time.Instant.parse(expiry).isAfter(java.time.Instant.now()) }.getOrDefault(false)
        val tier = runCatching { call(a.token, "POST", "/rest/v1/rpc/match_plus_active_tier").trim().trim('"') }.getOrDefault("")
        val canViewCards = legacyPremium || tier.isNotBlank() && tier != "null"
        val members = if (!canViewCards) emptyList() else {
            val rows = JSONArray(call(a.token, "POST", "/rest/v1/rpc/premium_nearby_profiles_secure",
                JSONObject().put("p_max_distance_km", radius.toDouble())))
            val ids = (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.optString("id") }.distinct()
            val photos = if (ids.isEmpty()) JSONArray() else JSONArray(call(a.token, "GET",
                "/rest/v1/profile_photos?select=user_id,storage_path,position&user_id=in.(" + ids.joinToString(",") + ")&order=position.asc"))
            val firstPhotos = mutableMapOf<String, String>()
            for (i in 0 until photos.length()) {
                val p = photos.optJSONObject(i) ?: continue
                if (!firstPhotos.containsKey(p.optString("user_id"))) firstPhotos[p.optString("user_id")] = p.optString("storage_path")
            }
            (0 until rows.length()).mapNotNull { i ->
                val p = rows.optJSONObject(i) ?: return@mapNotNull null
                val id = p.optString("id")
                val path = firstPhotos[id]
                val photo = path?.let { runCatching { signedPhoto(a.token, it) }.getOrNull() }
                val area = listOf(p.optString("nearby_current_city"), p.optString("nearby_current_state"))
                    .filter { it.isNotBlank() && it != "null" }.distinct().joinToString(", ")
                NearbyMember(id, p.optString("display_name", "Member"), p.optInt("age"),
                    p.optString("city"), area, if (p.isNull("distance_km")) null else p.optDouble("distance_km"),
                    p.optBoolean("is_verified") || p.optString("verification_level") in listOf("basic", "enhanced"),
                    photo, p.optString("bio"))
            }.filter { !it.photo.isNullOrBlank() }
        }
        NearbySnapshot(pins, members, canViewCards, center?.first, center?.second)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyScreen(onBack: () -> Unit, onUpgrade: () -> Unit, onMatch: (MatchCelebrationData) -> Unit) {
    val context = LocalContext.current
    val repo = remember { NearbyRepository(context) }
    val socialRepo = remember { NativeSocialRepository(context) }
    val scope = rememberCoroutineScope()
    var radius by remember { mutableIntStateOf(50) }
    var view by remember { mutableStateOf("map") }
    var snapshot by remember { mutableStateOf<NearbySnapshot?>(null) }
    var center by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch {
            busy = true; error = ""; message = "Updating your approximate area…"
            try { center = repo.refreshApproximateLocation(); message = "Approximate area updated."; reload++ }
            catch (e: Exception) { error = e.message ?: "Could not update your area." }
            finally { busy = false }
        } else error = "Approximate location permission was denied. You can still view previously shared Nearby areas."
    }
    LaunchedEffect(reload, radius) {
        busy = true; error = ""
        try { snapshot = repo.load(radius, center) }
        catch (e: Exception) { error = e.message ?: "Nearby could not load." }
        finally { busy = false }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Nearby", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    scope.launch {
                        busy = true
                        try { center = repo.refreshApproximateLocation(); message = "Approximate area updated."; reload++ }
                        catch (e: Exception) { error = e.message ?: "Could not update your area." }
                        finally { busy = false }
                    }
                } else permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }) { Text("Update area") }
        }
        Text("Locations are approximate. The map never displays exact member coordinates.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10, 20, 30, 50).forEach { km ->
                FilterChip(selected = radius == km, onClick = { radius = km }, label = { Text(km.toString() + " km") })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilterChip(selected = view == "map", onClick = { view = "map" }, label = { Text("Map") })
            FilterChip(selected = view == "cards", onClick = {
                if (snapshot?.canViewCards == true) view = "cards" else message = "Nearby cards are included with eligible Premium or Match Plus memberships."
            }, label = { Text("Cards") })
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { reload++ }) { Text("Retry") }
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        if (view == "map") {
            NearbyMap(snapshot, Modifier.fillMaxWidth().weight(1f))
        } else if (snapshot?.canViewCards == true) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(snapshot?.members ?: emptyList(), key = { it.id }) { member ->
                    Card {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(member.photo, contentDescription = member.name, modifier = Modifier.size(84.dp).clip(RoundedCornerShape(14.dp)))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(member.name + if (member.verified) " ✓" else "", fontWeight = FontWeight.Bold)
                                Text(member.age.toString() + " · " + member.area.ifBlank { member.city }, style = MaterialTheme.typography.bodySmall)
                                member.distanceKm?.let { Text(it.toInt().toString() + " km away", style = MaterialTheme.typography.labelSmall) }
                                if (member.bio.isNotBlank()) Text(member.bio, maxLines = 2, style = MaterialTheme.typography.bodySmall)
                            }
                            Button(onClick = { scope.launch { try { val match = socialRepo.likeBack(member.id); if (match != null) onMatch(match) else message = "Like sent. You will match if they have liked you too." } catch (e: Exception) { message = e.message ?: "Could not send like." } } }) { Text("Like") }
                        }
                    }
                }
            }
        } else if (view == "cards") {
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("Nearby cards are a Premium feature", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("You can still explore approximate member areas on the map.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onUpgrade) { Text("Explore membership") }
            }
        }
    }
}

@Composable
private fun NearbyMap(snapshot: NearbySnapshot?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(8.0)
            controller.setCenter(GeoPoint(9.08, 8.67))
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier.clip(RoundedCornerShape(18.dp)), update = { map ->
        map.overlays.removeAll { it is Marker }
        val centerLat = snapshot?.centerLatitude
        val centerLon = snapshot?.centerLongitude
        if (centerLat != null && centerLon != null) {
            map.controller.setZoom(10.0)
            map.controller.setCenter(GeoPoint(centerLat, centerLon))
        }
        snapshot?.pins?.forEach { pin ->
            val marker = Marker(map)
            marker.position = GeoPoint(pin.latitude, pin.longitude)
            marker.title = pin.area.ifBlank { "Approximate member area" }
            marker.snippet = "Approximate area only"
            map.overlays.add(marker)
        }
        map.invalidate()
    })
    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose { mapView.onPause(); mapView.onDetach() }
    }
}
