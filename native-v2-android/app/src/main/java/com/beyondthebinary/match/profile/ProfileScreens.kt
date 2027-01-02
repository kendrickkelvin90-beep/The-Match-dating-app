package com.beyondthebinary.match.profile

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

@Composable
fun DiscoverScreen(onProfile: () -> Unit) {
    com.beyondthebinary.match.discover.NativeDiscoverScreen(onProfile = onProfile)
}

@Composable
fun ProfileHomeScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onPhotos: () -> Unit,
    onVerification: () -> Unit,
    onPremium: () -> Unit = {},
    onSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val repository = remember { NativeProfileRepository(context) }
    val mediaRepository = remember { ProfileMediaRepository(context) }
    var mainPhotoUrl by remember { mutableStateOf<String?>(null) }
    var photoError by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf<MatchProfileData?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(retry) {
        busy = true
        error = ""
        try {
            profile = repository.load()
            try {
                mainPhotoUrl = mediaRepository.loadPhotos().firstOrNull()?.downloadUrl
                photoError = ""
            } catch (photoFailure: Exception) {
                mainPhotoUrl = null
                photoError = photoFailure.message ?: "Your profile photo could not load."
            }
        } catch (failure: Exception) {
            error = failure.message ?: "Couldn't load your profile."
        } finally {
            busy = false
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black)
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (busy) {
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(color = Color(0xFFFF2E93))
            Text("Loading your profile…", color = Color(0xFFA8A3A6), modifier = Modifier.padding(top = 12.dp))
        } else if (error.isNotBlank()) {
            Spacer(Modifier.height(24.dp))
            Text(error, color = Color(0xFFFFA0B2), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Button(onClick = { retry++ }, modifier = Modifier.padding(top = 12.dp)) { Text("Retry") }
        } else {
            val p = profile ?: MatchProfileData()
            val completionFields = listOf(
                p.displayName.isNotBlank(), p.age.isNotBlank(), p.city.isNotBlank(), p.bio.isNotBlank(),
                !mainPhotoUrl.isNullOrBlank(), p.interests.isNotEmpty(), p.languages.isNotBlank(), p.occupation.isNotBlank()
            )
            val completion = completionFields.count { it } * 100 / completionFields.size
            val initials = p.displayName.trim().take(1).uppercase().ifBlank { "?" }

            Box(
                Modifier.padding(top = 2.dp).size(104.dp)
                    .background(Brush.horizontalGradient(listOf(Color(0xFFE0143C), Color(0xFFFF2E93))), CircleShape)
                    .padding(4.dp).background(Color.Black, CircleShape).padding(4.dp).clip(CircleShape)
            ) {
                if (!mainPhotoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = mainPhotoUrl,
                        contentDescription = "Your main profile photo",
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(Color(0xFF1A0F14), CircleShape), contentAlignment = Alignment.Center) {
                        Text(initials, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    p.displayName.ifBlank { "Your profile" } + if (p.age.isNotBlank()) ", ${p.age}" else "",
                    color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold
                )
                if (p.isVerified) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF2E9BFF)), contentAlignment = Alignment.Center) {
                        Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Text(
                p.city.ifBlank { "Add your city" },
                color = Color(0xFFA8A3A6), fontSize = 14.sp,
                modifier = Modifier.padding(top = 3.dp)
            )

            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text("Profile $completion% complete", color = Color(0xFFA8A3A6), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1D191B))) {
                    Box(Modifier.fillMaxWidth(completion / 100f).fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(Color(0xFFE0143C), Color(0xFFFF2E93))), RoundedCornerShape(8.dp)))
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProfileQuickAction("Edit", Modifier.weight(1f), onEdit)
                ProfileQuickAction("Share", Modifier.weight(1f)) {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Join me on The Match: https://match.beyondthebinarymedia.online")
                    }
                    runCatching { context.startActivity(Intent.createChooser(share, "Share The Match")) }
                }
                ProfileQuickAction("Boost", Modifier.weight(1f), onPremium)
            }

            ProfileMenuRow("Complete your profile", "›", onEdit)
            ProfileMenuRow("My photos", "›", onPhotos)
            ProfileMenuRow("Verification", if (p.isVerified) "Verified" else "›", onVerification, verified = p.isVerified)
            ProfileMenuRow("Coins and Premium", "›", onPremium)
            ProfileMenuRow("Settings", "›", onSettings)

            if (photoError.isNotBlank()) {
                Text(photoError, color = Color(0xFFFFA0B2), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                Text("Retry photo", color = Color(0xFFFF2E93), fontSize = 13.sp,
                    modifier = Modifier.clickable { retry++ }.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun ProfileQuickAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0E0C0D))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProfileMenuRow(label: String, trailing: String, onClick: (() -> Unit)?, verified: Boolean = false) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(
                trailing,
                color = if (verified) Color(0xFF4DFFA8) else Color(0xFF6F696C),
                fontSize = if (verified) 13.sp else 24.sp,
                fontWeight = if (verified) FontWeight.SemiBold else FontWeight.Normal
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF151213)))
    }
}

