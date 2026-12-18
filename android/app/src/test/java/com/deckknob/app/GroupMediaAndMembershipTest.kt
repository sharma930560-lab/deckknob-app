package com.deckknob.app

import com.deckknob.app.data.model.BatchAddMembersResult
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.GroupMediaDto
import com.deckknob.app.data.repository.GifRepository
import com.deckknob.app.ui.chat.ExpiryOption
import com.deckknob.app.ui.chat.MediaExpiryHelper
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class GroupMediaAndMembershipTest {

    @Test
    fun expiryOptions_coverNormalViewOnceAndTimedModes() {
        val codes = ExpiryOption.entries.map { it.wireMode to it.durationSeconds }
        assertTrue(codes.contains("none" to 0L))
        assertTrue(codes.contains("view_once" to 0L))
        assertTrue(codes.contains("after_open" to 10L))
        assertTrue(codes.contains("after_open" to 30L))
        assertTrue(codes.contains("after_open" to 60L))
        assertTrue(codes.contains("after_send" to 3600L))
        assertTrue(codes.contains("after_send" to 86400L))
        assertTrue(codes.contains("after_send" to 604800L))
        assertTrue(ExpiryOption.VIEW_ONCE.requiresTrustedBackend)
        assertTrue(ExpiryOption.AFTER_OPEN_10S.requiresTrustedBackend)
        assertFalse(ExpiryOption.NONE.requiresTrustedBackend)
        assertFalse(ExpiryOption.AFTER_SEND_1H.requiresTrustedBackend)
    }

    @Test
    fun isMessageExpired_respectsViewOnceAndServerTimestamps() {
        val past = Timestamp(Date(1_000_000L))
        val future = Timestamp(Date(2_000_000_000_000L))
        val nowMs = 1_700_000_000_000L

        val normal = ChatMessageDto(id = "1", messageType = "image", expiryMode = "none")
        assertFalse(MediaExpiryHelper.isMessageExpired(normal, nowMs))

        val viewOnceUnopened = ChatMessageDto(id = "2", messageType = "image", expiryMode = "view_once", consumed = false)
        assertFalse(MediaExpiryHelper.isMessageExpired(viewOnceUnopened, nowMs))

        val viewOnceConsumed = ChatMessageDto(id = "3", messageType = "image", expiryMode = "view_once", consumed = true)
        assertTrue(MediaExpiryHelper.isMessageExpired(viewOnceConsumed, nowMs))

        val afterSendExpired = ChatMessageDto(id = "4", messageType = "video", expiryMode = "after_send", expiresAt = past)
        assertTrue(MediaExpiryHelper.isMessageExpired(afterSendExpired, nowMs))

        val afterSendActive = ChatMessageDto(id = "5", messageType = "video", expiryMode = "after_send", expiresAt = future)
        assertFalse(MediaExpiryHelper.isMessageExpired(afterSendActive, nowMs))

        val mediaDocExpired = GroupMediaDto(id = "m1", expiryMode = "after_open", expiresAt = past)
        assertTrue(MediaExpiryHelper.isMediaDocExpired(mediaDocExpired, nowMs))
    }

    @Test
    fun formatDuration_formatsUnits() {
        assertEquals("0s", MediaExpiryHelper.formatDuration(0L))
        assertEquals("9s", MediaExpiryHelper.formatDuration(9L))
        assertEquals("1m", MediaExpiryHelper.formatDuration(65L))
        assertEquals("1h", MediaExpiryHelper.formatDuration(3600L))
        assertEquals("1d", MediaExpiryHelper.formatDuration(86400L))
    }

    @Test
    fun previewTextForMessageType_neverLeaksRawUrls() {
        assertEquals("📷 Photo", MediaExpiryHelper.previewTextForMessageType("image", "none", ""))
        assertEquals("🎥 Video", MediaExpiryHelper.previewTextForMessageType("video", "none", ""))
        assertEquals("Sent a GIF", MediaExpiryHelper.previewTextForMessageType("gif", "none", ""))
        assertEquals("Sent a disappearing photo", MediaExpiryHelper.previewTextForMessageType("image", "view_once", "Secret"))
        assertEquals("Sent a disappearing video", MediaExpiryHelper.previewTextForMessageType("video", "after_send", "Secret"))
    }

    @Test
    fun messageDtoFlags_identifyMediaAndDisappearingCorrectly() {
        val textMsg = ChatMessageDto(id = "t", messageType = "text", expiryMode = "none")
        assertFalse(textMsg.isMediaMessage)
        assertFalse(textMsg.isDisappearing)

        val disappearingPhoto = ChatMessageDto(id = "p", messageType = "image", expiryMode = "view_once")
        assertTrue(disappearingPhoto.isMediaMessage)
        assertTrue(disappearingPhoto.isDisappearing)

        val gifMsg = ChatMessageDto(id = "g", messageType = "gif", expiryMode = "none")
        assertTrue(gifMsg.isMediaMessage)
        assertFalse(gifMsg.isDisappearing)
    }

    @Test
    fun batchAddMembersResult_preservesPartialSuccessAndFailureReasons() {
        val result = BatchAddMembersResult(
            addedCount = 2,
            skippedExistingCount = 1,
            blockedCount = 1,
            failedUids = listOf("u4")
        )
        assertEquals(2, result.addedCount)
        assertEquals(1, result.skippedExistingCount)
        assertEquals(1, result.blockedCount)
        assertEquals(listOf("u4"), result.failedUids)
    }
}
