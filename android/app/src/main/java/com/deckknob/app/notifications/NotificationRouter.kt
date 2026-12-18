package com.deckknob.app.notifications

import android.content.Intent

enum class NotificationType(val wireValue: String) {
    DIRECT_MESSAGE("direct_message"),
    GROUP_MESSAGE("group_message"),
    NEW_FOLLOWER("new_follower"),
    POST_LIKE("post_like"),
    POST_COMMENT("post_comment"),
    EVENT_UPDATE("event_update"),
    STORY_MENTION("story_mention"),
    STORY_REPLY("story_reply"),
    UNKNOWN("unknown");

    companion object {
        fun fromWireValue(raw: String?): NotificationType {
            return when (raw?.trim()?.lowercase()) {
                "direct_message", "dm", "message", "chat" -> DIRECT_MESSAGE
                "group_message", "group", "group_chat" -> GROUP_MESSAGE
                "new_follower", "follow", "follower" -> NEW_FOLLOWER
                "post_like", "like" -> POST_LIKE
                "post_comment", "comment" -> POST_COMMENT
                "event_update", "event", "event_rsvp", "event_invite" -> EVENT_UPDATE
                "story_mention" -> STORY_MENTION
                "story_reply" -> STORY_REPLY
                else -> UNKNOWN
            }
        }
    }
}

data class NotificationPayload(
    val notificationId: String = "",
    val type: NotificationType = NotificationType.UNKNOWN,
    val title: String = "",
    val body: String = "",
    val targetId: String = "",
    val senderId: String = "",
    val recipientId: String = "",
    val chatId: String = "",
    val groupId: String = "",
    val eventId: String = "",
    val postId: String = "",
    val senderAvatar: String = "",
    val createdAt: String = ""
)

sealed class NotificationDestination {
    data class DirectChat(val targetUid: String, val chatId: String = "") : NotificationDestination()
    data class GroupChat(val groupId: String) : NotificationDestination()
    data class UserProfile(val uid: String) : NotificationDestination()
    data class PostContext(val postId: String) : NotificationDestination()
    data class EventDetails(val eventId: String) : NotificationDestination()
    data class StoryDetails(val storyId: String) : NotificationDestination()
    object FallbackFeed : NotificationDestination()
}

object NotificationRouter {

    const val EXTRA_NOTIFICATION_ID = "deckknob_notif_id"
    const val EXTRA_TYPE = "deckknob_notif_type"
    const val EXTRA_TARGET_ID = "deckknob_notif_target_id"
    const val EXTRA_SENDER_ID = "deckknob_notif_sender_id"
    const val EXTRA_RECIPIENT_ID = "deckknob_notif_recipient_id"
    const val EXTRA_CHAT_ID = "deckknob_notif_chat_id"
    const val EXTRA_GROUP_ID = "deckknob_notif_group_id"
    const val EXTRA_EVENT_ID = "deckknob_notif_event_id"
    const val EXTRA_POST_ID = "deckknob_notif_post_id"
    const val EXTRA_FROM_NOTIFICATION = "deckknob_from_notification"

    fun isValidId(id: String?): Boolean {
        if (id.isNullOrBlank()) return false
        val trimmed = id.trim()
        return trimmed.length <= 128 &&
            !trimmed.contains("/") &&
            !trimmed.contains("..") &&
            !trimmed.contains(" ")
    }

