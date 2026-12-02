package com.deckknob.app

import com.deckknob.app.notifications.ActiveScreenTracker
import com.deckknob.app.notifications.NotificationChannels
import com.deckknob.app.notifications.NotificationDeepLinkHolder
import com.deckknob.app.notifications.NotificationDestination
import com.deckknob.app.notifications.NotificationPayload
import com.deckknob.app.notifications.NotificationRouter
import com.deckknob.app.notifications.NotificationType
import org.junit.Assert.*
import org.junit.Test

class NotificationRouterTest {

    @Test
    fun testNotificationTypeMapping() {
        assertEquals(NotificationType.DIRECT_MESSAGE, NotificationType.fromWireValue("direct_message"))
        assertEquals(NotificationType.DIRECT_MESSAGE, NotificationType.fromWireValue("dm"))
        assertEquals(NotificationType.GROUP_MESSAGE, NotificationType.fromWireValue("group_message"))
        assertEquals(NotificationType.GROUP_MESSAGE, NotificationType.fromWireValue("group_chat"))
        assertEquals(NotificationType.NEW_FOLLOWER, NotificationType.fromWireValue("new_follower"))
        assertEquals(NotificationType.POST_LIKE, NotificationType.fromWireValue("post_like"))
        assertEquals(NotificationType.POST_COMMENT, NotificationType.fromWireValue("post_comment"))
        assertEquals(NotificationType.EVENT_UPDATE, NotificationType.fromWireValue("event_update"))
        assertEquals(NotificationType.UNKNOWN, NotificationType.fromWireValue("nonexistent_type"))
        assertEquals(NotificationType.UNKNOWN, NotificationType.fromWireValue(null))
    }

    @Test
    fun testPayloadParsingAndDestinationResolution() {
        // Direct message
        val dmPayload = NotificationRouter.parsePayload(
            mapOf(
                "notificationId" to "n_dm_1",
                "type" to "direct_message",
                "title" to "Rahul Sharma",
                "body" to "Are you spinning tonight?",
                "senderId" to "uid_rahul",
                "recipientId" to "uid_aman",
                "chatId" to "uid_aman_uid_rahul"
            )
        )
        assertEquals(
            NotificationDestination.DirectChat(targetUid = "uid_rahul", chatId = "uid_aman_uid_rahul"),
            NotificationRouter.resolveDestination(dmPayload, "uid_aman")
        )

        // Group message
        val grpPayload = NotificationRouter.parsePayload(
            mapOf(
                "notificationId" to "n_grp_1",
                "type" to "group_message",
                "title" to "Berlin Bass",
                "body" to "Rahul: See you at 11",
                "senderId" to "uid_rahul",
                "recipientId" to "uid_aman",
                "groupId" to "group_123"
            )
        )
        assertEquals(
            NotificationDestination.GroupChat(groupId = "group_123"),
            NotificationRouter.resolveDestination(grpPayload, "uid_aman")
        )

        // New follower
        val followPayload = NotificationRouter.parsePayload(
            mapOf(
                "notificationId" to "n_fol_1",
                "type" to "new_follower",
                "senderId" to "uid_kash",
                "recipientId" to "uid_aman"
            )
        )
        assertEquals(
            NotificationDestination.UserProfile(uid = "uid_kash"),
            NotificationRouter.resolveDestination(followPayload, "uid_aman")
        )

        // Post like & comment
        val likePayload = NotificationRouter.parsePayload(
            mapOf("type" to "post_like", "postId" to "post_99", "recipientId" to "uid_aman")
        )
        assertEquals(
            NotificationDestination.PostContext(postId = "post_99"),
            NotificationRouter.resolveDestination(likePayload, "uid_aman")
        )

        // Event update
        val eventPayload = NotificationRouter.parsePayload(
            mapOf("type" to "event_update", "eventId" to "evt_42", "recipientId" to "uid_aman")
        )
        assertEquals(
            NotificationDestination.EventDetails(eventId = "evt_42"),
            NotificationRouter.resolveDestination(eventPayload, "uid_aman")
        )
    }

