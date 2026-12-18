package com.deckknob.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deckknob.app.data.model.update.DownloadState
import com.deckknob.app.data.model.update.RemoteAppConfig
import com.deckknob.app.ui.settings.MandatoryUpdateContent
import com.deckknob.app.ui.theme.DeckKnobTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MandatoryUpdateScreenInstrumentedTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun mandatoryUpdateScreen_displaysRequiredVersionNotesAndUpdateNow() {
        val policy = RemoteAppConfig(
            minSupportedVersionCode = 99,
            latestVersionCode = 99,
            latestVersionName = "9.9.0",
            mandatoryUpdate = true,
            updatePolicyEnabled = true,
            updateTitle = "Mandatory Security Update",
            updateMessage = "Please update DECKKNOB to continue.",
            updateUrl = "https://github.com/sharma930560-lab/deckknob-app/releases/download/v9.9.0/app-release.apk",
            releaseNotes = listOf("Critical security fix", "Stability improvements")
        )
        assert(policy.isMandatoryUpdateRequired(BuildConfig.VERSION_CODE))

        composeTestRule.setContent {
            DeckKnobTheme {
                MandatoryUpdateContent(
                    config = policy,
                    releaseNotes = policy.releaseNotes,
                    resolvedApkUrl = policy.updateUrl,
                    downloadState = DownloadState.IDLE,
                    downloadPercentage = 0,
                    errorMessage = null,
                    isChecking = false,
                    showPermissionRationale = false,
                    isPreviewMode = false,
                    onPrimaryAction = {},
                    onCheckAgain = {}
                )
            }
        }

        composeTestRule.onNodeWithText("REQUIRED UPDATE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Mandatory Security Update").assertIsDisplayed()
        composeTestRule.onNodeWithText("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})").assertIsDisplayed()
        composeTestRule.onNodeWithText("v9.9.0 (99+)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Critical security fix").assertIsDisplayed()
        composeTestRule.onNodeWithText("UPDATE NOW").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Check Again").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun mandatoryUpdateScreen_invalidUrlAndPreviewModeShowSafeErrorAndExit() {
        val policy = RemoteAppConfig(
            minSupportedVersionCode = 99,
            latestVersionCode = 99,
            latestVersionName = "9.9.0",
            mandatoryUpdate = true,
            updatePolicyEnabled = true,
            updateUrl = "http://insecure.example.com/app.apk"
        )

        composeTestRule.setContent {
            DeckKnobTheme {
                MandatoryUpdateContent(
                    config = policy,
                    releaseNotes = listOf("Security fix"),
                    resolvedApkUrl = "",
                    downloadState = DownloadState.IDLE,
                    downloadPercentage = 0,
                    errorMessage = "Official HTTPS update URL is missing or invalid.",
                    isChecking = false,
                    showPermissionRationale = false,
                    isPreviewMode = true,
                    onPrimaryAction = {},
                    onCheckAgain = {},
                    onExitPreview = {}
                )
            }
        }

        composeTestRule.onNodeWithText("MANDATORY UPDATE PREVIEW").assertIsDisplayed()
        composeTestRule.onNodeWithText("Official HTTPS update URL is missing or invalid.").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("CHECK FOR OFFICIAL UPDATE").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Exit Preview").performScrollTo().assertIsDisplayed()
    }
}
