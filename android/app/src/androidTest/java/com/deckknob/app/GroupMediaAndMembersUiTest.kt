package com.deckknob.app

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.repository.GifRepository
import com.deckknob.app.ui.chat.AddGroupMembersSheet
import com.deckknob.app.ui.chat.ExpiryOption
import com.deckknob.app.ui.chat.GifPickerSheet
import com.deckknob.app.ui.chat.GroupChatContent
import com.deckknob.app.ui.chat.PendingMediaAttachment
import com.deckknob.app.ui.theme.DeckKnobTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GroupMediaAndMembersUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun groupChatContent_showsAttachmentMenuAndExpiryOptions() {
        var selectedExpiry = ExpiryOption.AFTER_SEND_1H
        val pending = listOf(
            PendingMediaAttachment(id = "att1", uri = Uri.parse("content://media/external/images/1"), isVideo = false)
        )

        composeRule.setContent {
            DeckKnobTheme {
                GroupChatContent(
                    groupId = "g1",
                    group = ChatDto(id = "g1", name = "Berlin Crew", type = "group", memberCount = 12),
                    messages = listOf(
                        ChatMessageDto(
                            id = "m1",
                            senderId = "u2",
                            messageType = "image",
                            expiryMode = "view_once",
                            consumed = false
                        ),
                        ChatMessageDto(
                            id = "m2",
                            senderId = "u2",
                            messageType = "image",
                            expiryMode = "view_once",
                            consumed = true
                        )
                    ),
                    participantProfiles = mapOf("u2" to UserDto(uid = "u2", name = "Alex", username = "alexdj")),
                    currentUserId = "u1",
                    messageInput = "",
                    onMessageInputChange = {},
                    isSending = false,
                    isLoading = false,
                    errorMessage = null,
                    onSendMessage = {},
                    onBack = {},
                    onOpenGroupDetails = {},
                    pendingAttachments = pending,
                    selectedExpiryOption = selectedExpiry,
                    onSelectExpiryOption = { selectedExpiry = it }
                )
            }
        }

        composeRule.onNodeWithText("1 attachment(s) ready").assertIsDisplayed()
        composeRule.onNode(hasText("View once (Unavailable)"))
            .assertIsNotEnabled()
        composeRule.onNode(hasText("Normal") and hasClickAction())
            .performClick()
        assertEquals(ExpiryOption.NONE, selectedExpiry)
        composeRule.onNodeWithText("View Once & After Open are disabled on Spark Free (requires Blaze private-media backend). Normal & After Send sharing remain active.")
            .assertExists()

        composeRule.waitForIdle()
        composeRule.onNodeWithText("View-once photo").assertExists()
        composeRule.onNodeWithText("Opened").assertExists()

        composeRule.onNodeWithContentDescription("Attachments").performClick()
        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithText("Photos").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Photos").assertExists()
        composeRule.onNodeWithText("Video").assertExists()
        composeRule.onNodeWithText("Camera").assertExists()
    }

    @Test
    fun gifPickerSheet_showsMissingProviderErrorWithoutFakeResults() {
        composeRule.setContent {
            DeckKnobTheme {
                GifPickerSheet(
                    gifs = emptyList(),
                    query = "",
                    isLoading = false,
                    errorMessage = "GIF provider is not configured. Set GIPHY_API_KEY or TENOR_API_KEY in local.properties.",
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
        composeRule.onNodeWithText("GIF provider is not configured. Set GIPHY_API_KEY or TENOR_API_KEY in local.properties.")
            .assertIsDisplayed()
    }

    @Test
    fun addGroupMembersSheet_rendersCandidatesAndSelectAll() {
        var selectAllClicked = false
        composeRule.setContent {
            DeckKnobTheme {
                AddGroupMembersSheet(
                    query = "",
                    onQueryChange = {},
                    searchResults = listOf(
                        UserDto(uid = "u1", name = "Maya", username = "mayadj"),
                        UserDto(uid = "u2", name = "Liam", username = "liambeats")
                    ),
                    selectedCandidates = listOf(UserDto(uid = "u1", name = "Maya", username = "mayadj")),
                    existingMemberUids = setOf("owner1"),
                    isSearching = false,
                    isAdding = false,
                    onToggleCandidate = {},
                    onSelectAllVisible = { selectAllClicked = true },
                    onRemoveCandidate = {},
                    onConfirmAdd = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 3000) {
            composeRule.onAllNodesWithText("Add Members").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Add Members").assertIsDisplayed()
        composeRule.onNodeWithText("Select all").assertIsDisplayed().performClick()
        assertEquals(true, selectAllClicked)
        composeRule.onNodeWithText("Add 1 Member(s)").assertExists()
    }

    @Test
    fun gifRepositoryParsers_extractGiphyAndTenorResultsOnAndroid() {
        val giphyJson = """
            {
              "data": [
                {
                  "id": "g123",
                  "title": "DJ Spin",
                  "images": {
                    "fixed_width": { "url": "https://media.giphy.com/g123_preview.gif", "width": "200", "height": "150" },
                    "original": { "url": "https://media.giphy.com/g123_orig.gif" }
                  }
                }
              ]
            }
        """.trimIndent()
        val giphyItems = GifRepository.parseGiphyJson(giphyJson)
        assertEquals(1, giphyItems.size)
        assertEquals("g123", giphyItems[0].id)
        assertEquals("https://media.giphy.com/g123_preview.gif", giphyItems[0].previewUrl)
        assertEquals("https://media.giphy.com/g123_orig.gif", giphyItems[0].fullUrl)

        val tenorJson = """
            {
              "results": [
                {
                  "id": "t456",
                  "content_description": "Party Lights",
                  "media_formats": {
                    "tinygif": { "url": "https://media.tenor.com/t456_tiny.gif", "dims": [220, 180] },
                    "gif": { "url": "https://media.tenor.com/t456.gif" }
                  }
                }
              ]
            }
        """.trimIndent()
        val tenorItems = GifRepository.parseTenorJson(tenorJson)
        assertEquals(1, tenorItems.size)
        assertEquals("t456", tenorItems[0].id)
        assertEquals("https://media.tenor.com/t456_tiny.gif", tenorItems[0].previewUrl)
        assertEquals("https://media.tenor.com/t456.gif", tenorItems[0].fullUrl)
    }
}
