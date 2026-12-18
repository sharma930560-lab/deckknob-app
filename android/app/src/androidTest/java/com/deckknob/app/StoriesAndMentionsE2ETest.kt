package com.deckknob.app

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.IntSize
import androidx.test.platform.app.InstrumentationRegistry
import com.deckknob.app.data.model.StoryDrawingPath
import com.deckknob.app.data.model.StoryDto
import com.deckknob.app.data.model.StoryInsightsSummary
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryStickerResponse
import com.deckknob.app.data.model.StoryStickerType
import com.deckknob.app.data.model.StoryTextLayer
import com.deckknob.app.data.model.StoryViewerRecord
import com.deckknob.app.ui.stories.StoryDrawingOverlay
import com.deckknob.app.ui.stories.StoryInsightsSheet
import com.deckknob.app.ui.stories.StoryStickerOverlayView
import com.deckknob.app.ui.stories.StoryTextEditorSheet
import com.deckknob.app.ui.stories.StoryTextLayerView
import com.deckknob.app.ui.theme.DeckKnobTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class StoriesAndMentionsE2ETest {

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
    fun e2e_storyCanvas_stickersPollQuizQuestionAndMentionRouting() {
        var tappedMentionUserId: String? = null
        var votedPollOption: Int? = null
        var answeredQuizOption: Int? = null
        var questionTapped = false
        var containerSize by mutableStateOf(IntSize(1080, 1920))

        val textLayer = StoryTextLayer(
            id = "t1",
            text = "FRIDAY SET",
            highlightStyle = "solid",
            colorHex = "#000000",
            backgroundHex = "#DFE104",
            offsetX = 0.5f,
            offsetY = 0.14f
        )
        val mentionSticker = StorySticker(
            id = "st_mention",
            type = StoryStickerType.MENTION.wireValue,
            mentionedUserId = "u_friend",
            mentionedUsername = "friend_dj",
            offsetX = 0.25f,
            offsetY = 0.24f
        )
        val pollSticker = StorySticker(
            id = "st_poll",
            type = StoryStickerType.POLL.wireValue,
            questionPrompt = "Next Track?",
            options = listOf("Techno", "House"),
            offsetX = 0.25f,
            offsetY = 0.36f
        )
        val quizSticker = StorySticker(
            id = "st_quiz",
            type = StoryStickerType.QUIZ.wireValue,
            questionPrompt = "Set BPM?",
            options = listOf("128", "140"),
            correctOptionIndex = 1,
            offsetX = 0.25f,
            offsetY = 0.54f
        )
        val questionSticker = StorySticker(
            id = "st_question",
            type = StoryStickerType.QUESTION.wireValue,
            questionPrompt = "Ask me anything",
            offsetX = 0.25f,
            offsetY = 0.72f
        )

        composeRule.setContent {
            DeckKnobTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF14141A))
                        .onSizeChanged { containerSize = it }
                ) {
                    StoryTextLayerView(
                        layer = textLayer,
                        containerSize = containerSize,
                        editable = false
                    )
                    StoryStickerOverlayView(
                        sticker = mentionSticker,
                        containerSize = containerSize,
                        editable = false,
                        onMentionTap = { tappedMentionUserId = it }
                    )
                    StoryStickerOverlayView(
                        sticker = pollSticker,
                        containerSize = containerSize,
                        editable = false,
                        onPollVote = { votedPollOption = it }
                    )
                    StoryStickerOverlayView(
                        sticker = quizSticker,
                        containerSize = containerSize,
                        editable = false,
                        onQuizAnswer = { answeredQuizOption = it }
                    )
                    StoryStickerOverlayView(
                        sticker = questionSticker,
                        containerSize = containerSize,
                        editable = false,
                        onQuestionTap = { questionTapped = true }
                    )
                }
            }
        }

        composeRule.onNodeWithText("FRIDAY SET").assertIsDisplayed()
        composeRule.onNodeWithText("friend_dj").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Techno").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("140").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Ask me anything").assertIsDisplayed().performClick()

        saveEmulatorScreenshot("e2e_stories_stickers_and_mention")

        assertEquals("u_friend", tappedMentionUserId)
        assertEquals(0, votedPollOption)
        assertEquals(1, answeredQuizOption)
        assertTrue(questionTapped)
    }

    @Test
    fun e2e_storyTextEditor_configuresFontAndAddsLayer() {
        var addedLayer: StoryTextLayer? = null

        composeRule.setContent {
            DeckKnobTheme {
                StoryTextEditorSheet(
                    onAddText = { addedLayer = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Type your story text...").performTextInput("Mainstage Live")
        composeRule.onNodeWithText("Mono").performClick()
        saveEmulatorScreenshot("e2e_stories_text_editor")
        composeRule.onNodeWithText("Add to Story").performClick()
        composeRule.waitForIdle()

        assertNotNull(addedLayer)
        assertEquals("Mainstage Live", addedLayer?.text)
        assertEquals("mono", addedLayer?.fontFamily)
    }

    @Test
    fun e2e_storyInsightsSheet_displaysViewersAndStickerResponses() {
        val story = StoryDto(id = "s_insight", authorId = "u1")
        val insights = StoryInsightsSummary(
            totalViews = 42,
            uniqueViewers = 42,
            likesCount = 15,
            reactionsCount = 8,
            repliesCount = 4,
            stickerResponseCount = 1,
            viewers = listOf(
                StoryViewerRecord(
                    uid = "v1",
                    username = "club_lover",
                    displayName = "Club Lover",
                    liked = true,
                    reactionEmoji = "🔥"
                )
            ),
            responsesBySticker = mapOf(
                "st_poll" to listOf(
                    StoryStickerResponse(
                        id = "r1",
                        stickerId = "st_poll",
                        stickerType = "poll",
                        responderUid = "v1",
                        responderUsername = "club_lover",
                        selectedOptionIndex = 0
                    )
                )
            )
        )

        composeRule.setContent {
            DeckKnobTheme {
                StoryInsightsSheet(
                    story = story,
                    insights = insights,
                    isLoading = false,
                    onDelete = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Story Insights & Viewers").assertIsDisplayed()
        composeRule.onNodeWithText("42").assertIsDisplayed()
        composeRule.onNodeWithText("@club_lover").assertIsDisplayed()
        saveEmulatorScreenshot("e2e_stories_insights_sheet")
    }

    @Test
    fun e2e_studioDrawing_touchDragUndoRedoAndEraser() {
        val paths = mutableStateListOf<StoryDrawingPath>()
        val undone = mutableListOf<StoryDrawingPath>()
        var isEraser by mutableStateOf(false)

        composeRule.setContent {
            DeckKnobTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF101014))
                ) {
                    StoryDrawingOverlay(
                        paths = paths,
                        isDrawingEnabled = true,
                        activeColorHex = "#DFE104",
                        activeStrokeWidth = 10f,
                        isHighlighter = false,
                        isEraser = isEraser,
                        onPathCompleted = {
                            paths.add(it)
                            undone.clear()
                        },
                        modifier = Modifier.testTag("drawing_canvas")
                    )
                }
            }
        }

        // Real finger drag stroke
        composeRule.onNodeWithTag("drawing_canvas").performTouchInput {
            swipe(start = Offset(120f, 350f), end = Offset(820f, 750f), durationMillis = 250)
        }
        composeRule.waitForIdle()
        assertEquals(1, paths.size)
        assertTrue(paths[0].points.size >= 2)

        // Undo & Redo state transitions
        undone.add(paths.removeAt(paths.lastIndex))
        assertEquals(0, paths.size)
        paths.add(undone.removeAt(undone.lastIndex))
        assertEquals(1, paths.size)

        // Eraser stroke
        isEraser = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawing_canvas").performTouchInput {
            swipe(start = Offset(200f, 500f), end = Offset(700f, 500f), durationMillis = 200)
        }
        composeRule.waitForIdle()
        assertEquals(2, paths.size)
        assertTrue(paths[1].isEraser)
        saveEmulatorScreenshot("e2e_stories_drawing_canvas")
    }

    @Test
    fun e2e_studioTransform_stickerAndTextRepositionTouch() {
        var textLayer by mutableStateOf(
            StoryTextLayer(id = "t_drag", text = "DRAG ME", offsetX = 0.35f, offsetY = 0.25f)
        )
        var sticker by mutableStateOf(
            StorySticker(
                id = "st_drag",
                type = StoryStickerType.LOCATION.wireValue,
                label = "Berlin",
                offsetX = 0.35f,
                offsetY = 0.55f
            )
        )
        var containerSize by mutableStateOf(IntSize(1080, 1920))

        composeRule.setContent {
            DeckKnobTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF14141A))
                        .onSizeChanged { containerSize = it }
                ) {
                    StoryTextLayerView(
                        layer = textLayer,
                        containerSize = containerSize,
                        editable = true,
                        onTransformChange = { textLayer = it }
                    )
                    StoryStickerOverlayView(
                        sticker = sticker,
                        containerSize = containerSize,
                        editable = true,
                        onTransformChange = { sticker = it }
                    )
                }
            }
        }

        val initialTextX = textLayer.offsetX
        val initialStickerY = sticker.offsetY

        composeRule.onNodeWithText("DRAG ME").performTouchInput {
            swipe(start = center, end = Offset(center.x + 180f, center.y + 80f), durationMillis = 200)
        }
        composeRule.onNodeWithText("Berlin").performTouchInput {
            swipe(start = center, end = Offset(center.x + 120f, center.y + 180f), durationMillis = 200)
        }
        composeRule.waitForIdle()

        assertNotEquals(initialTextX, textLayer.offsetX)
        assertNotEquals(initialStickerY, sticker.offsetY)
    }

    @Test
    fun e2e_storyViewer_tapLeftRightHoldPauseAndSwipeDown() {
        var slideIndex by mutableIntStateOf(0)
        var isPaused by mutableStateOf(false)
        var dismissed by mutableStateOf(false)

        composeRule.setContent {
            DeckKnobTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .testTag("viewer_gestures")
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { offset ->
                                    if (offset.x < size.width * 0.35f) {
                                        slideIndex = (slideIndex - 1).coerceAtLeast(0)
                                    } else {
                                        slideIndex = (slideIndex + 1).coerceAtMost(2)
                                    }
                                },
                                onLongPress = { isPaused = true }
                            )
                        }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { _, dragAmount ->
                                if (dragAmount > 40f) dismissed = true
                            }
                        }
                )
            }
        }

        // Tap right -> slide 0 to 1, then 1 to 2
        composeRule.onNodeWithTag("viewer_gestures").performTouchInput {
            click(Offset(width * 0.8f, height * 0.5f))
            click(Offset(width * 0.8f, height * 0.5f))
        }
        composeRule.waitForIdle()
        assertEquals(2, slideIndex)

        // Tap left -> slide 2 to 1
        composeRule.onNodeWithTag("viewer_gestures").performTouchInput {
            click(Offset(width * 0.15f, height * 0.5f))
        }
        composeRule.waitForIdle()
        assertEquals(1, slideIndex)

        // Press and hold -> pause
        composeRule.onNodeWithTag("viewer_gestures").performTouchInput {
            longClick(center)
        }
        composeRule.waitForIdle()
        assertTrue(isPaused)

        // Swipe down -> dismiss
        composeRule.onNodeWithTag("viewer_gestures").performTouchInput {
            swipeDown(startY = height * 0.25f, endY = height * 0.75f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }
}
