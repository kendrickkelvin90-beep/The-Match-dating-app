package com.beyondthebinary.match

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beyondthebinary.match.auth.AuthSession
import com.beyondthebinary.match.auth.EditableMemberProfile
import com.beyondthebinary.match.auth.NativeProfileRepository

@Composable
fun NativeProfileEditor(session: AuthSession) {
    val repository = remember { NativeProfileRepository() }
    var displayName by remember(session.userId) { mutableStateOf("") }
    var bio by remember(session.userId) { mutableStateOf("") }
    var city by remember(session.userId) { mutableStateOf("") }
    var loading by remember(session.userId) { mutableStateOf(true) }
    var saving by remember(session.userId) { mutableStateOf(false) }
    var status by remember(session.userId) { mutableStateOf<String?>(null) }
    var error by remember(session.userId) { mutableStateOf(false) }

    LaunchedEffect(session.userId) {
        repository.load(session) { result ->
            loading = false
            result.onSuccess {
                displayName = it.displayName
                bio = it.bio
                city = it.city
            }.onFailure {
                status = it.message ?: "Your profile couldn't be loaded."
                error = true
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF171218))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Your profile", color = Color(0xFFD5B36A), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            if (loading) {
                CircularProgressIndicator(color = Color(0xFFD5B36A))
                Text("Loading your profile…", color = Color(0xFFAAA2A8), fontSize = 13.sp)
            } else {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it; status = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Display name") },
                    singleLine = true,
                    enabled = !saving
                )
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it; status = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("City") },
                    singleLine = true,
                    enabled = !saving
                )
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it; status = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("About you") },
                    minLines = 4,
                    maxLines = 6,
                    supportingText = { Text("${bio.length}/500") },
                    enabled = !saving
                )
                Button(
                    onClick = {
                        saving = true
                        status = null
                        error = false
                        repository.save(
                            session,
                            EditableMemberProfile(displayName, bio, city)
                        ) { result ->
                            saving = false
                            result.onSuccess { status = "Profile changes saved." }
                                .onFailure {
                                    status = it.message ?: "We couldn't save your changes."
                                    error = true
                                }
                        }
                    },
                    enabled = !saving && displayName.isNotBlank() && displayName.length <= 60 &&
                        bio.length <= 500 && city.length <= 100,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD5B36A),
                        contentColor = Color(0xFF09070A)
                    )
                ) {
                    if (saving) CircularProgressIndicator()
                    else Text("Save profile", fontWeight = FontWeight.SemiBold)
                }
            }
            if (!status.isNullOrBlank()) {
                Text(
                    status.orEmpty(),
                    color = if (error) Color(0xFFFF8A80) else Color(0xFFD5B36A),
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                "Your dating-lane assignment and orientation settings remain private.",
                color = Color(0xFFAAA2A8),
                fontSize = 12.sp
            )
            Text(
                "Profile photo uploads are being connected separately; no photo is changed by this screen.",
                color = Color(0xFFAAA2A8),
                fontSize = 12.sp
            )
        }
    }
}
