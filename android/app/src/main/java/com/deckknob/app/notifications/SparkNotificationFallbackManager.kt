package com.deckknob.app.notifications

import android.content.Context
import com.deckknob.app.data.model.NotificationDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.remote.FirestoreQuotaMonitor
import com.deckknob.app.data.session.SessionManager
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Spark-compatible foreground & in-app notification fallback.
 *
 * Observes Firestore chat updates and user activity notifications ONLY while the user
 * is authenticated and the app is active in the foreground. Respects persisted user
 * preferences (`notifyPush`, `notifyDMs`, `notifyEvents`, `notifyActivity`) and
 * [ActiveScreenTracker] suppression rules.
 *
 * NOTE: This client-side observer does NOT provide guaranteed background or
 * terminated-app push delivery. Automatic background push delivery requires
 * server-side Cloud Functions on a supported deployment plan.
 */
@Singleton
class SparkNotificationFallbackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firestore: FirebaseFirestore,
    private val sessionManager: SessionManager,
    private val activeScreenTracker: ActiveScreenTracker,
    private val deepLinkHolder: NotificationDeepLinkHolder,
    private val quotaMonitor: FirestoreQuotaMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _activeInAppAlert = MutableStateFlow<NotificationPayload?>(null)
    val activeInAppAlert: StateFlow<NotificationPayload?> = _activeInAppAlert.asStateFlow()

    private val _unreadNotificationCount = MutableStateFlow(0)
    val unreadNotificationCount: StateFlow<Int> = _unreadNotificationCount.asStateFlow()

    private var observedUid: String? = null
    private var chatsListener: ListenerRegistration? = null
    private var notificationsListener: ListenerRegistration? = null

    private val seenEventIds: MutableSet<String> = Collections.synchronizedSet(linkedSetOf())

    fun startObserving(uid: String) {
        if (uid.isBlank()) {
            stopObserving()
            return
        }
        if (observedUid == uid && chatsListener != null && notificationsListener != null) {
            return
        }

        stopObserving()
        observedUid = uid

        attachChatsObserver(uid)
        attachNotificationsObserver(uid)
        DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "Started Spark foreground notification observer")
    }

    fun stopObserving() {
        chatsListener?.let {
            it.remove()
            quotaMonitor.onListenerDetached()
        }
        notificationsListener?.let {
            it.remove()
            quotaMonitor.onListenerDetached()
        }
        chatsListener = null
        notificationsListener = null
        observedUid = null
        seenEventIds.clear()
        _unreadNotificationCount.value = 0
        _activeInAppAlert.value = null
    }

    fun dismissInAppAlert() {
        _activeInAppAlert.value = null
    }

    private fun attachChatsObserver(uid: String) {
        var initialSnapshotHandled = false
        quotaMonitor.onListenerAttached()

        chatsListener = firestore.collection("chats")
            .whereArrayContains("participants", uid)
            .limit(25)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    quotaMonitor.reportError(error)
                    DeckKnobLogger.w(DeckKnobLogger.Tag.PUSH, "Spark chat observer error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                quotaMonitor.recordRead(snapshot.documentChanges.size.coerceAtLeast(1))

                if (!initialSnapshotHandled) {
                    initialSnapshotHandled = true
                    return@addSnapshotListener
                }

                for (change in snapshot.documentChanges) {
                    if (change.type != DocumentChange.Type.ADDED &&
                        change.type != DocumentChange.Type.MODIFIED
                    ) {
                        continue
                    }

                    val doc = change.document
                    val senderId = doc.getString("lastMessageSenderId").orEmpty()
                    if (senderId.isBlank() || senderId == uid) continue

                    val unreadMap = doc.get("unreadCount") as? Map<*, *>
                    val unreadForMe = (unreadMap?.get(uid) as? Number)?.toInt() ?: 0
                    if (unreadForMe <= 0) continue

                    val isGroup = doc.getBoolean("isGroup") == true
                    val title = if (isGroup) {
                        doc.getString("groupName").orEmpty().ifBlank { "Group Chat" }
                    } else {
                        doc.getString("lastMessageSenderName").orEmpty().ifBlank { "New Message" }
                    }
                    val body = doc.getString("lastMessage").orEmpty().ifBlank { "Sent a message" }
                    val msgTime = doc.getTimestamp("lastMessageAt")?.toDate()?.time ?: doc.id.hashCode().toLong()
                    val notifId = "spark_chat_${doc.id}_$msgTime"

                    val payload = NotificationPayload(
                        notificationId = notifId,
                        type = if (isGroup) NotificationType.GROUP_MESSAGE else NotificationType.DIRECT_MESSAGE,
                        title = title,
                        body = body,
                        targetId = if (isGroup) doc.id else senderId,
                        senderId = senderId,
                        recipientId = uid,
                        chatId = if (isGroup) "" else doc.id,
                        groupId = if (isGroup) doc.id else ""
                    )

                    scope.launch {
                        dispatchIfEligible(payload, uid)
                    }
                }
            }
    }

    private fun attachNotificationsObserver(uid: String) {
        var initialSnapshotHandled = false
        quotaMonitor.onListenerAttached()

        notificationsListener = firestore.collection("notifications")
            .whereEqualTo("targetUid", uid)
            .limit(20)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    quotaMonitor.reportError(error)
                    DeckKnobLogger.w(DeckKnobLogger.Tag.PUSH, "Spark notifications observer error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                quotaMonitor.recordRead(snapshot.documentChanges.size.coerceAtLeast(1))

                val items = snapshot.documents.mapNotNull { d ->
                    d.toObject(NotificationDto::class.java)?.copy(id = d.id)
                }
                _unreadNotificationCount.value = items.count { !it.is_read }

                if (!initialSnapshotHandled) {
                    initialSnapshotHandled = true
                    return@addSnapshotListener
                }

                for (change in snapshot.documentChanges) {
                    if (change.type != DocumentChange.Type.ADDED) continue
                    val dto = change.document.toObject(NotificationDto::class.java)?.copy(id = change.document.id)
                        ?: continue
                    if (dto.is_read) continue
                    if (dto.fromUid == uid) continue

                    val mappedType = NotificationType.fromWireValue(dto.displayType)
                    val target = dto.referenceId.ifBlank { dto.fromUid }
                    val payload = NotificationPayload(
                        notificationId = "spark_notif_${dto.id}",
                        type = mappedType,
                        title = dto.displaySender.ifBlank { "DECKKNOB" },
                        body = dto.message.ifBlank { "New activity on DECKKNOB" },
                        targetId = target,
                        senderId = dto.fromUid,
                        recipientId = uid,
                        postId = if (mappedType == NotificationType.POST_LIKE || mappedType == NotificationType.POST_COMMENT) dto.referenceId else "",
                        eventId = if (mappedType == NotificationType.EVENT_UPDATE) dto.referenceId else "",
                        senderAvatar = dto.fromAvatar
                    )

                    scope.launch {
                        dispatchIfEligible(payload, uid)
                    }
                }
            }
    }

    private suspend fun dispatchIfEligible(payload: NotificationPayload, currentUid: String) {
        if (payload.notificationId.isNotBlank()) {
            if (deepLinkHolder.isProcessed(payload.notificationId) || !seenEventIds.add(payload.notificationId)) {
                return
            }
            if (seenEventIds.size > 150) {
                val first = seenEventIds.firstOrNull()
                if (first != null) seenEventIds.remove(first)
            }
        }

        val user = sessionManager.activeSession.firstOrNull()
        if (!isPreferenceEnabledForType(user, payload.type)) {
            return
        }

        val destination = NotificationRouter.resolveDestination(payload, currentUid)
        if (activeScreenTracker.shouldSuppressTrayNotification(destination)) {
            return
        }

        _activeInAppAlert.value = payload
        if (activeScreenTracker.isAppInForeground) {
            LocalNotificationDispatcher.show(context, payload)
        }
    }

    companion object {
        fun isPreferenceEnabledForType(user: UserDto?, type: NotificationType): Boolean {
            if (user == null) return true
            if (!user.notifyPush) return false
            return when (type) {
                NotificationType.DIRECT_MESSAGE,
                NotificationType.GROUP_MESSAGE -> user.notifyDMs
                NotificationType.EVENT_UPDATE -> user.notifyEvents
                NotificationType.NEW_FOLLOWER,
                NotificationType.POST_LIKE,
                NotificationType.POST_COMMENT,
                NotificationType.STORY_MENTION,
                NotificationType.STORY_REPLY -> user.notifyActivity
                NotificationType.UNKNOWN -> true
            }
        }
    }
}
