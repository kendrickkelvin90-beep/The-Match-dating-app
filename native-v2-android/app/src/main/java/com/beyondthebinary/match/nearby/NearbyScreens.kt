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
import androidx.compose.foundation.clickable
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

@Composable
fun NearbyScreen(onBack: () -> Unit, onUpgrade: () -> Unit, onMatch: (MatchCelebrationData) -> Unit) {
    val context = LocalContext.current
    val repo = remember { NearbyRepository(context) }
    val scope = rememberCoroutineScope()
    var radius by remember { mutableIntStateOf(20) }
    var snapshot by remember { mutableStateOf<NearbySnapshot?>(null) }
    var center by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch {
            busy = true
            error = ""
            try {
                center = repo.refreshApproximateLocation()
                reload++
            } catch (e: Exception) {
                error = e.message ?: "Could not update your approximate area."
            } finally {
                busy = false
            }
        } else {
            error = "Approximate location permission was denied. Previously shared Nearby areas can still appear."
        }
    }

    LaunchedEffect(reload, radius) {
        busy = true
        error = ""
        try {
            snapshot = repo.load(radius, center)
        } catch (e: Exception) {
            error = e.message ?: "Nearby could not load."
        } finally {
            busy = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = "Nearby",
            color = androidx.compose.ui.graphics.Color.White,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold
        )

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(10, 20, 30, 50).forEach { km ->
                val selected = radius == km
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                if (selected) {
                                    listOf(
                                        androidx.compose.ui.graphics.Color(0xFFE0143C),
                                        androidx.compose.ui.graphics.Color(0xFFFF2E93)
                                    )
                                } else {
                                    listOf(
                                        androidx.compose.ui.graphics.Color(0xFF0E0C0D),
                                        androidx.compose.ui.graphics.Color(0xFF0E0C0D)
                                    )
                                }
                            ),
                            shape = RoundedCornerShape(50)
                        )
                        .clickable { radius = km },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$km km",
                        color = androidx.compose.ui.graphics.Color.White,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        if (busy) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = androidx.compose.ui.graphics.Color(0xFFFF2E93),
                trackColor = androidx.compose.ui.graphics.Color(0xFF21191D)
            )
        }

        if (error.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(error, color = androidx.compose.ui.graphics.Color(0xFFFF7B9A), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { reload++ }) {
                Text("Retry", color = androidx.compose.ui.graphics.Color(0xFFFF2E93))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            NearbyRadar(
                pins = snapshot?.pins.orEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .padding(horizontal = 2.dp)
            )
        }

        Text(
            text = "Approximate locations only",
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            color = androidx.compose.ui.graphics.Color(0xFFA8A3A6),
            style = MaterialTheme.typography.bodySmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun NearbyRadar(pins: List<NearbyPin>, modifier: Modifier = Modifier) {
    val pink = androidx.compose.ui.graphics.Color(0xFFFF2E93)
    val ring = androidx.compose.ui.graphics.Color(0xFF3A1A28)
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val radius = minOf(size.width, size.height) * 0.44f

        drawCircle(
            color = pink.copy(alpha = 0.045f),
            radius = radius,
            center = androidx.compose.ui.geometry.Offset(centerX, centerY)
        )
        listOf(1f, 2f / 3f, 1f / 3f).forEach { fraction ->
            drawCircle(
                color = ring,
                radius = radius * fraction,
                center = androidx.compose.ui.geometry.Offset(centerX, centerY),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
            )
        }

        // Plot only server-returned approximate member markers. Their exact coordinates
        // are deliberately not translated into screen positions.
        pins.forEachIndexed { index, pin ->
            val seed = pin.id.hashCode().toLong() * 1103515245L + 12345L
            val angle = ((seed ushr 8) % 6283L).toFloat() / 1000f
            val radial = 0.28f + (((seed ushr 20) % 600L).toFloat() / 1000f)
            val distance = radius * radial.coerceIn(0.28f, 0.88f)
            val x = centerX + kotlin.math.cos(angle) * distance
            val y = centerY + kotlin.math.sin(angle) * distance
            drawCircle(
                color = pink,
                radius = 6.dp.toPx(),
                center = androidx.compose.ui.geometry.Offset(x, y)
            )
        }

        drawCircle(
            color = androidx.compose.ui.graphics.Color.White,
            radius = 5.dp.toPx(),
            center = androidx.compose.ui.geometry.Offset(centerX, centerY)
        )
    }
}
