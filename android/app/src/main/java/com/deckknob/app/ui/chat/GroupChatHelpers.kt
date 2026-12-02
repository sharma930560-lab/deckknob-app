package com.deckknob.app.ui.chat

import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * UI model wrapping a [ChatMessageDto] with Instagram-style grouping & date-header metadata.
 */
data class GroupedChatMessage(
    val message: ChatMessageDto,
    val isMine: Boolean,
    val isFirstInGroup: Boolean,
    val isLastInGroup: Boolean,
    val showDateHeader: Boolean,
    val dateHeaderLabel: String?
)

/**
 * Resolves a human-readable display name for a message sender.
 * Never returns a raw Firebase UID.
 */
fun resolveSenderDisplayName(
    cachedUser: UserDto?,
    messageSenderName: String?
): String {
    val profileName = cachedUser?.name?.trim()?.ifBlank { null }
    if (profileName != null) return profileName

    val profileUsername = cachedUser?.username?.trim()?.ifBlank { null }
    if (profileUsername != null) return profileUsername

    val msgName = messageSenderName?.trim()?.ifBlank { null }
    if (msgName != null) return msgName

    return "DECKKNOB User"
}

/**
 * Resolves the sender's avatar URL, preferring the freshest cached user profile image
 * and falling back to the snapshot avatar stored on the message document.
 */
fun resolveSenderAvatarUrl(
    cachedUser: UserDto?,
    messageSenderAvatar: String?
): String? {
    val profilePic = cachedUser?.profilePic?.trim()?.ifBlank { null }
    if (profilePic != null) return profilePic

    return messageSenderAvatar?.trim()?.ifBlank { null }
}

/**
 * Formats the latest message preview for a group row in the inbox,
 * e.g. "Rahul: Hey everyone" or "You: Let's go".
 */
fun formatGroupInboxPreview(
    chat: ChatDto,
    currentUserId: String?,
    senderProfile: UserDto? = null
): String {
    val text = chat.lastMessage?.trim()?.ifBlank { null } ?: return "Group created"
    val lastSenderId = chat.lastSenderId?.trim()?.ifBlank { null } ?: return text

    // Initial system-like preview when group is newly created with no real messages yet
    if (text == "Group created") return text

    val senderPrefix = if (currentUserId != null && lastSenderId == currentUserId) {
        "You"
    } else {
        val resolved = chat.lastSenderName?.trim()?.ifBlank { null }
            ?: senderProfile?.name?.trim()?.ifBlank { null }
            ?: senderProfile?.username?.trim()?.ifBlank { null }
        resolved
    }

    return if (!senderPrefix.isNullOrBlank()) {
        "$senderPrefix: $text"
    } else {
        text
    }
}

/**
 * Groups consecutive messages from the same sender on the same calendar day
 * and inserts date header boundaries across different dates.
 */
fun buildGroupedMessages(
    messages: List<ChatMessageDto>,
    currentUserId: String?,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): List<GroupedChatMessage> {
    if (messages.isEmpty()) return emptyList()

    val dayKeys = messages.map { msg ->
        msg.createdAt?.toDate()?.let { date -> calendarDayKey(date, timeZone) }
    }

    return messages.mapIndexed { index, msg ->
        val isMine = currentUserId != null && msg.senderId == currentUserId
        val currentDay = dayKeys[index]
        val prevDay = if (index > 0) dayKeys[index - 1] else null
        val nextDay = if (index < messages.lastIndex) dayKeys[index + 1] else null

        val prevMsg = if (index > 0) messages[index - 1] else null
        val nextMsg = if (index < messages.lastIndex) messages[index + 1] else null

        val showDateHeader = when {
            currentDay == null -> false
            index == 0 -> true
            prevDay == null -> true
            currentDay != prevDay -> true
            else -> false
        }

        val dateHeaderLabel = if (showDateHeader && msg.createdAt != null) {
            formatDateHeader(msg.createdAt.toDate(), nowMillis, timeZone)
        } else {
            null
        }

        val sameSenderAsPrev = prevMsg != null &&
            prevMsg.senderId.isNotBlank() &&
            prevMsg.senderId == msg.senderId &&
            !showDateHeader

        val nextShowsDateHeader = nextDay != null && (currentDay == null || nextDay != currentDay)
        val sameSenderAsNext = nextMsg != null &&
            nextMsg.senderId.isNotBlank() &&
            nextMsg.senderId == msg.senderId &&
            !nextShowsDateHeader

        GroupedChatMessage(
            message = msg,
            isMine = isMine,
            isFirstInGroup = !sameSenderAsPrev,
            isLastInGroup = !sameSenderAsNext,
            showDateHeader = showDateHeader,
            dateHeaderLabel = dateHeaderLabel
        )
    }
}

private fun calendarDayKey(date: Date, timeZone: TimeZone): Int {
    val cal = Calendar.getInstance(timeZone).apply { time = date }
    return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
}

private fun formatDateHeader(date: Date, nowMillis: Long, timeZone: TimeZone): String {
    val todayKey = calendarDayKey(Date(nowMillis), timeZone)
    val yesterdayCal = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val yesterdayKey = calendarDayKey(yesterdayCal.time, timeZone)
    val targetKey = calendarDayKey(date, timeZone)

    return when (targetKey) {
        todayKey -> "Today"
        yesterdayKey -> "Yesterday"
        else -> {
            val fmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).apply {
                this.timeZone = timeZone
            }
            fmt.format(date)
        }
    }
}
