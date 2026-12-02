package com.deckknob.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.ui.chat.GroupChatContent
import com.deckknob.app.ui.theme.DeckKnobTheme
import com.google.firebase.Timestamp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.Date

@RunWith(AndroidJUnit4::class)
class GroupChatUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun groupChat_rendersInstagramStyleGroupingSenderNamesAndFallbacks() {
        val now = Timestamp(Date())
        val group = ChatDto(
            id = "grp_test_ui",
            type = "group",
            name = "Berlin Bass Crew",
            memberCount = 4,
            participants = listOf("me", "uid_rahul", "uid_aman", "uid_deleted")
        )

        val profiles = mapOf(
            "uid_rahul" to UserDto(
                uid = "uid_rahul",
                username = "rahul_dj",
                name = "Rahul Sharma",
                profilePic = ""
            ),
            "uid_aman" to UserDto(
                uid = "uid_aman",
                username = "aman_v",
                name = "Aman Verma",
                profilePic = ""
            )
        )

        val messages = listOf(
            ChatMessageDto(id = "m1", senderId = "uid_rahul", text = "Hey everyone!", createdAt = now),
            ChatMessageDto(id = "m2", senderId = "uid_rahul", text = "Is anyone available tonight?", createdAt = now),
            ChatMessageDto(id = "m3", senderId = "uid_rahul", text = "Let's plan something.", createdAt = now),
            ChatMessageDto(id = "m4", senderId = "uid_aman", text = "Yes, I'm available.", createdAt = now),
            ChatMessageDto(id = "m5", senderId = "me", text = "See you at 10 PM!", createdAt = now),
            ChatMessageDto(id = "m6", senderId = "uid_deleted", text = "Count me in too!", createdAt = now)
        )

        composeTestRule.setContent {
            DeckKnobTheme {
                GroupChatContent(
                    groupId = group.id,
                    group = group,
                    messages = messages,
                    participantProfiles = profiles,
                    currentUserId = "me",
                    messageInput = "",
                    onMessageInputChange = {},
                    isSending = false,
                    isLoading = false,
                    errorMessage = null,
                    onSendMessage = {},
                    onBack = {},
                    onOpenGroupDetails = {}
                )
            }
        }

        composeTestRule.waitForIdle()

        // 1. Header checks
        composeTestRule.onNodeWithText("Berlin Bass Crew").assertIsDisplayed()
        composeTestRule.onNodeWithText("4 members").assertIsDisplayed()

        // 2. Date header
        composeTestRule.onNodeWithText("Today").assertIsDisplayed()

        // 3. Consecutive message grouping: Rahul Sharma appears ONCE for 3 consecutive messages
        composeTestRule.onAllNodesWithText("Rahul Sharma").assertCountEquals(1)
        composeTestRule.onNodeWithText("Hey everyone!").assertIsDisplayed()
        composeTestRule.onNodeWithText("Is anyone available tonight?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Let's plan something.").assertIsDisplayed()

        // 4. Sender change starts a new group
        composeTestRule.onAllNodesWithText("Aman Verma").assertCountEquals(1)
        composeTestRule.onNodeWithText("Yes, I'm available.").assertIsDisplayed()

        // 5. Own message displayed without repeating own name
        composeTestRule.onNodeWithText("See you at 10 PM!").assertIsDisplayed()

        // 6. Missing/deleted profile falls back safely, never showing raw Firebase UID
        composeTestRule.onAllNodesWithText("DECKKNOB User").assertCountEquals(1)
        composeTestRule.onAllNodesWithText("uid_deleted").assertCountEquals(0)

        // Capture screenshot of rendered UI on emulator
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val outFile = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "after_group_chat.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }
}