private val profileInterestOptions = listOf(
    "Music", "Movies & TV", "Travel", "Food & cooking", "Fitness", "Gym", "Football", "Basketball",
    "Gaming", "Reading", "Art & design", "Photography", "Fashion", "Nature & hiking", "Dancing",
    "Nightlife", "Volunteering", "Technology", "Business", "Spirituality", "Pets", "Beach & outdoors",
    "Comedy", "Podcasts", "Cars", "Board games", "Live events", "Gardening", "Running", "Swimming",
    "Cycling", "Yoga", "Volleyball", "Tennis", "Badminton", "Boxing & martial arts", "Cooking & baking",
    "Street food", "Cafés", "Concerts & festivals", "Anime & manga", "Writing & poetry", "Languages",
    "Camping", "Road trips", "Fashion & beauty", "Home decor", "DIY & crafts", "History & museums",
    "Startups & entrepreneurship"
)

@Composable
private fun ProfileTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    number: Boolean = false,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        enabled = enabled,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default
    )
}

@Composable
private fun ProfileChoiceField(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(value.ifBlank { "Choose" }, maxLines = 1)
                    Text("⌄")
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false })
                }
            }
        }
    }
}

@Composable
private fun ProfileToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun EditProfileScreen(onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { NativeProfileRepository(context) }
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf(MatchProfileData()) }
    var loaded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        loading = true
        notice = ""
        try { profile = repository.load(); loaded = true }
        catch (failure: Exception) { notice = failure.message ?: "Couldn't load your profile." }
        loading = false
    }
    fun update(change: (MatchProfileData) -> MatchProfileData) { profile = change(profile) }
    val common = listOf("Prefer not to say", "Never", "Occasionally", "Socially", "Regularly")
    val activity = listOf("Prefer not to say", "Very active", "Moderately active", "Not very active")
    val pets = listOf("Prefer not to say", "Have pets", "Love pets", "Want pets", "Not for me")
    val children = listOf("Prefer not to say", "Have children", "Want children", "Do not want children", "Not sure")
    val intentions = listOf("Still figuring it out", "Long-term relationship", "Dating", "Friendship", "Casual dating", "Prefer not to say")
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack, enabled = !saving) { Text("Cancel") }
            Spacer(Modifier.width(10.dp))
            Text("Edit profile", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        if (loading) {
            CircularProgressIndicator()
            Text("Loading your saved details…")
        } else if (!loaded) {
            Text(notice, color = MaterialTheme.colorScheme.error)
            Button(onClick = { retry++ }) { Text("Retry") }
        } else {
            Text("STEP " + step + " OF 3", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..3).forEach { index ->
                    Box(Modifier.weight(1f).height(5.dp).background(if (index <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant))
                }
            }
            when (step) {
                1 -> {
                    Text("About you", style = MaterialTheme.typography.titleLarge)
                    Text("The basics members see on your profile.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ProfileTextField("Display name", profile.displayName, { update { p -> p.copy(displayName = it) } })
                    ProfileTextField("Age (18+)", profile.age, { update { p -> p.copy(age = it.filter(Char::isDigit).take(3)) } }, number = true)
                    ProfileTextField("Gender identity (set during registration)", profile.genderIdentity, {}, enabled = false)
                    ProfileTextField("Interested in (set during registration)", profile.interestedIn, {}, enabled = false)
                    ProfileChoiceField("Pronouns (optional)", profile.pronouns.ifBlank { "Don't show pronouns" }, listOf("Don't show pronouns", "she/her", "he/him", "they/them", "she/they", "he/they", "any pronouns", "use my name")) {
                        update { p -> p.copy(pronouns = if (it == "Don't show pronouns") "" else it) }
                    }
                    ProfileTextField("City", profile.city, { update { p -> p.copy(city = it) } })
                    ProfileTextField("About you", profile.bio, { update { p -> p.copy(bio = it) } }, singleLine = false)
                }
                2 -> {
                    Text("Your lifestyle", style = MaterialTheme.typography.titleLarge)
                    Text("Choose up to 10 interests. Lifestyle details stay private unless you enable sharing.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(profile.interests.size.toString() + " of 10 interests selected", color = if (profile.interests.size > 10) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    profileInterestOptions.forEach { option ->
                        val checked = profile.interests.contains(option)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checked,
                                enabled = checked || profile.interests.size < 10,
                                onCheckedChange = { selected ->
                                    update { p -> p.copy(interests = if (selected) (p.interests + option).distinct() else p.interests - option) }
                                }
                            )
                            Text(option)
                        }
                    }
                    ProfileChoiceField("Smoking", profile.smoking, common) { v -> update { it.copy(smoking = v) } }
                    ProfileChoiceField("Drinking", profile.drinking, common) { v -> update { it.copy(drinking = v) } }
                    ProfileChoiceField("Activity level", profile.activityLevel, activity) { v -> update { it.copy(activityLevel = v) } }
                    ProfileChoiceField("Pets", profile.pets, pets) { v -> update { it.copy(pets = v) } }
                    ProfileChoiceField("Children", profile.children, children) { v -> update { it.copy(children = v) } }
                    ProfileToggle("Show my selected interests", profile.shareInterests) { v -> update { it.copy(shareInterests = v) } }
                    ProfileToggle("Show my lifestyle details", profile.shareLifestyle) { v -> update { it.copy(shareLifestyle = v) } }
                }
                else -> {
                    Text("Your ideal connection", style = MaterialTheme.typography.titleLarge)
                    Text("Set preferences for the people you hope to meet. These preferences remain private.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ProfileChoiceField("Partner smoking", profile.partnerSmoking, listOf("any") + common) { v -> update { it.copy(partnerSmoking = v) } }
                    ProfileChoiceField("Partner drinking", profile.partnerDrinking, listOf("any") + common) { v -> update { it.copy(partnerDrinking = v) } }
                    ProfileChoiceField("Partner activity", profile.partnerActivity, listOf("any") + activity) { v -> update { it.copy(partnerActivity = v) } }
                    ProfileChoiceField("Partner pets", profile.partnerPets, listOf("any") + pets) { v -> update { it.copy(partnerPets = v) } }
                    ProfileChoiceField("Partner children", profile.partnerChildren, listOf("any") + children) { v -> update { it.copy(partnerChildren = v) } }
                    ProfileChoiceField("Relationship intention", profile.relationshipIntention, intentions) { v -> update { it.copy(relationshipIntention = v) } }
                    ProfileChoiceField("Preferred relationship intention", profile.partnerIntention, listOf("any") + intentions) { v -> update { it.copy(partnerIntention = v) } }
                    ProfileChoiceField("Communication style", profile.communicationStyle, listOf("Prefer not to say", "Deep conversations", "Humour and playful", "Quality time", "Acts of service", "Texting", "Phone or video calls")) { v -> update { it.copy(communicationStyle = v) } }
                    ProfileTextField("Languages (comma-separated, up to 8)", profile.languages, { update { p -> p.copy(languages = it) } })
                    ProfileChoiceField("Education", profile.educationLevel, listOf("Prefer not to say", "Secondary school", "Trade or professional training", "Undergraduate", "Graduate", "Postgraduate")) { v -> update { it.copy(educationLevel = v) } }
                    ProfileTextField("Occupation (optional)", profile.occupation, { update { p -> p.copy(occupation = it) } })
                    ProfileTextField("Music you enjoy", profile.favoriteMusic, { update { p -> p.copy(favoriteMusic = it) } })
                    ProfileTextField("Movies and shows you enjoy", profile.favoriteMovies, { update { p -> p.copy(favoriteMovies = it) } })
                    ProfileTextField("Favourite food", profile.favoriteFood, { update { p -> p.copy(favoriteFood = it) } })
                    ProfileToggle("Show these extra dating details", profile.shareProfileExtras) { v -> update { it.copy(shareProfileExtras = v) } }
                }
            }
            if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step > 1) OutlinedButton(onClick = { step-- }, modifier = Modifier.weight(1f), enabled = !saving) { Text("Back") }
                if (step < 3) Button(onClick = { step++ }, modifier = Modifier.weight(1f), enabled = !saving) { Text("Continue") }
                else Button(
                    onClick = {
                        saving = true
                        notice = ""
                        scope.launch {
                            try { repository.save(profile); onSaved() }
                            catch (failure: Exception) { notice = failure.message ?: "Could not save your profile." }
                            finally { saving = false }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !saving && profile.interests.size <= 10
                ) { Text(if (saving) "Saving…" else "Save profile") }
            }
        }
    }
}
