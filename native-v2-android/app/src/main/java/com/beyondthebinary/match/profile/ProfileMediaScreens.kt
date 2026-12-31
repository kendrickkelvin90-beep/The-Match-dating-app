package com.beyondthebinary.match.profile

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executor

@Composable
fun MyPhotosScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { ProfileMediaRepository(context) }
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<ProfilePhotoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    fun reportError(text: String) { message = text; isError = true }
    fun refresh() {
        scope.launch {
            loading = true
            try {
                photos = repository.loadPhotos()
                loadFailed = false
                message = ""
                isError = false
            } catch (error: Exception) {
                loadFailed = true
                reportError(error.message ?: "Your photos couldn't be loaded.")
            } finally { loading = false }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 7)
    ) { selected ->
        if (selected.isNotEmpty()) {
            if (selected.size > 7 - photos.size) {
                reportError("You can add only " + (7 - photos.size) + " more photo(s).")
            } else {
                scope.launch {
                    busy = true
                    message = "Uploading and checking your photos…"
                    isError = false
                    try {
                        selected.forEachIndexed { index, uri ->
                            repository.addPhoto(uri)
                            message = "Added " + (index + 1) + " of " + selected.size + " photo(s)…"
                        }
                        refreshKey++
                        message = "Your photos have been updated."
                    } catch (error: Exception) {
                        reportError(error.message ?: "A photo couldn't be uploaded.")
                    } finally { busy = false }
                }
            }
        }
    }

    LaunchedEffect(refreshKey) { refresh() }

    Column(
        Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Spacer(Modifier.size(10.dp))
            Text("My photos", style = MaterialTheme.typography.headlineMedium)
        }
        Text("Add up to seven JPG, PNG or WebP photos. Each photo must be 5 MB or smaller and is checked before storage.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(photos.size.toString() + " of 7 photos", color = MaterialTheme.colorScheme.primary)
        if (loading) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (loadFailed && photos.isEmpty()) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Your photos couldn't be loaded. Check your connection and retry.")
                    OutlinedButton(onClick = { refreshKey++ }) { Text("Retry loading photos") }
                }
            }
        } else if (photos.isEmpty()) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Text("No profile photos yet. Add your main photo and one additional photo to complete your profile.", Modifier.padding(18.dp))
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(photos, key = { it.id }) { photo ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = photo.downloadUrl,
                                contentDescription = if (photo.position == 0) "Main profile photo" else "Profile photo " + (photo.position + 1),
                                modifier = Modifier.size(104.dp).clip(RoundedCornerShape(14.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(if (photo.position == 0) "Main photo · 1" else "Photo " + (photo.position + 1), style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        enabled = !busy && photo.position > 0,
                                        onClick = {
                                            val index = photos.indexOfFirst { it.id == photo.id }
                                            if (index > 0) {
                                                val target = photos.toMutableList()
                                                val previous = target[index - 1]
                                                target[index - 1] = target[index]
                                                target[index] = previous
                                                scope.launch {
                                                    busy = true
                                                    message = "Changing photo order…"
                                                    isError = false
                                                    try {
                                                        repository.reorderPhotos(target)
                                                        photos = repository.loadPhotos()
                                                        message = "Photo moved up."
                                                    } catch (error: Exception) {
                                                        runCatching { photos = repository.loadPhotos() }
                                                        reportError(error.message ?: "Couldn't move this photo.")
                                                    } finally { busy = false }
                                                }
                                            }
                                        }
                                    ) { Text("↑ Up") }
                                    OutlinedButton(
                                        enabled = !busy && photo.position < photos.lastIndex,
                                        onClick = {
                                            val index = photos.indexOfFirst { it.id == photo.id }
                                            if (index >= 0 && index < photos.lastIndex) {
                                                val target = photos.toMutableList()
                                                val next = target[index + 1]
                                                target[index + 1] = target[index]
                                                target[index] = next
                                                scope.launch {
                                                    busy = true
                                                    message = "Changing photo order…"
                                                    isError = false
                                                    try {
                                                        repository.reorderPhotos(target)
                                                        photos = repository.loadPhotos()
                                                        message = "Photo moved down."
                                                    } catch (error: Exception) {
                                                        runCatching { photos = repository.loadPhotos() }
                                                        reportError(error.message ?: "Couldn't move this photo.")
                                                    } finally { busy = false }
                                                }
                                            }
                                        }
                                    ) { Text("↓ Down") }
                                }
                                if (photo.position != 0) {
                                    OutlinedButton(
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                try {
                                                    repository.makeMain(photo.id)
                                                    photos = repository.loadPhotos()
                                                    message = "Main photo updated."
                                                    isError = false
                                                } catch (error: Exception) {
                                                    runCatching { photos = repository.loadPhotos() }
                                                    reportError(error.message ?: "Couldn't change your main photo.")
                                                } finally { busy = false }
                                            }
                                        }
                                    ) { Text("Make main") }
                                }
                                OutlinedButton(
                                    enabled = !busy && photos.size > 2,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            try {
                                                repository.deletePhoto(photo)
                                                photos = repository.loadPhotos()
                                                message = "Photo deleted."
                                                isError = false
                                            } catch (error: Exception) { reportError(error.message ?: "Couldn't delete this photo.") }
                                            finally { busy = false }
                                        }
                                    }
                                ) { Text(if (photos.size <= 2) "Keep at least 2" else "Delete photo") }
                            }
                        }
                    }
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Button(
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            enabled = !busy && !loading && !loadFailed && photos.size < 7,
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) { Text(if (busy) "Please wait…" else if (photos.size >= 7) "Photo limit reached" else "Choose photos") }
        Text("Use Up and Down to arrange all seven positions. Your first photo is your main photo. At least two photos must remain on your profile.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FaceVerificationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { ProfileMediaRepository(context) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(FaceVerificationStatus("loading", "Checking your verification status…")) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var cameraOpen by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf<ByteArray?>(null) }
    var message by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }

    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraOpen = true else message = "Camera permission is required. Allow camera access in Android settings, then try again."
    }

    LaunchedEffect(refresh) {
        loading = true
        try { status = repository.loadVerificationStatus() }
        catch (error: Exception) { status = FaceVerificationStatus("error", error.message ?: "Couldn't load verification status.") }
        finally { loading = false }
    }

    if (cameraOpen) {
        FaceScanCamera(
            onCaptured = { bytes -> captured = bytes; cameraOpen = false },
            onClose = { cameraOpen = false },
            onError = { message = it }
        )
        return
    }

    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Spacer(Modifier.size(10.dp))
            Text("Face verification", style = MaterialTheme.typography.headlineMedium)
        }
        Text("Your live face scan is reviewed privately by The Match team and is never shown on your profile.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (loading) CircularProgressIndicator()
        else Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when (status.state) {
                        "approved" -> "Approved"
                        "pending" -> "Pending"
                        "rejected" -> "Rejected"
                        "error" -> "Status unavailable"
                        else -> "Not submitted"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = when (status.state) {
                        "approved" -> Color(0xFF58B889)
                        "rejected" -> MaterialTheme.colorScheme.error
                        "pending" -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(status.message)
            }
        }
        if (captured != null) {
            val bitmap = remember(captured) { captured?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() } }
            if (bitmap != null) Image(bitmap, contentDescription = "Cropped face scan preview", modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Fit)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { captured = null; cameraOpen = true }, modifier = Modifier.weight(1f)) { Text("Retake") }
                Button(
                    onClick = {
                        val bytes = captured ?: return@Button
                        scope.launch {
                            busy = true
                            message = "Submitting your face scan…"
                            try {
                                repository.submitVerification(bytes)
                                captured = null
                                status = FaceVerificationStatus("pending", "Your face scan has been submitted and is under review.")
                                message = "Submitted successfully."
                            } catch (error: Exception) {
                                message = error.message ?: "Submission failed. Please try again."
                            } finally { busy = false; refresh++ }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) { Text(if (busy) "Submitting…" else "Submit") }
            }
        } else if (status.state == "error") {
            OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Retry status check") }
        } else if (status.state != "approved" && status.state != "pending") {
            Text("Centre your face in the oval. Remove sunglasses and filters, and use good lighting.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = {
                    message = ""
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        cameraOpen = true
                    } else cameraPermission.launch(Manifest.permission.CAMERA)
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text(if (status.state == "rejected") "Start a new face scan" else "Start live face scan") }
        }
        if (message.isNotBlank()) Text(
            message,
            color = if (status.state == "pending" && !busy && message.contains("success", ignoreCase = true))
                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
        if (status.state == "rejected") OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Refresh status") }
    }
}

