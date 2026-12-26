package com.beyondthebinary.match

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.beyondthebinary.match.auth.AuthSession
import com.beyondthebinary.match.auth.NativeProfilePhoto
import com.beyondthebinary.match.auth.NativeProfilePhotoRepository

@Composable
fun NativeProfilePhotoManager(session: AuthSession) {
    val context = LocalContext.current
    val repository = remember(session.userId) { NativeProfilePhotoRepository(context.applicationContext) }
    var photos by remember(session.userId) { mutableStateOf<List<NativeProfilePhoto>>(emptyList()) }
    var loading by remember(session.userId) { mutableStateOf(true) }
    var uploading by remember(session.userId) { mutableStateOf(false) }
    var selectedMain by remember(session.userId) { mutableStateOf<String?>(null) }
    var status by remember(session.userId) { mutableStateOf<String?>(null) }
    var isError by remember(session.userId) { mutableStateOf(false) }

    fun refresh() {
        loading = true
        repository.load(session) { result ->
            loading = false
            result.onSuccess {
                photos = it
                selectedMain = it.firstOrNull()?.id
            }.onFailure {
                status = it.message ?: "Your photos couldn't be loaded."
                isError = true
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            uploading = true
            status = "Uploading and checking your photo…"
            isError = false
            repository.upload(session, uri) { result ->
                uploading = false
                result.onSuccess {
                    status = "Photo added to your profile."
                    refresh()
                }.onFailure {
                    status = it.message ?: "The photo couldn't be uploaded."
                    isError = true
                }
            }
        }
    }

    LaunchedEffect(session.userId) { refresh() }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF171218))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Profile photos", color = Color(0xFFD5B36A), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text("${photos.size}/7", color = Color(0xFFD5B36A), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            Text("Add up to seven JPG, PNG or WebP photos. Each photo can be up to 5 MB and is checked before storage.", color = Color(0xFFAAA2A8), fontSize = 12.sp)
            if (loading) {
                CircularProgressIndicator(color = Color(0xFFD5B36A))
            } else if (photos.isEmpty()) {
                Text("No profile photos yet.", color = Color(0xFFF5F0E8), fontSize = 13.sp)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(photos, key = { it.id }) { photo ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (photo.downloadUrl != null) {
                                AsyncImage(
                                    model = photo.downloadUrl,
                                    contentDescription = if (photo.position == 0) "Main profile photo" else "Profile photo",
                                    modifier = Modifier.size(116.dp).clip(RoundedCornerShape(14.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Card(modifier = Modifier.size(116.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF29212A))) {
                                    Text("Photo unavailable", color = Color(0xFFAAA2A8), fontSize = 11.sp)
                                }
                            }
                            if (photo.position == 0) {
                                Text("Main photo", color = Color(0xFFD5B36A), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        selectedMain = photo.id
                                        repository.setMain(session, photo.id) { result ->
                                            result.onSuccess {
                                                status = "Main photo updated."
                                                isError = false
                                                refresh()
                                            }.onFailure {
                                                status = it.message ?: "Main photo couldn't be changed."
                                                isError = true
                                            }
                                        }
                                    },
                                    enabled = !uploading && selectedMain != photo.id
                                ) { Text("Make main", fontSize = 10.sp) }
                            }
                        }
                    }
                }
            }
            Button(
                onClick = { photoPicker.launch("image/*") },
                enabled = !uploading && photos.size < 7,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD5B36A),
                    contentColor = Color(0xFF09070A)
                )
            ) {
                if (uploading) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF09070A))
                else Text(if (photos.size >= 7) "Photo limit reached" else "Add a photo", fontWeight = FontWeight.SemiBold)
            }
            if (!status.isNullOrBlank()) {
                Text(status.orEmpty(), color = if (isError) Color(0xFFFF8A80) else Color(0xFFD5B36A), fontSize = 12.sp)
            }
            Text(
                "Photos are private in storage. Access is authorized by the existing member-photo visibility rules. Photo removal is not enabled until a safe storage-and-record deletion flow is verified.",
                color = Color(0xFFAAA2A8),
                fontSize = 11.sp
            )
        }
    }
}
