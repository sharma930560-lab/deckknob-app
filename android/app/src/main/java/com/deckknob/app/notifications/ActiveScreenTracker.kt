package com.deckknob.app.notifications

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks the currently visible foreground conversation/screen so incoming push
 * notifications for the exact active chat do not spam the notification tray.
 */
@Singleton
class ActiveScreenTracker @Inject constructor() {
    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var activeDirectChatPeerUid: String? = null

    @Volatile
    var activeGroupChatId: String? = null

    fun shouldSuppressTrayNotification(destination: NotificationDestination): Boolean {
        if (!isAppInForeground) return false
        return when (destination) {
            is NotificationDestination.DirectChat ->
                !activeDirectChatPeerUid.isNullOrBlank() && activeDirectChatPeerUid == destination.targetUid
            is NotificationDestination.GroupChat ->
                !activeGroupChatId.isNullOrBlank() && activeGroupChatId == destination.groupId
            else -> false
        }
    }
}

/**
 * Holds pending notification deep-link payloads across cold-start, warm-start,
 * and authentication restoration, with idempotent deduplication.
 */
@Singleton
class NotificationDeepLinkHolder @Inject constructor() {
    private val _pendingPayload = MutableStateFlow<NotificationPayload?>(null)
    val pendingPayload: StateFlow<NotificationPayload?> = _pendingPayload.asStateFlow()

    private val processedIds: MutableSet<String> = Collections.synchronizedSet(linkedSetOf())

    fun isProcessed(notificationId: String): Boolean {
        return notificationId.isNotBlank() && processedIds.contains(notificationId)
    }

    fun enqueue(payload: NotificationPayload) {
        if (payload.notificationId.isNotBlank() && processedIds.contains(payload.notificationId)) {
            return
        }
        _pendingPayload.value = payload
    }

    fun markConsumed(notificationId: String) {
        if (notificationId.isNotBlank()) {
            processedIds.add(notificationId)
            // Bound memory usage
            if (processedIds.size > 100) {
                val first = processedIds.firstOrNull()
                if (first != null) processedIds.remove(first)
            }
        }
        _pendingPayload.value = null
    }

    fun clear() {
        _pendingPayload.value = null
    }
}