@Composable
private fun FaceScanCamera(
    onCaptured: (ByteArray) -> Unit,
    onClose: () -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val cameraExecutor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    var ready by remember { mutableStateOf(false) }
    var taking by remember { mutableStateOf(false) }
    var brighten by remember { mutableStateOf(true) }
    var cameraError by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        val listener = Runnable {
            if (!disposed) {
                try {
                    provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    provider?.unbindAll()
                    provider?.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, imageCapture)
                    ready = true
                } catch (error: Exception) {
                    cameraError = "The front camera couldn't be opened. Check camera permission and try again."
                    onError(cameraError)
                }
            }
        }
        future.addListener(listener, mainExecutor)
        onDispose {
            disposed = true
            ready = false
            provider?.unbindAll()
            cameraExecutor.shutdown()
        }
    }

    DisposableEffect(brighten) {
        val activity = context as? Activity
        val window = activity?.window
        val original = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (brighten && window != null) {
            val params = window.attributes
            params.screenBrightness = 1f
            window.attributes = params
        }
        onDispose {
            if (window != null) {
                val params = window.attributes
                params.screenBrightness = original
                window.attributes = params
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val ovalWidth = size.width * 0.68f
            val ovalHeight = size.height * 0.57f
            val left = (size.width - ovalWidth) / 2f
            val top = (size.height - ovalHeight) / 2f
            drawOval(
                color = Color(0xFFC9A24B),
                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                size = androidx.compose.ui.geometry.Size(ovalWidth, ovalHeight),
                style = Stroke(width = 3.dp.toPx())
            )
        }
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Centre your face in the oval", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Brighten screen", color = Color.White)
                Switch(checked = brighten, onCheckedChange = { brighten = it })
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (cameraError.isNotBlank()) Text(cameraError, color = Color(0xFFFF8A80))
            Button(
                onClick = {
                    if (!ready || taking) return@Button
                    taking = true
                    cameraError = ""
                    val previewRatio = if (previewView.height > 0) previewView.width.toFloat() / previewView.height.toFloat() else 0.5f
                    val file = File(context.cacheDir, "match-face-scan-" + System.currentTimeMillis() + ".jpg")
                    val options = ImageCapture.OutputFileOptions.Builder(file).build()
                    imageCapture.takePicture(options, cameraExecutor, object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            try {
                                val bytes = cropFaceOval(file, previewRatio)
                                file.delete()
                                mainExecutor.execute { taking = false; onCaptured(bytes) }
                            } catch (error: Exception) {
                                file.delete()
                                mainExecutor.execute {
                                    taking = false
                                    cameraError = error.message ?: "Could not prepare the captured scan. Please try again."
                                    onError(cameraError)
                                }
                            }
                        }
                        override fun onError(exception: ImageCaptureException) {
                            mainExecutor.execute {
                                taking = false
                                cameraError = "Capture failed. Please check the camera and try again."
                                onError(cameraError)
                            }
                        }
                    })
                },
                enabled = ready && !taking,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (cameraError.isNotBlank()) "Camera unavailable" else if (!ready) "Opening camera…" else if (taking) "Capturing…" else "Capture face scan") }
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}

