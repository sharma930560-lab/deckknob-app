package com.deckknob.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.ui.chat.ExpiryOption
import com.deckknob.app.ui.chat.GifPickerSheet
import com.deckknob.app.ui.chat.GroupChatContent
import com.deckknob.app.ui.chat.MediaUploadState
import com.deckknob.app.ui.chat.MediaViewerDialog
import com.deckknob.app.ui.chat.PendingMediaAttachment
import com.deckknob.app.ui.theme.DeckKnobTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.Date

class GroupMediaE2EEmulatorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun saveEmulatorScreenshot(name: String) {
        composeRule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "e2e_screenshots")
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, "$name.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bitmap.recycle()
    }

    @Test
    fun e2e_scenarioA_normalImageUploadProgressRetryAndViewer() {
        var retried = false
        var showViewer by mutableStateOf(false)
        val pending = listOf(
            PendingMediaAttachment(
                id = "att_prog",
                uri = Uri.parse("content://media/external/images/1"),
                isVideo = false,
                progress = 65,
                state = MediaUploadState.UPLOADING
            ),
            PendingMediaAttachment(
                id = "att_fail",
                uri = Uri.parse("content://media/external/images/2"),
                isVideo = false,
                progress = 0,
                state = MediaUploadState.FAILED,
                errorMessage = "Network error"
            )
        )
        val receivedMsg = ChatMessageDto(
            id = "msg_img_1",
            senderId = "userA",
            senderName = "User A (Owner)",
            messageType = "image",
            mediaUrl = "https://res.cloudinary.com/mmdsfe3u/image/upload/sample.jpg",
            thumbnailUrl = "https://res.cloudinary.com/mmdsfe3u/image/upload/sample.jpg",
            caption = "Soundcheck photo",
            expiryMode = "none",
            createdAt = Timestamp(Date())
        )

        composeRule.setContent {
            DeckKnobTheme {
                GroupChatContent(
                    groupId = "e2e_group_1",
                    group = ChatDto(id = "e2e_group_1", name = "E2E Test Crew", type = "group", memberCount = 2),
                    messages = listOf(receivedMsg),
                    participantProfiles = mapOf(
                        "userA" to UserDto(uid = "userA", name = "User A", username = "usera"),
                        "userB" to UserDto(uid = "userB", name = "User B", username = "userb")
                    ),
                    currentUserId = "userB",
                    messageInput = "",
                    onMessageInputChange = {},
                    isSending = false,
                    isLoading = false,
                    errorMessage = null,
                    onSendMessage = {},
                    onBack = {},
                    onOpenGroupDetails = {},
                    pendingAttachments = pending,
                    onRetryUpload = { retried = true },
                    onOpenMediaMessage = { showViewer = true }
                )
                if (showViewer) {
                    MediaViewerDialog(
                        mediaUrl = receivedMsg.mediaUrl,
                        mediaType = "image",
                        caption = receivedMsg.caption,
                        allowDownload = true,
                        onDismiss = { showViewer = false }
                    )
                }
            }
        }

        composeRule.onNodeWithText("65%").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertIsDisplayed().performClick()
        assertTrue(retried)
        composeRule.onNodeWithText("Soundcheck photo").assertIsDisplayed()
        saveEmulatorScreenshot("e2e_image_upload_retry")

        composeRule.onNodeWithContentDescription("image").performClick()
        composeRule.waitForIdle()
        saveEmulatorScreenshot("e2e_image_viewer")
    }

    @Test
    fun e2e_scenarioB_normalVideoPlaybackControls() {
        var showVideoViewer by mutableStateOf(false)
        val videoMsg = ChatMessageDto(
            id = "msg_vid_1",
            senderId = "userA",
            senderName = "User A (Owner)",
            messageType = "video",
            mediaUrl = "https://res.cloudinary.com/mmdsfe3u/video/upload/samples/sea-turtle.mp4",
            thumbnailUrl = "https://res.cloudinary.com/mmdsfe3u/video/upload/samples/sea-turtle.jpg",
            caption = "Club clip",
            durationMs = 45000L,
            expiryMode = "none",
            createdAt = Timestamp(Date())
        )

        composeRule.setContent {
            DeckKnobTheme {
                GroupChatContent(
                    groupId = "e2e_group_1",
                    group = ChatDto(id = "e2e_group_1", name = "E2E Test Crew", type = "group", memberCount = 2),
                    messages = listOf(videoMsg),
                    participantProfiles = mapOf("userA" to UserDto(uid = "userA", name = "User A", username = "usera")),
                    currentUserId = "userB",
                    messageInput = "",
                    onMessageInputChange = {},
                    isSending = false,
                    isLoading = false,
                    errorMessage = null,
                    onSendMessage = {},
                    onBack = {},
                    onOpenGroupDetails = {},
                    onOpenMediaMessage = { showVideoViewer = true }
                )
                if (showVideoViewer) {
                    MediaViewerDialog(
                        mediaUrl = videoMsg.mediaUrl,
                        mediaType = "video",
                        caption = videoMsg.caption,
                        allowDownload = true,
                        onDismiss = { showVideoViewer = false }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Club clip").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Play video").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("video").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Close").assertIsDisplayed()
        saveEmulatorScreenshot("e2e_video_viewer")
    }

    @Test
    fun e2e_scenarioCDE_afterSendActiveAndExpiredPlusViewOnceAndAfterOpenDisabled() {
        assertFalse(
            "View Once & After Open must stay disabled on Spark Free",
            BuildConfig.ENABLE_PRIVATE_DISAPPEARING_MEDIA
        )
        val activeAfterSend = ChatMessageDto(
            id = "msg_as_active",
            senderId = "userA",
            messageType = "image",
            expiryMode = "after_send",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 3_600_000L)),
            createdAt = Timestamp(Date())
        )
        val expiredAfterSend = ChatMessageDto(
            id = "msg_as_expired",
            senderId = "userA",
            messageType = "image",
            expiryMode = "after_send",
            expiresAt = Timestamp(Date(System.currentTimeMillis() - 60_000L)),
            createdAt = Timestamp(Date(System.currentTimeMillis() - 120_000L))
        )
        val pending = listOf(
            PendingMediaAttachment(id = "att_as", uri = Uri.parse("content://media/external/images/3"), isVideo = false)
        )

        composeRule.setContent {
            DeckKnobTheme {
                GroupChatContent(
                    groupId = "e2e_group_1",
                    group = ChatDto(id = "e2e_group_1", name = "E2E Test Crew", type = "group", memberCount = 2),
                    messages = listOf(activeAfterSend, expiredAfterSend),
                    participantProfiles = mapOf("userA" to UserDto(uid = "userA", name = "User A", username = "usera")),
                    currentUserId = "userB",
                    messageInput = "",
                    onMessageInputChange = {},
                    isSending = false,
                    isLoading = false,
                    errorMessage = null,
                    onSendMessage = {},
                    onBack = {},
                    onOpenGroupDetails = {},
                    pendingAttachments = pending,
                    selectedExpiryOption = ExpiryOption.AFTER_SEND_1H
                )
            }
        }

        composeRule.onNodeWithText("Disappearing photo").assertIsDisplayed()
        composeRule.onNodeWithText("Media expired").assertIsDisplayed()
        composeRule.onNode(hasText("View once (Unavailable)")).assertIsNotEnabled()
        composeRule.onNode(hasText("10s after opening (Unavailable)")).assertIsNotEnabled()
        composeRule.onNodeWithText("View Once & After Open are disabled on Spark Free (requires Blaze private-media backend). Normal & After Send sharing remain active.")
            .assertExists()
        saveEmulatorScreenshot("e2e_after_send_and_view_once_disabled")
    }

    @Test
    fun e2e_scenarioF_gifMissingProviderKeyState() {
        composeRule.setContent {
            DeckKnobTheme {
                GifPickerSheet(
                    gifs = emptyList(),
                    query = "",
                    isLoading = false,
                    errorMessage = "GIF provider API key is not configured. Set GIPHY_API_KEY or TENOR_API_KEY in gradle.properties.",
                    onQueryChange = {},
                    onCategorySelected = {},
                    onSelectGif = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithText("Send a GIF").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Send a GIF").assertIsDisplayed()
        composeRule.onNodeWithText("GIF provider API key is not configured. Set GIPHY_API_KEY or TENOR_API_KEY in gradle.properties.")
            .assertIsDisplayed()
        saveEmulatorScreenshot("e2e_gif_missing_key")
    }
}
