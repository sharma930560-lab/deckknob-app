package com.deckknob.app.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.deckknob.app.MainActivity
import com.deckknob.app.util.DeckKnobLogger

/**
 * Shared local tray notification poster used by both FCM [DeckKnobMessagingService]
 * and the Spark-compatible [SparkNotificationFallbackManager].
 */
object LocalNotificationDispatcher {

    fun show(context: Context, payload: NotificationPayload): Boolean {
        NotificationChannels.ensureChannelsCreated(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            )
            if (permission != PackageManager.PERMISSION_GRANTED) {
                DeckKnobLogger.w(
                    DeckKnobLogger.Tag.PUSH,
                    "Notification permission not granted; skipping tray alert"
                )
                return false
            }
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            NotificationRouter.writeToIntent(this, payload)
        }

        val requestCode = NotificationRouter.computeRequestCode(payload)
        val notificationId = NotificationRouter.computeNotificationId(payload)
        val channelId = NotificationChannels.channelForType(payload.type)

        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val priority = when (payload.type) {
            NotificationType.DIRECT_MESSAGE,
            NotificationType.GROUP_MESSAGE -> NotificationCompat.PRIORITY_HIGH
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(payload.title)
            .setContentText(payload.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(payload.body))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(priority)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            DeckKnobLogger.i(
                DeckKnobLogger.Tag.PUSH,
                "Displayed notification type=${payload.type.wireValue}, id=$notificationId"
            )
            true
        } catch (e: SecurityException) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.PUSH, "Failed to post notification: ${e.message}", e)
            false
        }
    }
}