private fun cropFaceOval(file: File, previewAspectRatio: Float): ByteArray {
    // Downsample the camera's full-resolution JPEG before decoding to avoid
    // excessive memory use on mid-range phones.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1800) sample *= 2
    val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
        ?: throw IllegalStateException("The camera image could not be read.")
    val orientation = ExifInterface(file.absolutePath).getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL
    )
    val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    val matrix = Matrix().apply {
        if (degrees != 0f) postRotate(degrees)
        postScale(-1f, 1f)
    }
    val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    if (upright !== raw) raw.recycle()
    // Match PreviewView's FILL_CENTER viewport first, then crop the same
    // centred 68% x 57% oval shown by the on-screen guide.
    val viewRatio = previewAspectRatio.takeIf { it.isFinite() && it > 0f } ?: 0.5f
    val sourceRatio = upright.width.toFloat() / upright.height.toFloat()
    val viewportWidth: Int
    val viewportHeight: Int
    if (sourceRatio > viewRatio) {
        viewportHeight = upright.height
        viewportWidth = (viewportHeight * viewRatio).toInt().coerceIn(1, upright.width)
    } else {
        viewportWidth = upright.width
        viewportHeight = (viewportWidth / viewRatio).toInt().coerceIn(1, upright.height)
    }
    val viewportLeft = (upright.width - viewportWidth) / 2
    val viewportTop = (upright.height - viewportHeight) / 2
    val cropWidth = (viewportWidth * 0.68f).toInt().coerceAtLeast(1)
    val cropHeight = (viewportHeight * 0.57f).toInt().coerceAtLeast(1)
    val left = viewportLeft + (viewportWidth - cropWidth) / 2
    val top = viewportTop + (viewportHeight - cropHeight) / 2
    val cropped = Bitmap.createBitmap(upright, left, top, cropWidth, cropHeight)
    upright.recycle()
    val output = Bitmap.createBitmap(cropWidth, cropHeight, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(output)
    canvas.drawColor(AndroidColor.BLACK)
    val path = AndroidPath().apply { addOval(RectF(0f, 0f, cropWidth.toFloat(), cropHeight.toFloat()), AndroidPath.Direction.CW) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.save()
    canvas.clipPath(path)
    canvas.drawBitmap(cropped, 0f, 0f, paint)
    canvas.restore()
    cropped.recycle()
    val maxOutputWidth = 900
    val finalBitmap = if (output.width > maxOutputWidth) {
        val finalHeight = (output.height * (maxOutputWidth.toFloat() / output.width)).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(output, maxOutputWidth, finalHeight, true).also { output.recycle() }
    } else output
    val outputStream = ByteArrayOutputStream()
    var quality = 78
    do {
        outputStream.reset()
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
        quality -= 5
    } while (outputStream.size() > 5 * 1024 * 1024 && quality >= 58)
    finalBitmap.recycle()
    val bytes = outputStream.toByteArray()
    if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) throw IllegalStateException("The scan is too large. Please retake it.")
    return bytes
}
