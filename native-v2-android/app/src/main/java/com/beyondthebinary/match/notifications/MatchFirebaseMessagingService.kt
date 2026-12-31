package com.beyondthebinary.match.notifications

import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.beyondthebinary.match.MainActivity
import com.beyondthebinary.match.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class MatchFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        NativePushManager.onNewToken(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val type = data["type"].orEmpty()
        val title = if (type == "like") "Someone likes you"
            else message.notification?.title ?: data["title"] ?: "The Match"
        val body = if (type == "like") "Someone liked your profile. Open Likes to see what's available."
            else message.notification?.body ?: data["body"] ?: "You have a new notification."
        val channelId = when (type) {
            "message" -> "messages"
            "match", "like" -> "matches_likes"
            else -> "general"
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("notification_type", type)
            putExtra("notification_related_user_id", if (type == "message") data["related_user_id"].orEmpty() else "")
            putExtra("notification_action_url", data["action_url"].orEmpty())
            putExtra("title", title)
        }
        val pendingIntent = PendingIntent.getActivity(this, (data["notification_id"] ?: type).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_match)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(this).notify((data["notification_id"] ?: type).hashCode(), notification) }
            .onFailure { android.util.Log.w("MatchPush", "Could not show foreground notification.", it) }
    }
}
