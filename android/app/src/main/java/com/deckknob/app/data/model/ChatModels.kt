package com.deckknob.app.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

@IgnoreExtraProperties
data class ChatDto(
    val id: String = "",
    val type: String = "direct",
    val name: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    val ownerId: String? = null,
    val adminIds: List<String> = emptyList(),
    val memberCount: Int = 2,
    val participants: List<String> = emptyList(),
    val lastMessage: String? = null,
    val lastMessageAt: Timestamp? = null,
    val lastSenderId: String? = null,
    val readBy: List<String> = emptyList(),
    val otherUser: UserDto? = null,
    val lastSenderName: String? = null,
    val memberAvatars: List<String> = emptyList()
) {
    val isGroup: Boolean
        get() = type == "group"
}

@IgnoreExtraProperties
data class ChatMessageDto(
    val id: String = "",
    val senderId: String = "",
    val senderName: String? = null,
    val senderAvatar: String? = null,
    val text: String = "",
    val createdAt: Timestamp? = null,
    val messageType: String = "text", // "text", "image", "video", "gif"
    val mediaId: String = "",
    val mediaUrl: String = "",
    val thumbnailUrl: String = "",
    val caption: String = "",
    val mimeType: String = "",
    val fileSizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val expiryMode: String = "none", // "none", "view_once", "after_open", "after_send"
    val expiresAt: Timestamp? = null,
    val expiryDurationSeconds: Long = 0L,
    val firstOpenedAt: Timestamp? = null,
    val consumed: Boolean = false,
    val openedByUids: List<String> = emptyList()
) {
    val isMediaMessage: Boolean
        get() = messageType == "image" || messageType == "video" || messageType == "gif"

    val isDisappearing: Boolean
        get() = expiryMode != "none" && expiryMode.isNotBlank()
}

@IgnoreExtraProperties
data class GroupMemberDto(
    val uid: String = "",
    val role: String = "member", // "owner", "admin", "member"
    val addedByUid: String = "",
    val joinedAt: Timestamp? = null,
    val displayName: String = "",
    val username: String = "",
    val profilePic: String = ""
)

@IgnoreExtraProperties
data class GroupMediaDto(
    val id: String = "",
    val messageId: String = "",
    val groupId: String = "",
    val senderUid: String = "",
    val mediaType: String = "image", // "image", "video", "gif"
    val mediaUrl: String = "",
    val thumbnailUrl: String = "",
    val storagePath: String = "",
    val mimeType: String = "",
    val fileSizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val caption: String = "",
    val expiryMode: String = "none",
    val expiresAt: Timestamp? = null,
    val expiryDurationSeconds: Long = 0L,
    val firstOpenedAt: Timestamp? = null,
    val consumed: Boolean = false,
    val createdAt: Timestamp? = null
)

data class BatchAddMembersResult(
    val addedCount: Int = 0,
    val skippedExistingCount: Int = 0,
    val blockedCount: Int = 0,
    val failedUids: List<String> = emptyList()
)
