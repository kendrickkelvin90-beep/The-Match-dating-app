package com.beyondthebinary.match.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

@Composable
fun DiscoverScreen(onProfile: () -> Unit) {
    com.beyondthebinary.match.discover.NativeDiscoverScreen(onProfile = onProfile)
}

@Composable
fun ProfileHomeScreen(onBack: () -> Unit, onEdit: () -> Unit, onPhotos: () -> Unit, onVerification: () -> Unit) {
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
        } catch (failure: Exception) { error = failure.message ?: "Couldn't load your profile." }
        busy = false
    }
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Spacer(Modifier.width(12.dp))
            Text("My Profile", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        if (busy) {
            CircularProgressIndicator()
            Text("Loading your profile…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = { retry++ }) { Text("Retry") }
        } else {
            val p = profile ?: MatchProfileData()
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = mainPhotoUrl,
                        contentDescription = "Your main profile photo",
                        modifier = Modifier.size(88.dp).clip(androidx.compose.foundation.shape.CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(p.displayName.ifBlank { "Your profile" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    val details = listOf(
                        p.age.takeIf { it.isNotBlank() }?.let { it + " years" },
                        p.city.takeIf { it.isNotBlank() }
                    ).filterNotNull().joinToString(" · ")
                    Text(details.ifBlank { "Add your details to introduce yourself." }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.bio.isNotBlank()) Text(p.bio)
                    }
                }
            }
            if (photoError.isNotBlank()) {
                Text(photoError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { retry++ }) { Text("Retry photo") }
            }
            Button(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Edit profile") }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("My photos", style = MaterialTheme.typography.titleMedium)
                    Text("Manage up to seven private profile photos, choose your main photo and remove photos.")
                    Button(onClick = onPhotos, modifier = Modifier.fillMaxWidth()) { Text("Manage photos") }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Face verification", style = MaterialTheme.typography.titleMedium)
                    Text("Complete a private live-camera face scan and track its review status.")
                    Button(onClick = onVerification, modifier = Modifier.fillMaxWidth()) { Text("Open verification") }
                }
            }
        }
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
