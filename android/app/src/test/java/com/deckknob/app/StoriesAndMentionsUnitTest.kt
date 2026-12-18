package com.deckknob.app

import com.deckknob.app.data.model.StoryAudienceType
import com.deckknob.app.data.model.StoryDto
import com.deckknob.app.data.model.StoryHighlightDto
import com.deckknob.app.data.model.StoryMentionPermission
import com.deckknob.app.data.model.StoryReplyPermission
import com.deckknob.app.data.model.StorySlideDraft
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryStickerType
import com.deckknob.app.data.model.StoryTextLayer
import com.deckknob.app.data.model.StoryUserGroup
import com.deckknob.app.notifications.NotificationDestination
import com.deckknob.app.notifications.NotificationRouter
import com.deckknob.app.notifications.NotificationType
import com.deckknob.app.ui.stories.buildAdjustmentColorFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoriesAndMentionsUnitTest {

    @Test
    fun storyDto_defaultsRemainBackwardCompatible() {
        val story = StoryDto(
            id = "s1",
            authorId = "u1",
            authorUsername = "dj_alpha",
            mediaUrl = "https://example.com/s1.jpg"
        )
        assertEquals("image", story.mediaType)
        assertEquals("everyone", story.audience)
        assertEquals("everyone", story.replyPermission)
        assertTrue(story.allowSharing)
        assertFalse(story.isArchived)
        assertTrue(story.textLayers.isEmpty())
        assertTrue(story.stickers.isEmpty())
        assertTrue(story.mentionedUserIds.isEmpty())
    }

    @Test
    fun storyEnums_haveExpectedWireValues() {
        assertEquals("close_friends", StoryAudienceType.CLOSE_FRIENDS.wireValue)
        assertEquals("following", StoryMentionPermission.FOLLOWING.wireValue)
        assertEquals("nobody", StoryMentionPermission.NOBODY.wireValue)
        assertEquals("off", StoryReplyPermission.OFF.wireValue)
        assertEquals(16, StoryStickerType.entries.size)
    }

    @Test
    fun buildAdjustmentColorFilter_returnsNullForIdentityAndNonNullForMonoOrAdjusted() {
        assertNull(buildAdjustmentColorFilter("normal", 0f, 1f, 1f))
        assertNotNull(buildAdjustmentColorFilter("mono", 0f, 1f, 1f))
        assertNotNull(buildAdjustmentColorFilter("normal", 0.2f, 1.1f, 1.0f))
    }

    @Test
    fun notificationRouter_parsesAndResolvesStoryMentionAndReply() {
        val mentionPayload = NotificationRouter.parsePayload(
            mapOf(
                "type" to "story_mention",
                "storyId" to "story_123",
                "senderId" to "author_99",
                "body" to "@author_99 mentioned you in their story"
            )
        )
        assertEquals(NotificationType.STORY_MENTION, mentionPayload.type)
        assertEquals("story_123", mentionPayload.targetId)
        val mentionDest = NotificationRouter.resolveDestination(mentionPayload, currentUserId = "u1")
        assertTrue(mentionDest is NotificationDestination.StoryDetails)
        assertEquals("story_123", (mentionDest as NotificationDestination.StoryDetails).storyId)

        val replyPayload = NotificationRouter.parsePayload(
            mapOf(
                "type" to "story_reply",
                "storyId" to "story_456",
                "chatId" to "dm_chat_1",
                "senderId" to "fan_1"
            )
        )
        assertEquals(NotificationType.STORY_REPLY, replyPayload.type)
        val replyDest = NotificationRouter.resolveDestination(replyPayload, currentUserId = "u1")
        assertTrue(replyDest is NotificationDestination.StoryDetails)
        assertEquals("story_456", (replyDest as NotificationDestination.StoryDetails).storyId)
    }

    @Test
    fun storyUserGroupAndHighlight_holdExpectedState() {
        val sticker = StorySticker(
            type = StoryStickerType.MENTION.wireValue,
            mentionedUserId = "u2",
            mentionedUsername = "friend_dj"
        )
        val textLayer = StoryTextLayer(text = "Live Tonight", highlightStyle = "solid")
        val draft = StorySlideDraft(
            textLayers = listOf(textLayer),
            stickers = listOf(sticker)
        )
        assertEquals(1, draft.textLayers.size)
        assertEquals(1, draft.stickers.size)
        assertEquals("friend_dj", draft.stickers.first().mentionedUsername)

        val group = StoryUserGroup(
            authorId = "u1",
            authorUsername = "dj_alpha",
            authorAvatar = "",
            stories = listOf(StoryDto(id = "s1", authorId = "u1")),
            hasUnseen = true,
            hasCloseFriends = true,
            latestTimestampMs = 1000L
        )
        assertTrue(group.hasCloseFriends)
        assertTrue(group.hasUnseen)

        val highlight = StoryHighlightDto(
            id = "hl_1",
            ownerId = "u1",
            title = "Ibiza 2026",
            storyIds = listOf("s1")
        )
        assertEquals("Ibiza 2026", highlight.title)
    }
}
