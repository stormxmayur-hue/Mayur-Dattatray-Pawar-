package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.LockActivity
import com.example.data.AppDatabase
import com.example.data.FocusRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class ActiveMessage(
    val key: String,
    val sender: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val action: Notification.Action
)

class InstagramBlockerService : NotificationListenerService() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private lateinit var repository: FocusRepository

    override fun onCreate() {
        super.onCreate()
        repository = FocusRepository(AppDatabase.getDatabase(this))
        createNotificationChannel()
        startInstagramPackageMonitor()
        Log.d("FocusGramService", "Service started, package monitor active.")
    }

    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                DirectReplyReceiver.CHANNEL_ID,
                "FocusGram Allowed Replies",
                android.app.NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notification channel for replies to your allowed contact"
            }
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun showAllowedContactNotification(sender: String, text: String) {
        val replyLabel = "Type your reply to $sender..."
        val remoteInput = androidx.core.app.RemoteInput.Builder(DirectReplyReceiver.KEY_TEXT_REPLY)
            .setLabel(replyLabel)
            .build()

        val intent = Intent(this, DirectReplyReceiver::class.java).apply {
            action = "com.example.ACTION_REPLY"
        }
        
        val replyPendingIntent = android.app.PendingIntent.getBroadcast(
            this,
            0,
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
        )

        val action = androidx.core.app.NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Reply",
            replyPendingIntent
        )
        .addRemoteInput(remoteInput)
        .build()

        val openIntent = Intent(this, LockActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = android.app.PendingIntent.getActivity(
            this,
            1,
            openIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val notification = androidx.core.app.NotificationCompat.Builder(this, DirectReplyReceiver.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("New message from $sender (Allowed)")
            .setContentText(text)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setDefaults(Notification.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .addAction(action)
            .build()

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        notificationManager.notify(DirectReplyReceiver.NOTIFICATION_ID, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName
        if (packageName == "com.instagram.android") {
            handleInstagramNotification(sbn)
        }
    }

    private fun handleInstagramNotification(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val sender = extras.getString(Notification.EXTRA_TITLE) ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""

        if (sender.isEmpty()) return

        serviceScope.launch {
            val allowedPerson = repository.getAllowedPerson()
            val isLockEnabled = repository.getLockEnabled()

            if (!isLockEnabled) {
                // If locking is disabled altogether, don't block anything
                return@launch
            }

            // Normalise strings for comparison (lowercase, trimmed)
            val cleanAllowed = allowedPerson.trim().lowercase()
            val cleanSender = sender.trim().lowercase()

            if (cleanAllowed.isNotEmpty() && cleanSender.contains(cleanAllowed)) {
                // Allowed person messaged! Extract the reply action if present
                val actions = sbn.notification.actions
                var replyAction: Notification.Action? = null

                if (actions != null) {
                    for (action in actions) {
                        val remoteInputs = action.remoteInputs
                        if (remoteInputs != null) {
                            for (remoteInput in remoteInputs) {
                                if (remoteInput.resultKey != null) {
                                    replyAction = action
                                    break
                                }
                            }
                        }
                        if (replyAction != null) break
                    }
                }

                if (replyAction != null) {
                    activeAllowedMessage.value = ActiveMessage(
                        key = sbn.key,
                        sender = sender,
                        text = text,
                        action = replyAction
                    )
                    showAllowedContactNotification(sender, text)
                    Log.d("FocusGramService", "Saved active message from allowed contact & posted direct reply notification: $sender")
                }
            } else {
                // Intercept and dismiss notifications from other people
                cancelNotification(sbn.key)
                repository.logBlockedNotification(sender, text)
                Log.d("FocusGramService", "Blocked Instagram notification from $sender: $text")
            }
        }
    }

    private fun startInstagramPackageMonitor() {
        serviceScope.launch {
            while (isActive) {
                try {
                    val isLocked = repository.getLockEnabled()
                    if (isLocked && !isBypassed()) {
                        val topPackage = getForegroundPackageName()
                        if (topPackage == "com.instagram.android") {
                            Log.d("FocusGramService", "Instagram detected in foreground! Opening Lock Screen...")
                            launchLockScreen()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("FocusGramService", "Error in package monitoring", e)
                }
                delay(1000) // Poll every 1 second
            }
        }
    }

    private fun getForegroundPackageName(): String? {
        val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val endTime = System.currentTimeMillis()
        val startTime = endTime - 10000 // Look at last 10 seconds

        val stats = usageStatsManager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            startTime,
            endTime
        )

        if (stats != null && stats.isNotEmpty()) {
            var topActivity: android.app.usage.UsageStats? = null
            for (usageStats in stats) {
                if (topActivity == null || usageStats.lastTimeUsed > topActivity.lastTimeUsed) {
                    topActivity = usageStats
                }
            }
            return topActivity?.packageName
        }
        return null
    }

    private fun launchLockScreen() {
        val intent = Intent(this, LockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    companion object {
        val activeAllowedMessage = MutableStateFlow<ActiveMessage?>(null)

        // Emergency temporary unlock/bypass
        private var bypassUntil: Long = 0L

        fun setBypass(durationMs: Long) {
            bypassUntil = System.currentTimeMillis() + durationMs
        }

        fun isBypassed(): Boolean {
            return System.currentTimeMillis() < bypassUntil
        }

        fun getBypassRemainingMs(): Long {
            val remaining = bypassUntil - System.currentTimeMillis()
            return if (remaining > 0) remaining else 0L
        }

        fun replyToAllowedMessage(context: Context, replyText: String): Boolean {
            val currentMsg = activeAllowedMessage.value ?: return false
            val action = currentMsg.action
            val remoteInputs = action.remoteInputs ?: return false

            for (remoteInput in remoteInputs) {
                if (remoteInput.resultKey != null) {
                    try {
                        val intent = Intent()
                        val bundle = Bundle()
                        bundle.putCharSequence(remoteInput.resultKey, replyText)
                        RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
                        action.actionIntent.send(context, 0, intent)
                        
                        // Sent successfully! Clear the active allowed message state
                        activeAllowedMessage.value = null
                        return true
                    } catch (e: Exception) {
                        Log.e("FocusGramService", "Failed to send reply", e)
                    }
                }
            }
            return false
        }
    }
}
