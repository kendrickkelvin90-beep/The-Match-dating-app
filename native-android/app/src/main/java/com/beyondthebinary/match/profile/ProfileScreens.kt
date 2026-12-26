package com.beyondthebinary.match.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.beyondthebinary.match.MatchLogo

private val ProfileGold = Color(0xFFD5B36A)
private val ProfileCream = Color(0xFFF5F0E8)
private val ProfileMuted = Color(0xFFAAA2A8)
private val ProfileSurface = Color(0xFF171218)

@Composable
fun NativeProfileSetupScreen(
    snapshot: ProfileSnapshot?,
    loading: Boolean,
    busy: Boolean,
    message: String?,
    isError: Boolean,
    onSave: (ProfileInput) -> Unit,
    onUploadPhoto: (android.net.Uri) -> Unit,
    onSetMainPhoto: (String) -> Unit,
    onDeletePhoto: (String) -> Unit,
    onReload: () -> Unit,
    onSignOut: () -> Unit
) {
    var displayName by rememberSaveable { mutableStateOf("") }
    var age by rememberSaveable { mutableStateOf("") }
    var city by rememberSaveable { mutableStateOf("") }
    var bio by rememberSaveable { mutableStateOf("") }
    var pronouns by rememberSaveable { mutableStateOf("") }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(snapshot?.profile?.id) {
        snapshot?.profile?.let { profile ->
            displayName = profile.displayName.takeUnless { it == "Member" }.orEmpty()
            age = profile.age?.toString().orEmpty()
            city = profile.city
            bio = profile.bio
            pronouns = profile.pronouns
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onUploadPhoto) }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            MatchLogo(modifier = Modifier.weight(1f), height = 84.dp)
            TextButton(onClick = onSignOut) { Text("Sign out", color = ProfileMuted) }
        }
        Text("Complete your profile", color = ProfileCream, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Add your details and at least two photos to start using The Match.", color = ProfileMuted, fontSize = 13.sp)

        if (loading) {
            CircularProgressIndicator(color = ProfileGold)
        } else {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(60); localError = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Display name") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = age,
                        onValueChange = { age = it.filter(Char::isDigit).take(3); localError = null },
                        modifier = Modifier.weight(0.32f),
                        singleLine = true,
                        label = { Text("Age") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it.take(100); localError = null },
                        modifier = Modifier.weight(0.68f),
                        singleLine = true,
                        label = { Text("City") }
                    )
                }
                OutlinedTextField(
                    value = snapshot?.profile?.genderIdentity.orEmpty(),
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth(),
                    enabled = false,
                    singleLine = true,
                    label = { Text("Gender identity") }
                )
                OutlinedTextField(
                    value = snapshot?.profile?.interestedIn.orEmpty(),
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth(),
                    enabled = false,
                    singleLine = true,
                    label = { Text("Interested in") }
                )
                OutlinedTextField(
                    value = pronouns,
                    onValueChange = { pronouns = it.take(40); localError = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Pronouns (optional)") }
                )
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(500); localError = null },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    label = { Text("About you") },
                    supportingText = { Text("${bio.length}/500", color = ProfileMuted) }
                )

                Text("Your photos", color = ProfileCream, fontWeight = FontWeight.SemiBold)
                Text("Choose at least two photos. Your main photo appears first.", color = ProfileMuted, fontSize = 12.sp)
                if (snapshot?.photos?.isNotEmpty() == true) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(snapshot.photos, key = { it.id }) { photo ->
                            PhotoTile(
                                photo = photo,
                                canDelete = snapshot.photos.size > 2,
                                busy = busy,
                                onMakeMain = { onSetMainPhoto(photo.id) },
                                onDelete = { onDeletePhoto(photo.id) }
                            )
                        }
                    }
                } else {
                    Text("No profile photos uploaded yet.", color = ProfileMuted, fontSize = 12.sp)
                }
                Button(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = !busy && (snapshot?.photos?.size ?: 0) < 7,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = ProfileSurface, contentColor = ProfileCream)
                ) { Text("Add a photo") }

                if (localError != null) {
                    Text(localError!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
                if (!message.isNullOrBlank()) {
                    Text(message, color = if (isError) MaterialTheme.colorScheme.error else ProfileGold, fontSize = 13.sp)
                }
            }

            Button(
                onClick = {
                    val parsedAge = age.toIntOrNull()
                    val input = ProfileInput(displayName, parsedAge ?: 0, city, bio, pronouns)
                    localError = input.validationError()
                    if (localError == null) onSave(input)
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ProfileGold, contentColor = Color(0xFF09070A))
            ) { Text(if (busy) "Saving…" else "Save profile", fontWeight = FontWeight.SemiBold) }

            if (snapshot?.isComplete == true) {
                Text("Your profile is complete.", color = ProfileGold, fontSize = 12.sp)
            } else {
                Text("You need complete details and two saved photos, including a main photo.", color = ProfileMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PhotoTile(
    photo: MemberProfilePhoto,
    canDelete: Boolean,
    busy: Boolean,
    onMakeMain: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.size(width = 132.dp, height = 190.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = ProfileSurface)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            AsyncImage(
                model = photo.downloadUrl,
                contentDescription = if (photo.position == 0) "Main profile photo" else "Profile photo ${photo.position + 1}",
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentScale = ContentScale.Crop
            )
            Text(if (photo.position == 0) "Main photo" else "Photo ${photo.position + 1}", color = ProfileCream, fontSize = 11.sp)
            if (photo.position != 0) {
                TextButton(onClick = onMakeMain, enabled = !busy) {
                    Text("Make main", color = ProfileGold, fontSize = 11.sp)
                }
            }
            if (canDelete) {
                TextButton(onClick = onDelete, enabled = !busy) {
                    Text("Delete", color = ProfileMuted, fontSize = 11.sp)
                }
            }
        }
    }
}
