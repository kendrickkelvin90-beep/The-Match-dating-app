package com.beyondthebinary.match

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beyondthebinary.match.auth.AuthSession
import com.beyondthebinary.match.auth.DiscoverProfile
import com.beyondthebinary.match.auth.SupabaseAuth

private val MemberGold = Color(0xFFD5B36A)
private val MemberCream = Color(0xFFF5F0E8)
private val MemberMuted = Color(0xFFAAA2A8)
private val MemberSurface = Color(0xFF171218)

@Composable
fun NativeMemberHomeScreen(
    session: AuthSession,
    auth: SupabaseAuth,
    onSignOut: () -> Unit
) {
    var profiles by remember(session.userId) { mutableStateOf<List<DiscoverProfile>>(emptyList()) }
    var loading by remember(session.userId) { mutableStateOf(false) }
    var actingOnProfile by remember(session.userId) { mutableStateOf<String?>(null) }
    var status by remember(session.userId) { mutableStateOf<String?>(null) }
    var selectedTab by remember(session.userId) { mutableStateOf("Discover") }

    fun refreshDiscover() {
        loading = true
        status = null
        auth.loadDiscoverProfiles(session) { result ->
            loading = false
            result.onSuccess {
                profiles = it
                if (it.isEmpty()) status = "There are no eligible profiles to show right now. Check back soon."
            }.onFailure {
                status = it.message ?: "Discover couldn't load. Please try again."
            }
        }
    }

    LaunchedEffect(session.userId) { refreshDiscover() }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF09070A)).padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("THE MATCH", color = MemberGold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(if (selectedTab == "Discover") "Discover" else "Your account", color = MemberCream, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onSignOut) { Text("Sign out", color = MemberMuted) }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Discover", "Profile").forEach { tab ->
                if (selectedTab == tab) {
                    Button(
                        onClick = { selectedTab = tab },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MemberGold, contentColor = Color(0xFF09070A))
                    ) { Text(tab) }
                } else {
                    OutlinedButton(onClick = { selectedTab = tab }, modifier = Modifier.weight(1f)) {
                        Text(tab, color = MemberCream)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (selectedTab == "Profile") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MemberSurface)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Account", color = MemberGold, fontWeight = FontWeight.SemiBold)
                    Text(session.email ?: "Email unavailable", color = MemberCream, fontSize = 17.sp)
                    Text("Your account is connected securely. Your private dating-lane assignment is never displayed here.", color = MemberMuted, fontSize = 13.sp)
                    Text("Profile editing and photo management are still being connected to the native app.", color = MemberMuted, fontSize = 13.sp)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("People you may connect with", color = MemberMuted, fontSize = 13.sp)
                TextButton(onClick = ::refreshDiscover, enabled = !loading && actingOnProfile == null) {
                    Text("Refresh", color = MemberGold)
                }
            }

            if (loading && profiles.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = MemberGold)
                    Spacer(Modifier.height(12.dp))
                    Text("Finding eligible profiles…", color = MemberMuted)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(profiles, key = { it.id }) { profile ->
                        DiscoverProfileCard(
                            profile = profile,
                            busy = actingOnProfile == profile.id,
                            onLike = {
                                actingOnProfile = profile.id
                                status = null
                                auth.likeProfile(session, profile.id) { result ->
                                    actingOnProfile = null
                                    result.onSuccess {
                                        profiles = profiles.filterNot { it.id == profile.id }
                                        status = "Like sent."
                                    }.onFailure {
                                        status = it.message ?: "We couldn't send that like."
                                    }
                                }
                            },
                            onPass = {
                                actingOnProfile = profile.id
                                status = null
                                auth.passProfile(session, profile.id) { result ->
                                    actingOnProfile = null
                                    result.onSuccess {
                                        profiles = profiles.filterNot { it.id == profile.id }
                                    }.onFailure {
                                        status = it.message ?: "We couldn't pass this profile."
                                    }
                                }
                            }
                        )
                    }
                }
            }

            if (!status.isNullOrBlank()) {
                Text(
                    status.orEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = if (status?.contains("couldn't", ignoreCase = true) == true) MaterialTheme.colorScheme.error else MemberGold,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun DiscoverProfileCard(
    profile: DiscoverProfile,
    busy: Boolean,
    onLike: () -> Unit,
    onPass: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MemberSurface)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    profile.displayName + (profile.age?.let { ", $it" } ?: ""),
                    modifier = Modifier.weight(1f),
                    color = MemberCream,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                if (profile.verified) {
                    Text("Verified", color = MemberGold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            val details = listOfNotNull(
                profile.genderIdentity,
                profile.city,
                profile.distanceKm?.let { String.format(java.util.Locale.getDefault(), "%.0f km away", it) }
            ).joinToString("  ·  ")
            if (details.isNotBlank()) Text(details, color = MemberMuted, fontSize = 12.sp)
            if (!profile.bio.isNullOrBlank()) {
                Text(profile.bio, color = MemberCream, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onPass, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("Pass", color = MemberCream)
                }
                Button(
                    onClick = onLike,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MemberGold, contentColor = Color(0xFF09070A))
                ) { Text(if (busy) "Saving…" else "Like", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
