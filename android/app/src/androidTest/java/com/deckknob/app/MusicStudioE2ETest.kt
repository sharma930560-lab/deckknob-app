package com.deckknob.app

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.deckknob.app.data.model.AudioStemType
import com.deckknob.app.data.model.MusicStudioJobDto
import com.deckknob.app.ui.studio.MusicStudioContent
import com.deckknob.app.ui.theme.DeckKnobTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class MusicStudioE2ETest {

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
    fun e2e_musicStudio_analysisStemSwitchingPlaySaveShare() {
        var activeStem by mutableStateOf(AudioStemType.ORIGINAL)
        var isPlaying by mutableStateOf(false)
        var isRepeat by mutableStateOf(false)
        var savedStem: AudioStemType? = null
        var sharedStem: AudioStemType? = null

        val completedJob = MusicStudioJobDto(
            id = "job_e2e_1",
            fileName = "sunset_groove_124.mp3",
            fileSizeBytes = 4_250_000L,
            status = "completed",
            progress = 100,
            stageMessage = "Completed",
            vocalsReady = true,
            vocalsSizeBytes = 1_850_000L,
            instrumentalReady = true,
            instrumentalSizeBytes = 2_400_000L,
            durationSec = 185.0,
            sampleRate = 44100,
            detectedKey = "A Minor",
            rootNote = "A",
            scaleType = "Minor",
            keyConfidence = 0.87,
            keyStatus = "verified_estimate",
            keyNotes = "Estimated via Krumhansl-Schmuckler chroma_cqt correlation (not verified studio metadata).",
            bpm = 124.0,
            timeSignature = "4/4",
            chordProgression = listOf("Am", "F", "C", "G"),
            waveformPeaks = List(80) { i -> 0.25f + 0.65f * ((i % 7) / 6f) }
        )

        composeRule.setContent {
            DeckKnobTheme {
                MusicStudioContent(
                    jobs = listOf(completedJob),
                    activeJob = completedJob,
                    isLoadingJobs = false,
                    isUploading = false,
                    uploadProgress = 1f,
                    statusMessage = null,
                    errorMessage = null,
                    activeStem = activeStem,
                    isPlaying = isPlaying,
                    isPreparingAudio = false,
                    currentPositionMs = 45_000L,
                    playerDurationMs = 185_000L,
                    volume = 0.85f,
                    isRepeatEnabled = isRepeat,
                    onBack = {},
                    onRefresh = {},
                    onUploadClick = {},
                    onRetryUpload = {},
                    onSelectJob = {},
                    onDeleteJob = {},
                    onExtractVocals = {},
                    onExtractInstrumental = {},
                    onCancelProcessing = {},
                    onRetryProcessing = {},
                    onSelectStem = { activeStem = it; isPlaying = true },
                    onTogglePlayPause = { isPlaying = !isPlaying },
                    onSeekTo = {},
                    onVolumeChange = {},
                    onToggleRepeat = { isRepeat = !isRepeat },
                    onSaveStem = { savedStem = it },
                    onShareStem = { sharedStem = it }
                )
            }
        }

        composeRule.onNodeWithText("Music Studio").assertIsDisplayed()
        composeRule.onNodeWithText("₹0 Local").assertIsDisplayed()
        composeRule.onNodeWithText("A Minor").assertIsDisplayed()
        composeRule.onNodeWithText("124 BPM").assertIsDisplayed()

        // Switch stems between Original -> Vocals Only -> Instrumental Only
        composeRule.onNodeWithText("Vocals Only").assertIsDisplayed().performClick()
        assertEquals(AudioStemType.VOCALS, activeStem)
        assertTrue(isPlaying)

        composeRule.onNodeWithText("Instrumental Only").assertIsDisplayed().performClick()
        assertEquals(AudioStemType.INSTRUMENTAL, activeStem)

        composeRule.onNodeWithContentDescription("Repeat").performClick()
        assertTrue(isRepeat)

        saveEmulatorScreenshot("e2e_music_studio_ready")

        // Scroll LazyColumn down to Vocal & Instrumental Separation export controls and verify Save & Share
        composeRule.onRoot().performTouchInput {
            swipeUp()
            swipeUp()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Vocal & Instrumental Separation").assertIsDisplayed()
        saveEmulatorScreenshot("e2e_music_studio_separation_export")
        composeRule.onAllNodesWithText("Save")[0].performClick()
        assertEquals(AudioStemType.VOCALS, savedStem)
        composeRule.onAllNodesWithText("Share")[1].performClick()
        assertEquals(AudioStemType.INSTRUMENTAL, sharedStem)
    }

    @Test
    fun e2e_musicStudio_processingCancelAndErrorRetry() {
        var cancelled = false
        var retried = false
        var activeJob by mutableStateOf(
            MusicStudioJobDto(
                id = "job_e2e_2",
                fileName = "demo_vocals.wav",
                fileSizeBytes = 12_000_000L,
                status = "separating_vocals",
                progress = 55,
                stageMessage = "Separating stems with Demucs (htdemucs)...",
                durationSec = 90.0,
                sampleRate = 44100
            )
        )

        composeRule.setContent {
            DeckKnobTheme {
                MusicStudioContent(
                    jobs = listOf(activeJob),
                    activeJob = activeJob,
                    isLoadingJobs = false,
                    isUploading = false,
                    uploadProgress = 0f,
                    statusMessage = null,
                    errorMessage = if (activeJob.isFailedOrCancelled) activeJob.errorMessage else null,
                    activeStem = AudioStemType.ORIGINAL,
                    isPlaying = false,
                    isPreparingAudio = false,
                    currentPositionMs = 0L,
                    playerDurationMs = 90_000L,
                    volume = 1f,
                    isRepeatEnabled = false,
                    onBack = {},
                    onRefresh = {},
                    onUploadClick = {},
                    onRetryUpload = {},
                    onSelectJob = {},
                    onDeleteJob = {},
                    onExtractVocals = {},
                    onExtractInstrumental = {},
                    onCancelProcessing = {
                        cancelled = true
                        activeJob = activeJob.copy(status = "failed", errorMessage = "Cancelled by user")
                    },
                    onRetryProcessing = { retried = true },
                    onSelectStem = {},
                    onTogglePlayPause = {},
                    onSeekTo = {},
                    onVolumeChange = {},
                    onToggleRepeat = {},
                    onSaveStem = {},
                    onShareStem = {}
                )
            }
        }

        composeRule.onNodeWithText("Separating stems with Demucs (htdemucs)... (55%)").assertIsDisplayed()
        saveEmulatorScreenshot("e2e_music_studio_processing")

        composeRule.onAllNodesWithText("Cancel")[0].performClick()
        composeRule.waitForIdle()
        assertTrue(cancelled)

        composeRule.onAllNodesWithText("Retry")[0].performClick()
        assertTrue(retried)
    }
}
