package com.beyondthebinary.match.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beyondthebinary.match.security.EncryptedSessionStore

private val MorePink = Color(0xFFFF2E93)
private val MoreRed = Color(0xFFE0143C)
private val MoreMuted = Color(0xFFA8A3A6)
private val MoreCard = Color(0xFF0E0C0D)
private val MoreLine = Color(0xFF262224)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAccount: () -> Unit,
    onCoins: () -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("match_native_settings", android.content.Context.MODE_PRIVATE) }
    var notifications by remember { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }
    var dialog by remember { mutableStateOf("") }
    var signingOut by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoreBackButton(onBack)
            Text("Settings", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 12.dp))
        }
        SettingsGroup {
            SettingsRow("Account", "Manage your profile and account", "◉", onClick = onAccount)
            SettingsRow("Notifications", "Notification preference on this device", "♧", trailing = {
                Switch(checked = notifications, onCheckedChange = {
                    notifications = it
                    prefs.edit().putBoolean("notifications_enabled", it).apply()
                }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                    checkedTrackColor = MorePink, uncheckedThumbColor = MoreMuted))
            })
            SettingsRow("Privacy & Safety", "Privacy controls and safety information", "⌑",
                onClick = { dialog = "Privacy & Safety" })
            SettingsRow("Blocked members", "Review members you've blocked", "⊘",
                onClick = { dialog = "Blocked members" })
        }
        SettingsGroup {
            SettingsRow("Payments", "Coins and Premium", "▤", onClick = onCoins)
            SettingsRow("Support", "Get help with The Match", "✉", onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://match.beyondthebinarymedia.online")))
                }
            })
            SettingsRow("About", "The Match · Native app", "ⓘ", onClick = { dialog = "About The Match" })
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { dialog = "Sign out" },
            enabled = !signingOut,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) { Text(if (signingOut) "Signing out…" else "Log out") }
        OutlinedButton(
            onClick = { dialog = "Delete my account" },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF5C7A))
        ) { Text("Delete my account") }
        Text("Account deletion is not available in this preview. No account data will be changed here.",
            color = MoreMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 18.dp))
    }

    if (dialog.isNotBlank()) {
        val title = dialog
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(title) },
            text = {
                Text(when (title) {
                    "Sign out" -> "Sign out of The Match on this device? Your account and profile will not be deleted."
                    "Delete my account" -> "Account deletion is not available from this preview. Your account has not been changed."
                    "Privacy & Safety" -> "Your privacy and safety controls remain available through the existing account services. No privacy settings are changed by this screen."
                    "Blocked members" -> "Your existing block records are not modified here. The blocked-member manager is not yet available in this preview."
                    else -> "The Match is your dating app. This is the native Android preview."
                })
            },
            confirmButton = {
                if (title == "Sign out") {
                    TextButton(enabled = !signingOut, onClick = {
                        signingOut = true
                        runCatching { EncryptedSessionStore(context).clear() }
                            .onSuccess { dialog = ""; onSignedOut() }
                            .onFailure { dialog = "Sign out failed: ${it.message.orEmpty()}" }
                        signingOut = false
                    }) { Text("Sign out", color = MorePink) }
                } else TextButton(onClick = { dialog = "" }) { Text("Close") }
            },
            dismissButton = {
                if (title == "Sign out") TextButton(onClick = { dialog = "" }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CoinsPremiumScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var showNotice by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoreBackButton(onBack)
            Text("Coins & ", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 12.dp))
            Text("Premium", color = MorePink, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF4D0A1F), Color(0xFFA8106A))))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Your coin balance", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
            Text("—", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold)
            Text("Balance display and coin purchases aren't connected in this preview.",
                color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
        }
        Text("Premium", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MoreCard).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            PremiumBenefit("See who likes you")
            PremiumBenefit("Online now filter")
            PremiumBenefit("Read receipts")
            PremiumBenefit("Unlimited rewinds")
        }
        Button(
            onClick = {
                showNotice = true
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://match.beyondthebinarymedia.online")))
                }
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MorePink, contentColor = Color.White),
            shape = RoundedCornerShape(50)
        ) { Text("Manage Premium", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        Text("Membership status and payments are managed by the existing Match account service. No purchase is made inside this preview.",
            color = MoreMuted, fontSize = 12.sp)
        if (showNotice) Text("Opening The Match account site…", color = MorePink, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PremiumBenefit(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("✓", color = MorePink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White, fontSize = 15.sp)
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MoreCard)
            .padding(horizontal = 15.dp),
        content = content
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    icon: String,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 68.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1F0A13)),
                contentAlignment = Alignment.Center) {
                Text(icon, color = MorePink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = MoreMuted, fontSize = 11.sp)
            }
            if (trailing != null) trailing() else Text("›", color = MoreMuted, fontSize = 24.sp)
        }
        HorizontalDivider(color = MoreLine, thickness = 1.dp)
    }
}

@Composable
private fun MoreBackButton(onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF120F10))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text("‹", color = Color.White, fontSize = 30.sp) }
}
