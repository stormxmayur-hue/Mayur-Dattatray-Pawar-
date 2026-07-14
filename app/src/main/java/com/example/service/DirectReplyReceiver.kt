package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput

class DirectReplyReceiver : BroadcastReceiver() {

    companion object {
        const val KEY_TEXT_REPLY = "key_text_reply"
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "focusgram_allowed_replies"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val remoteInputResults = RemoteInput.getResultsFromIntent(intent)
        if (remoteInputResults != null) {
            val replyText = remoteInputResults.getCharSequence(KEY_TEXT_REPLY)?.toString()
            Log.d("DirectReplyReceiver", "Received direct reply text: $replyText")

            if (!replyText.isNullOrBlank()) {
                val success = InstagramBlockerService.replyToAllowedMessage(context, replyText)
                
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (success) {
                    // Update notification to show that reply was sent successfully
                    val updatedNotification = NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentTitle("Reply Sent")
                        .setContentText("Your message was sent: \"$replyText\"")
                        .setSilent(true)
                        .build()
                    notificationManager.notify(NOTIFICATION_ID, updatedNotification)
                    
                    // Clear the notification after 2 seconds
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        notificationManager.cancel(NOTIFICATION_ID)
                    }, 2000)
                } else {
                    // Show error notification
                    val updatedNotification = NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle("Failed to Send")
                        .setContentText("The Instagram conversation might have been closed or cleared.")
                        .setSilent(true)
                        .build()
                    notificationManager.notify(NOTIFICATION_ID, updatedNotification)
                }
            }
        }
    }
}
