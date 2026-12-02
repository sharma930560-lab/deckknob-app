package com.deckknob.app.network

import com.deckknob.app.notifications.ActiveScreenTracker
import com.deckknob.app.notifications.LocalNotificationDispatcher
import com.deckknob.app.notifications.NotificationRouter
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class DeckKnobMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var activeScreenTracker: ActiveScreenTracker

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        DeckKnobLogger.i(DeckKnobLogger.Tag.PUSH, "FCM token refreshed")
        try {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (!uid.isNullOrBlank()) {
                FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(uid)
                    .update(
                        mapOf(
                            "fcmToken" to token,
                            "fcm_token" to token,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "Synced refreshed FCM token for active user")
            }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.PUSH, "Failed to persist refreshed token: ${e.message}")
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "FCM message received")

        val payload = NotificationRouter.parsePayload(
            data = remoteMessage.data,
            fallbackTitle = remoteMessage.notification?.title,
            fallbackBody = remoteMessage.notification?.body
        )

        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        // Security: never display private notifications when logged out or targeted at a different account
        if (currentUid.isNullOrBlank()) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.PUSH, "Dropping notification while user is signed out")
            return
        }
        if (payload.recipientId.isNotBlank() && payload.recipientId != currentUid) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.PUSH, "Dropping notification targeted at a different account")
            return
        }

        val destination = NotificationRouter.resolveDestination(payload, currentUid)
        if (activeScreenTracker.shouldSuppressTrayNotification(destination)) {
            DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "Suppressing tray notification for active foreground chat")
            return
        }

        LocalNotificationDispatcher.show(this, payload)
    }

    companion object {
        const val CHANNEL_ID = "deckknob_alerts"
    }
}