    @Test
    fun testInvalidIdsUnknownTypeAndCrossAccountGuardFallback() {
        // Unknown type -> FallbackFeed
        val unknown = NotificationRouter.parsePayload(mapOf("type" to "weird_event", "targetId" to "123"))
        assertEquals(NotificationDestination.FallbackFeed, NotificationRouter.resolveDestination(unknown, "uid_aman"))

        // Path traversal / invalid ID -> FallbackFeed
        val invalidId = NotificationRouter.parsePayload(mapOf("type" to "group_message", "groupId" to "../admin"))
        assertEquals(NotificationDestination.FallbackFeed, NotificationRouter.resolveDestination(invalidId, "uid_aman"))

        // Missing ID -> FallbackFeed
        val missingId = NotificationRouter.parsePayload(mapOf("type" to "event_update"))
        assertEquals(NotificationDestination.FallbackFeed, NotificationRouter.resolveDestination(missingId, "uid_aman"))

        // Cross-account recipientId mismatch -> FallbackFeed
        val wrongAccount = NotificationRouter.parsePayload(
            mapOf("type" to "direct_message", "senderId" to "uid_rahul", "recipientId" to "uid_other")
        )
        assertEquals(NotificationDestination.FallbackFeed, NotificationRouter.resolveDestination(wrongAccount, "uid_aman"))
    }

    @Test
    fun testNotificationIdUniquenessAndNonZero() {
        val p1 = NotificationPayload(notificationId = "dm_1", type = NotificationType.DIRECT_MESSAGE, targetId = "u1")
        val p2 = NotificationPayload(notificationId = "dm_2", type = NotificationType.DIRECT_MESSAGE, targetId = "u2")
        val p3 = NotificationPayload(notificationId = "grp_1", type = NotificationType.GROUP_MESSAGE, targetId = "g1")

        val id1 = NotificationRouter.computeNotificationId(p1)
        val id2 = NotificationRouter.computeNotificationId(p2)
        val id3 = NotificationRouter.computeNotificationId(p3)

        assertTrue(id1 > 0)
        assertTrue(id2 > 0)
        assertTrue(id3 > 0)
        assertNotEquals(id1, id2)
        assertNotEquals(id1, id3)
        assertEquals(id1, NotificationRouter.computeRequestCode(p1))
    }

    @Test
    fun testDuplicateIntentPreventionAndAccountClear() {
        val holder = NotificationDeepLinkHolder()
        val payload = NotificationPayload(notificationId = "notif_abc", type = NotificationType.GROUP_MESSAGE, groupId = "g1")

        holder.enqueue(payload)
        assertEquals("notif_abc", holder.pendingPayload.value?.notificationId)

        holder.markConsumed("notif_abc")
        assertNull(holder.pendingPayload.value)

        // Re-enqueuing the same notificationId must be ignored
        holder.enqueue(payload)
        assertNull(holder.pendingPayload.value)

        // Different notification works, and clear() wipes it on logout
        val payload2 = NotificationPayload(notificationId = "notif_xyz", type = NotificationType.DIRECT_MESSAGE, senderId = "u2")
        holder.enqueue(payload2)
        assertNotNull(holder.pendingPayload.value)
        holder.clear()
        assertNull(holder.pendingPayload.value)
    }

    @Test
    fun testForegroundActiveChatSuppression() {
        val tracker = ActiveScreenTracker()
        tracker.isAppInForeground = true
        tracker.activeDirectChatPeerUid = "uid_rahul"
        tracker.activeGroupChatId = "grp_1"

        assertTrue(tracker.shouldSuppressTrayNotification(NotificationDestination.DirectChat("uid_rahul")))
        assertFalse(tracker.shouldSuppressTrayNotification(NotificationDestination.DirectChat("uid_other")))
        assertTrue(tracker.shouldSuppressTrayNotification(NotificationDestination.GroupChat("grp_1")))
        assertFalse(tracker.shouldSuppressTrayNotification(NotificationDestination.GroupChat("grp_2")))
        assertFalse(tracker.shouldSuppressTrayNotification(NotificationDestination.EventDetails("evt_1")))

        tracker.isAppInForeground = false
        assertFalse(tracker.shouldSuppressTrayNotification(NotificationDestination.DirectChat("uid_rahul")))
    }

    @Test
    fun testChannelMappingPerType() {
        assertEquals(NotificationChannels.MESSAGES, NotificationChannels.channelForType(NotificationType.DIRECT_MESSAGE))
        assertEquals(NotificationChannels.GROUP_MESSAGES, NotificationChannels.channelForType(NotificationType.GROUP_MESSAGE))
        assertEquals(NotificationChannels.SOCIAL, NotificationChannels.channelForType(NotificationType.NEW_FOLLOWER))
        assertEquals(NotificationChannels.POSTS, NotificationChannels.channelForType(NotificationType.POST_LIKE))
        assertEquals(NotificationChannels.POSTS, NotificationChannels.channelForType(NotificationType.POST_COMMENT))
        assertEquals(NotificationChannels.EVENTS, NotificationChannels.channelForType(NotificationType.EVENT_UPDATE))
    }
}
