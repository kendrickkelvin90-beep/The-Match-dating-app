package com.beyondthebinary.match.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState

private val CardShape = RoundedCornerShape(20.dp)
private val PillShape = RoundedCornerShape(28.dp)

@Composable
fun TheMatchTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Box(Modifier.fillMaxWidth().height(56.dp)) {
        Text(title, modifier = Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onBack != null) Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Text("←", color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp)
            }
        }
        Row(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Button(onClick = onClick, enabled = enabled, interactionSource = source, modifier = modifier.fillMaxWidth().height(52.dp), shape = PillShape,
        colors = ButtonDefaults.buttonColors(containerColor = if (pressed) MatchColors.GoldPressed else MatchColors.Gold, contentColor = MatchColors.LightText, disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant, disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().height(52.dp), shape = PillShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun MatchTextField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, error: String? = null, placeholder: String? = null) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 6.dp))
        val outline = if (!error.isNullOrBlank()) MaterialTheme.colorScheme.error else Color.Transparent
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true,
            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
            modifier = Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(if (outline == Color.Transparent) 0.dp else 1.dp, outline, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 16.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty() && !placeholder.isNullOrBlank()) Text(placeholder, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inner()
                }
            }
        )
        if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceChipGroup(options: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val active = option == selected
            Surface(onClick = { onSelect(option) }, shape = PillShape,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))) {
                Text(option, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun MatchListRow(title: String, subtitle: String? = null, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title.ifBlank { " " }, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
fun MatchCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = modifier.fillMaxWidth(), shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun MatchAvatar(initials: String, modifier: Modifier = Modifier, size: Dp = 52.dp, verified: Boolean = false) {
    Box(modifier.size(size).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Text(initials.ifBlank { "M" }.take(2).uppercase(), color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (verified) Box(Modifier.align(Alignment.BottomEnd).size(14.dp).background(MatchColors.Success, CircleShape).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape))
    }
}

@Composable
fun MatchBadge(text: String, modifier: Modifier = Modifier, positive: Boolean = false) {
    val isLight = MaterialTheme.colorScheme.background == MatchColors.LightBackground
    val badgeTextColor = when {
        positive && isLight -> MatchColors.LightSuccess
        positive -> MatchColors.Success
        isLight -> MatchColors.LightGoldPressed
        else -> MatchColors.Gold
    }
    Surface(modifier, shape = PillShape, color = if (positive) MatchColors.Success.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)) {
        Text(text, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = badgeTextColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun MatchSkeleton(modifier: Modifier = Modifier, height: Dp = 18.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
}

@Composable
fun EmptyState(icon: String, title: String, message: String, buttonText: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(icon, fontSize = 34.sp, color = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        PrimaryButton(buttonText, onClick)
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Something went wrong", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
        Text(message.ifBlank { "Please try again." }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        SecondaryButton("Retry", onRetry)
    }
}

@Composable
fun BottomNavBar(selected: String, onSelect: (String) -> Unit, badges: Map<String, Int> = emptyMap()) {
    val items = listOf("Home" to "⌂", "Nearby" to "⌖", "Matches" to "♡", "Messages" to "✉", "Profile" to "◉")
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
        items.forEach { item ->
            NavigationBarItem(selected = selected == item.first, onClick = { onSelect(item.first) },
                icon = { BadgedBox(badge = { val count = badges[item.first] ?: 0; if (count > 0) Badge { Text(count.coerceAtMost(99).toString(), fontSize = 14.sp) } }) { Text(item.second, fontSize = 22.sp) } },
                label = { Text(item.first, fontSize = 14.sp, maxLines = 1) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchBottomSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) { content() }
}

@Composable
fun MatchDialog(title: String, message: String, confirmText: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
        text = { Text(message, fontSize = 14.sp) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", fontSize = 14.sp) } },
        containerColor = MaterialTheme.colorScheme.surface, titleContentColor = MaterialTheme.colorScheme.onSurface, textContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun MatchToast(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Snackbar(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface, action = {
        if (!actionLabel.isNullOrBlank() && onAction != null) TextButton(onClick = onAction) { Text(actionLabel, fontSize = 14.sp) }
    }) { Text(message.ifBlank { " " }, fontSize = 14.sp) }
}

@Composable
fun MatchComponentGallery() {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TheMatchTopBar("Design system", onBack = {})
        SectionHeader("The Match", "A warm, considered space to connect.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MatchAvatar("KM", verified = true)
            Column(Modifier.weight(1f)) { Text("Kelvin", fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text("Your profile", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            MatchBadge("Verified", positive = true)
        }
        PrimaryButton("Continue", {})
        SecondaryButton("Learn more", {})
        MatchTextField("Display name", "Kelvin", {}, placeholder = "Your name")
        MatchTextField("Email address", "kelvin@example.com", {}, error = "Enter a valid email address")
        ChoiceChipGroup(listOf("10 km", "20 km", "30 km", "50 km", "Anywhere"), "20 km", {})
        SectionHeader("Your connections", "A little detail goes a long way.")
        MatchCard { Text("A thoughtful connection", fontSize = 20.sp, fontWeight = FontWeight.Bold); Text("Rounded surfaces, calm spacing and clear hierarchy.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        MatchListRow("New message", "You have a new message", leading = { MatchAvatar("A", size = 44.dp) }, trailing = { MatchBadge("2") })
        MatchSkeleton(height = 24.dp)
        EmptyState("♡", "No matches yet", "Your next connection could be just around the corner.", "Explore profiles", {})
        ErrorState("We couldn't load this right now.", {})
        MatchCard { SectionHeader("Bottom sheet", "Rounded modal surface with a drag handle and dismiss gesture.") }
        MatchCard { SectionHeader("Dialog", "Clear title, concise message and two explicit actions.") }
        BottomNavBar("Home", {}, mapOf("Messages" to 2, "Matches" to 1))
        MatchToast("Your changes have been saved.", "Undo", {})
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "The Match · Dark", widthDp = 360, heightDp = 1800, fontScale = 1.3f, showBackground = true)
@Composable private fun MatchGalleryDarkPreview() { MatchTheme(darkTheme = true) { MatchComponentGallery() } }

@androidx.compose.ui.tooling.preview.Preview(name = "The Match · Light", widthDp = 360, heightDp = 1800, fontScale = 1.3f, showBackground = true)
@Composable private fun MatchGalleryLightPreview() { MatchTheme(darkTheme = false) { MatchComponentGallery() } }


@androidx.compose.ui.tooling.preview.Preview(name = "Bottom sheet · Dark", widthDp = 360, heightDp = 800, showBackground = true)
@Composable private fun MatchBottomSheetDarkPreview() {
    MatchTheme(darkTheme = true) {
        MatchBottomSheet(onDismiss = {}) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader("A little more detail", "This is the native bottom-sheet treatment.")
                PrimaryButton("Done", {})
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Dialog · Dark", widthDp = 360, heightDp = 800, showBackground = true)
@Composable private fun MatchDialogDarkPreview() {
    MatchTheme(darkTheme = true) { MatchDialog("Discard changes?", "Your unsaved changes will be lost.", "Discard", {}, {}) }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Bottom sheet · Light", widthDp = 360, heightDp = 800, showBackground = true)
@Composable private fun MatchBottomSheetLightPreview() {
    MatchTheme(darkTheme = false) {
        MatchBottomSheet(onDismiss = {}) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader("A little more detail", "This is the native bottom-sheet treatment.")
                PrimaryButton("Done", {})
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Dialog · Light", widthDp = 360, heightDp = 800, showBackground = true)
@Composable private fun MatchDialogLightPreview() {
    MatchTheme(darkTheme = false) { MatchDialog("Discard changes?", "Your unsaved changes will be lost.", "Discard", {}, {}) }
}