    fun parsePayload(
        data: Map<String, String>,
        fallbackTitle: String? = null,
        fallbackBody: String? = null
    ): NotificationPayload {
        val rawType = data["type"] ?: data["screen"] ?: data["notification_type"]
        val type = NotificationType.fromWireValue(rawType)

        val title = (data["title"] ?: fallbackTitle).orEmpty().trim().ifBlank {
            when (type) {
                NotificationType.DIRECT_MESSAGE -> "New Message"
                NotificationType.GROUP_MESSAGE -> "New Group Message"
                NotificationType.NEW_FOLLOWER -> "New Follower"
                NotificationType.POST_LIKE -> "New Like"
                NotificationType.POST_COMMENT -> "New Comment"
                NotificationType.EVENT_UPDATE -> "Event Update"
                NotificationType.STORY_MENTION -> "Story Mention"
                NotificationType.STORY_REPLY -> "Story Reply"
                NotificationType.UNKNOWN -> "DECKKNOB"
            }
        }
        val body = (data["body"] ?: data["message"] ?: fallbackBody).orEmpty().trim()
            .ifBlank { "Open DECKKNOB to view details" }

        val chatId = (data["chatId"] ?: "").trim()
        val groupId = (data["groupId"] ?: "").trim()
        val eventId = (data["eventId"] ?: "").trim()
        val postId = (data["postId"] ?: "").trim()
        val storyId = (data["storyId"] ?: "").trim()
        val senderId = (data["senderId"] ?: data["fromUid"] ?: "").trim()
        val recipientId = (data["recipientId"] ?: data["targetUid"] ?: "").trim()
        val targetId = (data["targetId"] ?: data["referenceId"] ?: "")
            .trim()
            .ifBlank {
                when (type) {
                    NotificationType.DIRECT_MESSAGE -> senderId.ifBlank { chatId }
                    NotificationType.GROUP_MESSAGE -> groupId.ifBlank { chatId }
                    NotificationType.NEW_FOLLOWER -> senderId
                    NotificationType.POST_LIKE, NotificationType.POST_COMMENT -> postId
                    NotificationType.EVENT_UPDATE -> eventId
                    NotificationType.STORY_MENTION, NotificationType.STORY_REPLY -> storyId.ifBlank { senderId }
                    NotificationType.UNKNOWN -> ""
                }
            }

        val notifId = (data["notificationId"] ?: data["id"] ?: "").trim().ifBlank {
            "${type.wireValue}_${targetId}_${senderId}_${data["createdAt"].orEmpty()}"
        }

        return NotificationPayload(
            notificationId = notifId,
            type = type,
            title = title,
            body = body,
            targetId = targetId,
            senderId = senderId,
            recipientId = recipientId,
            chatId = chatId,
            groupId = groupId,
            eventId = eventId,
            postId = postId,
            senderAvatar = (data["senderAvatar"] ?: data["fromAvatar"] ?: "").trim(),
            createdAt = (data["createdAt"] ?: "").trim()
        )
    }

    fun fromIntent(intent: Intent?): NotificationPayload? {
        if (intent == null) return null
        val isFromNotification = intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false) ||
            intent.hasExtra(EXTRA_TYPE) ||
            intent.hasExtra("navigate_to")
        if (!isFromNotification) return null

        val rawType = intent.getStringExtra(EXTRA_TYPE) ?: intent.getStringExtra("navigate_to")
        val type = NotificationType.fromWireValue(rawType)
        val targetId = (intent.getStringExtra(EXTRA_TARGET_ID) ?: intent.getStringExtra("target_id")).orEmpty()
        val senderId = intent.getStringExtra(EXTRA_SENDER_ID).orEmpty()
        val recipientId = intent.getStringExtra(EXTRA_RECIPIENT_ID).orEmpty()
        val chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
        val groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        val eventId = intent.getStringExtra(EXTRA_EVENT_ID).orEmpty()
        val postId = intent.getStringExtra(EXTRA_POST_ID).orEmpty()
        val notifId = intent.getStringExtra(EXTRA_NOTIFICATION_ID).orEmpty()
            .ifBlank { "${type.wireValue}_${targetId}_${senderId}" }

