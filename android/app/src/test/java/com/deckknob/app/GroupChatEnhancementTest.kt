package com.deckknob.app

import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.ui.chat.buildGroupedMessages
import com.deckknob.app.ui.chat.formatGroupInboxPreview
import com.deckknob.app.ui.chat.resolveSenderAvatarUrl
import com.deckknob.app.ui.chat.resolveSenderDisplayName
import com.google.firebase.Timestamp
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class GroupChatEnhancementTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun ts(year: Int, month: Int, day: Int, hour: Int, min: Int): Timestamp {
        val cal = Calendar.getInstance(utc).apply {
            set(year, month, day, hour, min, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return Timestamp(cal.time)
    }

    @Test
    fun testSenderDisplayNameFallbackAndNoRawUidExposure() {
        val fullProfile = UserDto(uid = "uid_123", username = "rahul_dj", name = "Rahul Sharma")
        assertEquals("Rahul Sharma", resolveSenderDisplayName(fullProfile, "Old Name"))

        val usernameOnlyProfile = UserDto(uid = "uid_123", username = "rahul_dj", name = "")
        assertEquals("rahul_dj", resolveSenderDisplayName(usernameOnlyProfile, "Old Name"))

        // Deleted/missing profile falls back to message snapshot name
        assertEquals("Snapshot Name", resolveSenderDisplayName(null, "Snapshot Name"))

        // Missing profile & missing snapshot name falls back to safe label, NEVER raw UID
        val fallback = resolveSenderDisplayName(null, null)
        assertEquals("DECKKNOB User", fallback)
        assertFalse(fallback.contains("uid_"))
    }

    @Test
    fun testSenderAvatarResolutionAndFallback() {
        val withProfilePic = UserDto(uid = "u1", profilePic = "https://cdn.deckknob.com/rahul.jpg")
        assertEquals(
            "https://cdn.deckknob.com/rahul.jpg",
            resolveSenderAvatarUrl(withProfilePic, "https://old.jpg")
        )

        val emptyProfilePic = UserDto(uid = "u1", profilePic = "")
        assertEquals(
            "https://old.jpg",
            resolveSenderAvatarUrl(emptyProfilePic, "https://old.jpg")
        )

        // Missing both -> null (triggers default DECKKNOB avatar icon)
        assertNull(resolveSenderAvatarUrl(null, null))
        assertNull(resolveSenderAvatarUrl(UserDto(uid = "u1", profilePic = "  "), "  "))
    }

    @Test
    fun testConsecutiveMessageGroupingAndSenderChange() {
        val day = ts(2026, Calendar.DECEMBER, 2, 10, 0)
        val messages = listOf(
            ChatMessageDto(id = "m1", senderId = "rahul", text = "Hey everyone!", createdAt = day),
            ChatMessageDto(id = "m2", senderId = "rahul", text = "Is anyone available tonight?", createdAt = day),
            ChatMessageDto(id = "m3", senderId = "rahul", text = "Let's plan something.", createdAt = day),
            ChatMessageDto(id = "m4", senderId = "aman", text = "Yes, I'm available.", createdAt = day),
            ChatMessageDto(id = "m5", senderId = "me", text = "Count me in!", createdAt = day),
            ChatMessageDto(id = "m6", senderId = "me", text = "9 PM works.", createdAt = day)
        )

        val grouped = buildGroupedMessages(
            messages = messages,
            currentUserId = "me",
            nowMillis = day.toDate().time,
            timeZone = utc
        )

        assertEquals(6, grouped.size)

        // Rahul's 3 consecutive messages
        assertTrue(grouped[0].isFirstInGroup)
        assertFalse(grouped[0].isLastInGroup)
        assertFalse(grouped[0].isMine)

        assertFalse(grouped[1].isFirstInGroup)
        assertFalse(grouped[1].isLastInGroup)

        assertFalse(grouped[2].isFirstInGroup)
        assertTrue(grouped[2].isLastInGroup)

        // Aman starts a new group
        assertTrue(grouped[3].isFirstInGroup)
        assertTrue(grouped[3].isLastInGroup)
        assertFalse(grouped[3].isMine)

        // Own messages grouped
        assertTrue(grouped[4].isMine)
        assertTrue(grouped[4].isFirstInGroup)
        assertFalse(grouped[4].isLastInGroup)

        assertTrue(grouped[5].isMine)
        assertFalse(grouped[5].isFirstInGroup)
        assertTrue(grouped[5].isLastInGroup)
    }

    @Test
    fun testCrossDateGroupingAndDateHeaderLabels() {
        val yesterday = ts(2026, Calendar.DECEMBER, 1, 23, 55)
        val today = ts(2026, Calendar.DECEMBER, 2, 0, 5)
        val older = ts(2026, Calendar.NOVEMBER, 20, 14, 0)

        val messages = listOf(
            ChatMessageDto(id = "m0", senderId = "rahul", text = "Older msg", createdAt = older),
            ChatMessageDto(id = "m1", senderId = "rahul", text = "Late night", createdAt = yesterday),
            ChatMessageDto(id = "m2", senderId = "rahul", text = "After midnight", createdAt = today)
        )

        val grouped = buildGroupedMessages(
            messages = messages,
            currentUserId = "me",
            nowMillis = today.toDate().time,
            timeZone = utc
        )

        // Even though senderId is "rahul" for all 3, date changes force new headers & new visual groups
        assertTrue(grouped[0].showDateHeader)
        assertEquals("Nov 20, 2026", grouped[0].dateHeaderLabel)
        assertTrue(grouped[0].isFirstInGroup)
        assertTrue(grouped[0].isLastInGroup)

        assertTrue(grouped[1].showDateHeader)
        assertEquals("Yesterday", grouped[1].dateHeaderLabel)
        assertTrue(grouped[1].isFirstInGroup)
        assertTrue(grouped[1].isLastInGroup)

        assertTrue(grouped[2].showDateHeader)
        assertEquals("Today", grouped[2].dateHeaderLabel)
        assertTrue(grouped[2].isFirstInGroup)
        assertTrue(grouped[2].isLastInGroup)
    }

    @Test
    fun testGroupInboxPreviewIncludesSenderName() {
        val groupWithOtherSender = ChatDto(
            id = "g1",
            type = "group",
            name = "Berlin Crew",
            lastMessage = "Hey everyone",
            lastSenderId = "uid_rahul",
            lastSenderName = "Rahul"
        )
        assertEquals("Rahul: Hey everyone", formatGroupInboxPreview(groupWithOtherSender, "uid_me"))

        val groupWithOwnMessage = groupWithOtherSender.copy(
            lastSenderId = "uid_me",
            lastSenderName = "Me"
        )
        assertEquals("You: Hey everyone", formatGroupInboxPreview(groupWithOwnMessage, "uid_me"))

        val newlyCreatedGroup = ChatDto(
            id = "g2",
            type = "group",
            name = "New Crew",
            lastMessage = "Group created",
            lastSenderId = "uid_me"
        )
        assertEquals("Group created", formatGroupInboxPreview(newlyCreatedGroup, "uid_me"))
    }
}
