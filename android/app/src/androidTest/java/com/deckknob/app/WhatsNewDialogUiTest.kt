package com.deckknob.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.deckknob.app.data.model.update.WhatsNewAnnouncement
import com.deckknob.app.ui.components.WhatsNewAnnouncementDialog
import com.deckknob.app.ui.theme.DeckKnobTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WhatsNewDialogUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun whatsNewDialog_displaysOfficialCopyAndDismissesOnGotIt() {
        var dismissed = false
        composeRule.setContent {
            DeckKnobTheme {
                WhatsNewAnnouncementDialog(
                    announcement = WhatsNewAnnouncement.officialDefault(),
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithText("DECKKNOB — What's New").assertIsDisplayed()
        composeRule.onNodeWithText("A better DJ community experience is taking shape.").assertIsDisplayed()
        composeRule.onNodeWithText("Important notice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close announcement").assertIsDisplayed()
        composeRule.onNodeWithText("Got it").assertIsDisplayed().performClick()

        assertTrue(dismissed)
    }
}