        return NotificationPayload(
            notificationId = notifId,
            type = type,
            targetId = targetId,
            senderId = senderId,
            recipientId = recipientId,
            chatId = chatId,
            groupId = groupId,
            eventId = eventId,
            postId = postId
        )
    }

    fun writeToIntent(intent: Intent, payload: NotificationPayload) {
        intent.putExtra(EXTRA_FROM_NOTIFICATION, true)
        intent.putExtra(EXTRA_NOTIFICATION_ID, payload.notificationId)
        intent.putExtra(EXTRA_TYPE, payload.type.wireValue)
        intent.putExtra(EXTRA_TARGET_ID, payload.targetId)
        intent.putExtra(EXTRA_SENDER_ID, payload.senderId)
        intent.putExtra(EXTRA_RECIPIENT_ID, payload.recipientId)
        intent.putExtra(EXTRA_CHAT_ID, payload.chatId)
        intent.putExtra(EXTRA_GROUP_ID, payload.groupId)
        intent.putExtra(EXTRA_EVENT_ID, payload.eventId)
        intent.putExtra(EXTRA_POST_ID, payload.postId)
    }

    fun resolveDestination(
        payload: NotificationPayload,
        currentUserId: String?
    ): NotificationDestination {
        // Cross-account guard: never route to another account's private notification
        if (payload.recipientId.isNotBlank() &&
            !currentUserId.isNullOrBlank() &&
            payload.recipientId != currentUserId
        ) {
            return NotificationDestination.FallbackFeed
        }

        return when (payload.type) {
            NotificationType.DIRECT_MESSAGE -> {
                val directUid = resolveDirectTargetUid(payload, currentUserId)
                if (isValidId(directUid) && directUid != currentUserId) {
                    NotificationDestination.DirectChat(targetUid = directUid, chatId = payload.chatId)
                } else {
                    NotificationDestination.FallbackFeed
                }
            }
            NotificationType.GROUP_MESSAGE -> {
                val gId = payload.groupId.ifBlank { payload.chatId }.ifBlank { payload.targetId }
                if (isValidId(gId)) {
                    NotificationDestination.GroupChat(groupId = gId)
                } else {
                    NotificationDestination.FallbackFeed
                }
            }
            NotificationType.NEW_FOLLOWER -> {
                val uid = payload.senderId.ifBlank { payload.targetId }
                if (isValidId(uid)) {
                    NotificationDestination.UserProfile(uid = uid)
                } else {
                    NotificationDestination.FallbackFeed
                }
            }
            NotificationType.POST_LIKE, NotificationType.POST_COMMENT -> {
                val pId = payload.postId.ifBlank { payload.targetId }
                if (isValidId(pId)) {
                    NotificationDestination.PostContext(postId = pId)
                } else {
                    NotificationDestination.FallbackFeed
                }
            }
            NotificationType.EVENT_UPDATE -> {
                val eId = payload.eventId.ifBlank { payload.targetId }
                if (isValidId(eId)) {
                    NotificationDestination.EventDetails(eventId = eId)
                } else {
                    NotificationDestination.FallbackFeed
                }
            }
            NotificationType.STORY_MENTION, NotificationType.STORY_REPLY -> {
                val sId = payload.targetId
                if (isValidId(sId)) {
                    NotificationDestination.StoryDetails(storyId = sId)
                } else {
                    NotificationDestination.FallbackFeed
                }
            }
            NotificationType.UNKNOWN -> NotificationDestination.FallbackFeed
        }
    }

    private fun resolveDirectTargetUid(
        payload: NotificationPayload,
        currentUserId: String?
    ): String {
        if (isValidId(payload.senderId) && payload.senderId != currentUserId) {
            return payload.senderId
        }
        // Fallback: extract peer UID from canonical chatId "uid1_uid2"
        if (payload.chatId.contains("_") && !currentUserId.isNullOrBlank()) {
            val parts = payload.chatId.split("_")
            val peer = parts.firstOrNull { it.isNotBlank() && it != currentUserId }
            if (!peer.isNullOrBlank()) return peer
        }
        return payload.targetId
    }

    /**
     * Generates a stable, non-zero notification ID so unrelated notifications stay
     * independent in the Android tray without overwriting each other.
     */
    fun computeNotificationId(payload: NotificationPayload): Int {
        val key = payload.notificationId.ifBlank {
            "${payload.type.wireValue}:${payload.targetId}:${payload.senderId}"
        }
        val hash = key.hashCode() and 0x7FFFFFFF
        return if (hash == 0) 1001 else hash
    }

    fun computeRequestCode(payload: NotificationPayload): Int {
        return computeNotificationId(payload)
    }
}
