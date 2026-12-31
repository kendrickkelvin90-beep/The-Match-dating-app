package com.beyondthebinary.match.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.beyondthebinary.match.BuildConfig
import com.beyondthebinary.match.security.EncryptedSessionStore
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

object PushNavigationBus {
    private val channel = Channel<NotificationDestination>(Channel.BUFFERED)
    val events = channel.receiveAsFlow()
    fun open(destination: NotificationDestination) { channel.trySend(destination) }
}

object NativePushManager {
    private const val DEVICE_PREFS = "match_native_push"
    private const val DEVICE_KEY = "installation_id"
    private val executor = Executors.newSingleThreadExecutor()

    fun initialize(context: Context) {
        createChannels(context.applicationContext)
        runCatching { FirebaseApp.initializeApp(context.applicationContext) }
    }

    fun isConfigured(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun registerToken(context: Context) {
        val appContext = context.applicationContext
        if (!isConfigured(appContext) || !hasPermission(appContext)) return
        runCatching { FirebaseMessaging.getInstance().token }
            .onSuccess { task ->
                task.addOnSuccessListener { token ->
                    if (token.isNotBlank()) registerTokenWithBackend(appContext, token)
                }.addOnFailureListener {
                    android.util.Log.w("MatchPush", "Could not obtain the Firebase registration token.", it)
                }
            }.onFailure {
                android.util.Log.w("MatchPush", "Firebase push is not configured on this installation.", it)
            }
    }

    fun onNewToken(context: Context, token: String) {
        if (token.isNotBlank()) registerTokenWithBackend(context.applicationContext, token)
    }

    private fun registerTokenWithBackend(context: Context, token: String) {
        executor.execute {
            runCatching {
                val saved = EncryptedSessionStore(context).load() ?: return@runCatching
                val accessToken = JSONObject(saved).optString("access_token")
                if (accessToken.isBlank()) return@runCatching
                val preferences = context.getSharedPreferences(DEVICE_PREFS, Context.MODE_PRIVATE)
                val deviceId = preferences.getString(DEVICE_KEY, null) ?: UUID.randomUUID().toString().also {
                    preferences.edit().putString(DEVICE_KEY, it).apply()
                }
                val body = JSONObject().put("token", token).put("platform", "android").put("device_id", deviceId)
                val connection = (URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/register-push-token").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    setRequestProperty("Authorization", "Bearer $accessToken")
                }
                try {
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (code !in 200..299) android.util.Log.w("MatchPush", "Push registration failed (HTTP $code): ${response.take(180)}")
                    else android.util.Log.i("MatchPush", "Device registered for push.")
                } finally { connection.disconnect() }
            }.onFailure { android.util.Log.w("MatchPush", "Push token registration unavailable.", it) }
        }
    }

    private fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        fun sound(resourceId: Int) = Uri.parse("android.resource://${context.packageName}/$resourceId")
        val messages = NotificationChannel("messages", "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "New direct messages"; enableVibration(true); setSound(sound(com.beyondthebinary.match.R.raw.match_message_tick), attributes)
        }
        val matches = NotificationChannel("matches_likes", "Matches and likes", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "New matches and likes"; enableVibration(true); setSound(sound(com.beyondthebinary.match.R.raw.match_spark), attributes)
        }
        val general = NotificationChannel("general", "General updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Stories, events and account updates"; enableVibration(true); setSound(null, null)
        }
        manager.createNotificationChannels(listOf(messages, matches, general))
    }
}
