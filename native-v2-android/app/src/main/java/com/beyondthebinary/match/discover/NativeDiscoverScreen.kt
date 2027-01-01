package com.beyondthebinary.match.discover

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.beyondthebinary.match.social.MatchCelebrationData
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NativeDiscoverScreen(onProfile: () -> Unit, onNearby: () -> Unit = {}, onMatches: () -> Unit = {}, onLikes: () -> Unit = {}, onEvents: () -> Unit = {}, onNotifications: () -> Unit = {}, onMatch: (MatchCelebrationData) -> Unit = {}, previewSnapshot: DiscoverSnapshot? = null) {
    val context = LocalContext.current
    val repository = remember { NativeDiscoverRepository(context) }
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(previewSnapshot) }
    var loading by remember { mutableStateOf(previewSnapshot == null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var photoIndex by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    var showPreferences by remember { mutableStateOf(false) }
    var showLikesPanel by remember { mutableStateOf(false) }
    var showEventsPanel by remember { mutableStateOf(false) }
    var showStoryComposer by remember { mutableStateOf(false) }
    var selectedStoryUser by remember { mutableStateOf<DiscoverStory?>(null) }
    var skippedIds by remember { mutableStateOf(setOf<String>()) }
    var selectedDistance by remember { mutableIntStateOf(50) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var minAge by remember { mutableIntStateOf(18) }
    var maxAge by remember { mutableIntStateOf(79) }
    val animatedX by animateFloatAsState(dragX, label = "discover-card-drag")

    LaunchedEffect(reload) {
        if (previewSnapshot != null) {
            snapshot = previewSnapshot
            selectedDistance = previewSnapshot.distance
            minAge = previewSnapshot.minAge
            maxAge = previewSnapshot.maxAge
            loading = false
            busy = false
            return@LaunchedEffect
        }
        loading = true
        error = ""
        try {
            snapshot = repository.load()
            selectedDistance = snapshot?.distance ?: 50
            minAge = snapshot?.minAge ?: 18
            maxAge = snapshot?.maxAge ?: 79
            photoIndex = 0
        } catch (failure: Exception) {
            error = failure.message ?: "Discover couldn't load. Please try again."
        }
        loading = false
        busy = false
    }

    val person = snapshot?.people?.firstOrNull { it.id !in skippedIds }
    val photo = person?.let { current -> current.photos.getOrNull(photoIndex.coerceIn(0, (current.photos.size - 1).coerceAtLeast(0))) }
    val nextPhoto = person?.let { current -> current.photos.getOrNull(photoIndex + 1) }

    fun finishSwipe(like: Boolean, superLike: Boolean = false) {
        val current = person ?: return
        if (busy) return
        if (current.viewOnly) {
            if (like || superLike) {
                notice = "This profile is view-only. You can continue browsing."
            } else {
                skippedIds = skippedIds + current.id
                notice = ""
            }
            return
        }
        if (superLike && snapshot?.hasSuperLike != true) {
            notice = "Super Like is locked. Premium or a Super Like coin is required."
            return
        }
        busy = true
        notice = if (like) "Sending like…" else "Passing…"
        scope.launch {
            try {
                val matched = if (superLike) repository.superLike(current)
                    else if (like) repository.like(current)
                    else { repository.pass(current); false }
                if (matched) {
                    onMatch(repository.matchCelebration(current))
                } else {
                    notice = if (superLike) "Super Like sent!" else if (like) "Like sent!" else ""
                    reload++
                }
            } catch (failure: Exception) {
                notice = failure.message ?: "That action couldn't be completed. Please retry."
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("Discover", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Find your next connection", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onNotifications) { Text("Alerts") }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(68.dp).clickable { showStoryComposer = true }) {
                    Box(Modifier.size(64.dp).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Text("+", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("Add Story", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            items(snapshot?.stories ?: emptyList(), key = { it.userId }) { story ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(68.dp).clickable { selectedStoryUser = story }) {
                    AsyncImage(model = story.photoUrl, contentDescription = story.name, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp).clip(CircleShape))
                    Text(story.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEvents, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                Text("Events", maxLines = 1)
                Spacer(Modifier.width(5.dp))
                SmallCountBadge(snapshot?.eventsCount ?: 0)
            }
            OutlinedButton(onClick = onLikes, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                Text("Likes", maxLines = 1)
                Spacer(Modifier.width(5.dp))
                SmallCountBadge(snapshot?.likesCount ?: 0)
            }
            OutlinedButton(onClick = { showPreferences = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) { Text("Filters", maxLines = 1) }
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(10, 20, 30, 50, 20050).forEach { km ->
                val label = if (km == 20050) "Anywhere" else "$km km"
                FilterChip(
                    selected = selectedDistance == km,
                    onClick = {
                        if (km == 20050 && snapshot?.isPremium != true) {
                            notice = "Anywhere is available with Premium."
                        } else {
                            selectedDistance = km
                            scope.launch {
                                try {
                                    repository.saveDistance(km, snapshot?.preferences ?: org.json.JSONObject())
                                    reload++
                                } catch (failure: Exception) { notice = failure.message ?: "Couldn't save distance." }
                            }
                        }
                    },
                    label = { Text(if (km == 20050 && snapshot?.isPremium != true) "Anywhere 🔒" else label) }
                )
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(26.dp))) {
            when {
                loading -> DiscoverCardSkeleton()
                error.isNotBlank() -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { reload++ }) { Text("Retry") }
                }
                person == null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("You're all caught up", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("There are no eligible profiles available right now.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { reload++ }) { Text("Refresh Discover") }
                }
                person != null && photo != null -> {
                    Box(
                        Modifier.fillMaxSize().graphicsLayer { translationX = animatedX; rotationZ = (animatedX / 45f).coerceIn(-12f, 12f) }
                            .pointerInput(person.id, photoIndex) {
                                detectTapGestures { tap ->
                                    if (tap.x < size.width * .35f) photoIndex = (photoIndex - 1).coerceAtLeast(0)
                                    else if (tap.x > size.width * .65f) photoIndex = (photoIndex + 1).coerceAtMost(person.photos.lastIndex)
                                    else showInfo = true
                                }
                            }
                            .pointerInput(person.id) {
                                detectDragGestures(
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragX += amount.x
                                        dragY += amount.y
                                    },
                                    onDragEnd = {
                                        val x = dragX
                                        dragX = 0f
                                        dragY = 0f
                                        if (abs(x) > 105f) finishSwipe(x > 0)
                                    },
                                    onDragCancel = { dragX = 0f; dragY = 0f }
                                )
                            }
                            .background(Color.Black, RoundedCornerShape(26.dp))
                    ) {
                        AsyncImage(model = photo, contentDescription = person.name + " profile photo", contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)))
                        // Preload the next image without changing the visible photo.
                        if (nextPhoto != null) AsyncImage(model = nextPhoto, contentDescription = null,
                            modifier = Modifier.size(1.dp).align(Alignment.TopStart), alpha = 0f)
                        Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            person.photos.forEachIndexed { index, _ ->
                                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = if (index == photoIndex) .98f else .38f)))
                            }
                        }
                        if (dragX > 40) SwipeStamp("LIKE", Modifier.align(Alignment.TopStart).padding(22.dp), Color(0xFF68D391))
                        if (dragX < -40) SwipeStamp("PASS", Modifier.align(Alignment.TopEnd).padding(22.dp), Color(0xFFFF7373))
                        Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .93f)))).padding(horizontal = 18.dp, vertical = 20.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(person.name, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (person.verified) {
                                        Spacer(Modifier.width(7.dp))
                                        Text("✓", color = Color(0xFF8FD3FF), fontWeight = FontWeight.Black,
                                            modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = .18f)).padding(horizontal = 7.dp, vertical = 2.dp))
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(person.age.toString(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                                    Text(person.city, color = Color.White.copy(alpha = .88f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    person.distanceKm?.let { Text("· ${it.toInt()} km away", color = Color.White.copy(alpha = .88f), maxLines = 1) }
                                }
                                Text("Tap left or right to browse photos · Tap centre for details", color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    if (snapshot?.canRewind == true) {
                        scope.launch { try { repository.rewind(); reload++ } catch (failure: Exception) { notice = failure.message ?: "Couldn't rewind." } }
                    } else notice = "Rewind is included with eligible Match Plus tiers or Premium."
                },
                modifier = Modifier.size(40.dp), contentPadding = PaddingValues(0.dp), shape = CircleShape
            ) { Text("↶", style = MaterialTheme.typography.titleLarge) }
            Spacer(Modifier.width(14.dp))
            FloatingSwipeButton("×", 56, Color(0xFF292929), Color.White, "Pass", enabled = person != null && !busy) { finishSwipe(false) }
            Spacer(Modifier.width(12.dp))
            FloatingSwipeButton("✦", 48, Color(0xFFB68A43), Color.White, "Super Like", enabled = person != null && !busy && snapshot?.hasSuperLike == true) { finishSwipe(true, true) }
            Spacer(Modifier.width(12.dp))
            FloatingSwipeButton("♥", 64, Color(0xFFC99B4B), Color(0xFF211707), "Like", enabled = person != null && !busy && person?.viewOnly == false) { finishSwipe(true) }
        }

        if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
    }


    if (showLikesPanel || showEventsPanel) {
        val likesPanel = showLikesPanel
        ModalBottomSheet(onDismissRequest = { showLikesPanel = false; showEventsPanel = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (likesPanel) "People who like you" else "Community events", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(if (likesPanel) "${snapshot?.likesCount ?: 0} likes are waiting in your Likes inbox." else "${snapshot?.eventsCount ?: 0} published events are available in your community.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (likesPanel) "Your Likes inbox is part of the next native navigation connection." else "Event discovery keeps the existing community and event eligibility rules.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { showLikesPanel = false; showEventsPanel = false }, modifier = Modifier.fillMaxWidth()) { Text("Close") }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showInfo && person != null) {
        ModalBottomSheet(onDismissRequest = { showInfo = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(person.name + ", " + person.age, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (person.verified) Text("✓ Verified member", color = MaterialTheme.colorScheme.primary)
                Text(person.city + (person.distanceKm?.let { " · ${it.toInt()} km away" } ?: ""))
                Text(person.bio.ifBlank { "No introduction added yet." })
                Button(onClick = { showInfo = false }, modifier = Modifier.fillMaxWidth()) { Text("Close") }
            }
        }
    }

    if (showPreferences) {
        ModalBottomSheet(onDismissRequest = { showPreferences = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Discovery preferences", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Age range", style = MaterialTheme.typography.titleMedium)
                Text("Minimum age: $minAge")
                Slider(value = minAge.toFloat(), onValueChange = { minAge = it.toInt().coerceIn(18, maxAge) }, valueRange = 18f..maxAge.toFloat(), steps = (maxAge - 18 - 1).coerceAtLeast(0))
                Text("Maximum age: $maxAge")
                Slider(value = maxAge.toFloat(), onValueChange = { maxAge = it.toInt().coerceIn(minAge, if (snapshot?.isPremium == true) 99 else 79) }, valueRange = minAge.toFloat()..(if (snapshot?.isPremium == true) 99f else 79f))
                Text("Other eligibility, privacy and dating-lane preferences continue to be enforced by The Match's secure discovery service.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = {
                    scope.launch {
                        try {
                            val prefs = org.json.JSONObject(snapshot?.preferences?.toString() ?: "{}")
                                .put("minAge", minAge).put("maxAge", maxAge)
                            repository.saveDistance(selectedDistance, prefs)
                            showPreferences = false
                            reload++
                        } catch (failure: Exception) { notice = failure.message ?: "Couldn't save preferences." }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Save preferences") }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showStoryComposer) {
        StoryComposerDialog(
            onDismiss = { showStoryComposer = false },
            onPublished = { showStoryComposer = false; reload++ }
        )
    }
    selectedStoryUser?.let { story ->
        StoryViewerDialog(
            userId = story.userId,
            memberName = story.name,
            onDismiss = { selectedStoryUser = null; reload++ }
        )
    }
}

@Composable
private fun SmallCountBadge(count: Int) {
    if (count > 0) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
            Text(if (count > 99) "99+" else count.toString(), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SwipeStamp(label: String, modifier: Modifier, color: Color) {
    Text(label, modifier.border(3.dp, color, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 5.dp),
        color = color, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
}

@Composable
private fun FloatingSwipeButton(label: String, size: Int, background: Color, foreground: Color, description: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.size(size.dp).shadow(7.dp, CircleShape).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        shape = CircleShape, color = background, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .55f)),
        tonalElevation = 4.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = foreground.copy(alpha = if (enabled) 1f else .38f),
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DiscoverCardSkeleton() {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(
        Brush.verticalGradient(listOf(Color(0xFF28251F), Color(0xFF101010), Color(0xFF050505)))
    )) {
        Column(Modifier.align(Alignment.BottomStart).padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.fillMaxWidth(.58f).height(24.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = .13f)))
            Box(Modifier.fillMaxWidth(.34f).height(16.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = .10f)))
            Box(Modifier.fillMaxWidth(.78f).height(13.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = .08f)))
        }
        CircularProgressIndicator(Modifier.align(Alignment.Center).size(34.dp), color = Color(0xFFC9A24B), strokeWidth = 2.dp)
    }
}
