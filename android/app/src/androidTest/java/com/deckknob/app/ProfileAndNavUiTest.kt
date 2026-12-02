package com.deckknob.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deckknob.app.ui.components.AnimatedFireLikeButton
import com.deckknob.app.ui.components.GlassBottomNavigationBar
import com.deckknob.app.ui.navigation.Screen
import com.deckknob.app.ui.navigation.bottomNavItems
import com.deckknob.app.ui.theme.DeckKnobTheme
import com.deckknob.app.util.UrlLauncher
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class ProfileAndNavUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun urlLauncher_fallsBackToBrowserWhenAppMissing_andHandlesTotalFailure() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dispatchedIntents = mutableListOf<Intent>()

        // 1. App intent throws ActivityNotFoundException -> falls back to browser intent
        val opened = UrlLauncher.openUrl(
            context = context,
            rawUrl = "@rahul_dj",
            platformContext = UrlLauncher.Platform.INSTAGRAM,
            launcher = { intent ->
                dispatchedIntents.add(intent)
                if (intent.`package` != null) {
                    throw ActivityNotFoundException("Instagram app not installed")
                }
            }
        )
        assertTrue(opened)
        assertEquals(2, dispatchedIntents.size)
        assertEquals("com.instagram.android", dispatchedIntents[0].`package`)
        assertNull(dispatchedIntents[1].`package`)
        assertEquals("https://instagram.com/rahul_dj", dispatchedIntents[1].dataString)

        // 2. Total failure (no app, no browser) -> returns false without crashing
        val failed = UrlLauncher.openUrl(
            context = context,
            rawUrl = "https://deckknob.com",
            platformContext = UrlLauncher.Platform.GENERIC,
            launcher = { throw ActivityNotFoundException("No browser") }
        )
        assertFalse(failed)
    }

    @Test
    fun animatedFireLikeButton_togglesStateAndCountSmoothly() {
        var liked by mutableStateOf(false)
        var count by mutableIntStateOf(10)

        composeTestRule.setContent {
            DeckKnobTheme {
                AnimatedFireLikeButton(
                    isLiked = liked,
                    likesCount = count,
                    onToggleLike = {
                        liked = !liked
                        count = if (liked) count + 1 else count - 1
                    }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Like post").assertIsDisplayed()
        composeTestRule.onNodeWithText("10").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Like post").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("Unlike post").assertIsDisplayed()
        composeTestRule.onNodeWithText("11").assertIsDisplayed()
    }

    @Test
    fun glassBottomNav_rendersAllFourDestinationsAt360dpAndSwitchesTabs() {
        var selectedRoute by mutableStateOf(Screen.Feed.route)

        composeTestRule.setContent {
            DeckKnobTheme {
                Box(
                    modifier = Modifier
                        .width(360.dp)
                        .fillMaxSize()
                        .background(Color(0xFF09090B))
                ) {
                    GlassBottomNavigationBar(
                        items = bottomNavItems,
                        isItemSelected = { it.route == selectedRoute },
                        onItemClick = { selectedRoute = it.route },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Feed").assertIsDisplayed()
        composeTestRule.onNodeWithText("Klyps").assertIsDisplayed()
        composeTestRule.onNodeWithText("Events").assertIsDisplayed()
        composeTestRule.onNodeWithText("Profile").assertIsDisplayed()

        composeTestRule.onNodeWithText("Profile").performClick()
        composeTestRule.waitForIdle()
        assertEquals(Screen.Profile.route, selectedRoute)

        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val outFile = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "after_glass_nav.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }
}
