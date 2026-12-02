package com.deckknob.app

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deckknob.app.notifications.NotificationChannels
import com.deckknob.app.notifications.NotificationPayload
import com.deckknob.app.notifications.NotificationRouter
import com.deckknob.app.notifications.NotificationType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationChannelAndIntentTest {

    @Test
    fun notificationChannels_areCreatedWithExpectedIdsAndImportance() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        NotificationChannels.ensureChannelsCreated(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            assertNotNull(manager)

            for (channelId in NotificationChannels.ALL_CHANNEL_IDS) {
                val ch = manager.getNotificationChannel(channelId)
                assertNotNull("Channel $channelId must exist", ch)
            }

            assertEquals(
                NotificationManager.IMPORTANCE_HIGH,
                manager.getNotificationChannel(NotificationChannels.MESSAGES)?.importance
            )
            assertEquals(
                NotificationManager.IMPORTANCE_HIGH,
                manager.getNotificationChannel(NotificationChannels.GROUP_MESSAGES)?.importance
            )
        }
    }

    @Test
    fun notificationBuilder_setsAutoCancelAndIntentRoundTripsPayload() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        NotificationChannels.ensureChannelsCreated(context)

        val payload = NotificationPayload(
            notificationId = "test_roundtrip_1",
            type = NotificationType.GROUP_MESSAGE,
            title = "Berlin Bass",
            body = "Rahul: Soundcheck at 9",
            targetId = "grp_42",
            senderId = "uid_rahul",
            recipientId = "uid_me",
            groupId = "grp_42"
        )

        val intent = Intent(context, MainActivity::class.java).apply {
            NotificationRouter.writeToIntent(this, payload)
        }

        val parsed = NotificationRouter.fromIntent(intent)
        assertNotNull(parsed)
        assertEquals(NotificationType.GROUP_MESSAGE, parsed?.type)
        assertEquals("grp_42", parsed?.groupId)
        assertEquals("uid_rahul", parsed?.senderId)

        val built = NotificationCompat.Builder(context, NotificationChannels.GROUP_MESSAGES)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(payload.title)
            .setContentText(payload.body)
            .setAutoCancel(true)
            .build()

        assertTrue((built.flags and Notification.FLAG_AUTO_CANCEL) != 0)
    }
}
