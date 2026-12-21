package com.deckknob.app.ui.stories

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.deckknob.app.data.model.StoryAudienceType
import com.deckknob.app.data.model.StoryDto
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryUserGroup
import com.deckknob.app.ui.theme.DeckKnobYellow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun StoriesStrip(
    viewModel: StoriesViewModel = hiltViewModel(),
    onOpenUserProfile: ((String) -> Unit)? = null
) {
    var activeGroupIndex by remember { mutableStateOf<Int?>(null) }
    var pendingAddYoursPrompt by remember { mutableStateOf<String?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.startStudioWithMedia(uris, isVideo = false, addYoursPrompt = pendingAddYoursPrompt)
            pendingAddYoursPrompt = null
        }
    }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp, horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // "Your Story" / Add Story Item
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clickable {
                        pendingAddYoursPrompt = null
                        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }
                    .padding(horizontal = 2.dp)
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF18181B))
                            .border(1.5.dp, Color(0xFF3F3F46), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = "Your Story",
                            tint = Color.LightGray,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .offset(x = 2.dp, y = 2.dp)
                            .clip(CircleShape)
                            .background(DeckKnobYellow)
                            .border(2.dp, Color(0xFF09090B), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Story", tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Your Story",
                    fontSize = 11.sp,
                    color = Color.LightGray,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Archive / Highlights quick button
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clickable { viewModel.showArchiveAndHighlights = true }
                    .padding(horizontal = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF18181B))
                        .border(1.5.dp, Color(0xFF3F3F46), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "Highlights & Archive", tint = DeckKnobYellow, modifier = Modifier.size(26.dp))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = "Highlights", fontSize = 11.sp, color = Color.LightGray, fontWeight = FontWeight.Medium)
            }
        }

        if (viewModel.isLoading && viewModel.storyGroups.isEmpty()) {
            items(4) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF18181B))
                )
            }
        } else {
            itemsIndexed(viewModel.storyGroups, key = { _, g -> g.authorId }) { index, group ->
                val ringColor = when {
                    group.hasCloseFriends && group.hasUnseen -> Color(0xFF22C55E)
                    group.hasUnseen -> DeckKnobYellow
                    else -> Color(0xFF3F3F46)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { activeGroupIndex = index }
                        .padding(horizontal = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .border(2.5.dp, ringColor, CircleShape)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF18181B))
                    ) {
                        AsyncImage(
                            model = group.authorAvatar.ifEmpty { group.stories.firstOrNull()?.displayMediaUrl.orEmpty() },
                            contentDescription = group.authorUsername,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (group.authorId == viewModel.currentUserId) "You" else group.authorUsername,
                        fontSize = 11.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 68.dp)
                    )
                }
            }
        }
    }

    // Immersive Story Viewer for grouped stories
    if (activeGroupIndex != null && viewModel.storyGroups.isNotEmpty()) {
        val safeGroupIdx = activeGroupIndex!!.coerceIn(0, viewModel.storyGroups.lastIndex)
        InstagramStoryGroupViewer(
            groups = viewModel.storyGroups,
            initialGroupIndex = safeGroupIdx,
            viewModel = viewModel,
            onOpenUserProfile = onOpenUserProfile,
            onAddYoursPrompt = { prompt ->
                activeGroupIndex = null
                pendingAddYoursPrompt = prompt
                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onDismiss = { activeGroupIndex = null }
        )
    }

    // Deep-linked Story Viewer (e.g. from @mention notification)
    viewModel.deepLinkedStory?.let { targetStory ->
        val syntheticGroup = StoryUserGroup(
            authorId = targetStory.authorId,
            authorUsername = targetStory.authorUsername,
            authorAvatar = targetStory.authorAvatar,
            stories = listOf(targetStory),
            hasUnseen = true,
            hasCloseFriends = targetStory.audience == StoryAudienceType.CLOSE_FRIENDS.wireValue,
            latestTimestampMs = targetStory.createdAt?.time ?: 0L
        )
        InstagramStoryGroupViewer(
            groups = listOf(syntheticGroup),
            initialGroupIndex = 0,
            viewModel = viewModel,
            onOpenUserProfile = onOpenUserProfile,
            onAddYoursPrompt = { prompt ->
                viewModel.deepLinkedStory = null
                pendingAddYoursPrompt = prompt
                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onDismiss = { viewModel.deepLinkedStory = null }
        )
    }

    if (viewModel.showCreateStoryDialog && (viewModel.slideDrafts.isNotEmpty() || viewModel.selectedMediaUri != null)) {
        StoryEditorDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.resetStoryEditor() }
        )
    }

    if (viewModel.showArchiveAndHighlights) {
        StoryArchiveAndHighlightsSheet(
            viewModel = viewModel,
            onOpenStory = { story ->
                viewModel.showArchiveAndHighlights = false
                viewModel.deepLinkedStory = story
            },
            onDismiss = { viewModel.showArchiveAndHighlights = false }
        )
    }
}

@Composable
fun InstagramStoryViewer(
    stories: List<StoryDto>,
    initialIndex: Int,
    onDismiss: () -> Unit
) {
    val viewModel: StoriesViewModel = hiltViewModel()
    val groups = stories.groupBy { it.authorId }.map { (uid, list) ->
        StoryUserGroup(
            authorId = uid,
            authorUsername = list.firstOrNull()?.authorUsername.orEmpty(),
            authorAvatar = list.firstOrNull()?.authorAvatar.orEmpty(),
            stories = list,
            hasUnseen = true,
            hasCloseFriends = false,
            latestTimestampMs = list.firstOrNull()?.createdAt?.time ?: 0L
        )
    }
    if (groups.isEmpty()) {
        onDismiss()
        return
    }
    InstagramStoryGroupViewer(
        groups = groups,
        initialGroupIndex = initialIndex.coerceIn(0, groups.lastIndex),
        viewModel = viewModel,
        onDismiss = onDismiss
    )
}

@Composable
fun InstagramStoryGroupViewer(
    groups: List<StoryUserGroup>,
    initialGroupIndex: Int,
    viewModel: StoriesViewModel,
    onOpenUserProfile: ((String) -> Unit)? = null,
    onAddYoursPrompt: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var groupIndex by remember { mutableIntStateOf(initialGroupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0))) }
    var slideIndex by remember(groupIndex) { mutableIntStateOf(0) }

    val currentGroup = groups.getOrNull(groupIndex) ?: run { onDismiss(); return }
    val currentStory = currentGroup.stories.getOrNull(slideIndex) ?: run { onDismiss(); return }

    var isPaused by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var progress by remember(groupIndex, slideIndex) { mutableFloatStateOf(0f) }
    var replyText by remember { mutableStateOf("") }
    var showInsightsSheet by remember { mutableStateOf(false) }
    var questionModalSticker by remember { mutableStateOf<StorySticker?>(null) }
    var questionAnswerText by remember { mutableStateOf("") }
    var containerSize by remember { mutableStateOf(IntSize(1080, 1920)) }

    val isOwner = currentStory.authorId == viewModel.currentUserId
    val isLiked = viewModel.currentUserId != null && currentStory.likedBy.contains(viewModel.currentUserId)
    val isVideo = currentStory.displayMediaType == "video"

    LaunchedEffect(currentStory.id) {
        viewModel.recordView(currentStory.id)
    }

    // Lifecycle pause/resume handling
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> isPaused = true
                Lifecycle.Event.ON_RESUME -> isPaused = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    fun advanceSlide() {
        if (slideIndex < currentGroup.stories.lastIndex) {
            slideIndex++
            progress = 0f
        } else if (groupIndex < groups.lastIndex) {
            groupIndex++
            slideIndex = 0
            progress = 0f
        } else {
            onDismiss()
        }
    }

    fun rewindSlide() {
        if (slideIndex > 0) {
            slideIndex--
            progress = 0f
        } else if (groupIndex > 0) {
            groupIndex--
            slideIndex = 0
            progress = 0f
        } else {
            progress = 0f
        }
    }

    LaunchedEffect(groupIndex, slideIndex, isPaused, showInsightsSheet, questionModalSticker != null) {
        if (!isPaused && !showInsightsSheet && questionModalSticker == null) {
            val totalMs = if (isVideo) 12_000L else 5_000L
            val stepDelayMs = 50L
            val inc = stepDelayMs.toFloat() / totalMs.toFloat()
            while (progress < 1f && isActive) {
                delay(stepDelayMs)
                progress = (progress + inc).coerceAtMost(1f)
            }
            if (progress >= 1f) {
                advanceSlide()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(parseHexColor(currentStory.backgroundHex, Color.Black))
                .onSizeChanged { containerSize = it }
                .pointerInput(groupIndex, slideIndex) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount > 35f) onDismiss()
                    }
                }
                .pointerInput(groupIndex, slideIndex) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        if (dragAmount < -45f && groupIndex < groups.lastIndex) {
                            groupIndex++
                            slideIndex = 0
                            progress = 0f
                        } else if (dragAmount > 45f && groupIndex > 0) {
                            groupIndex--
                            slideIndex = 0
                            progress = 0f
                        }
                    }
                }
                .pointerInput(groupIndex, slideIndex) {
                    detectTapGestures(
                        onPress = {
                            isPaused = true
                            tryAwaitRelease()
                            isPaused = false
                        },
                        onTap = { offset ->
                            if (offset.x < size.width * 0.3f) rewindSlide() else advanceSlide()
                        }
                    )
                }
        ) {
            // Media rendering (Video ExoPlayer or Image with adjustments)
            if (isVideo) {
                StoryVideoSurface(
                    videoUrl = currentStory.displayMediaUrl,
                    isPaused = isPaused || showInsightsSheet || questionModalSticker != null,
                    isMuted = isMuted,
                    isBoomerang = currentStory.isBoomerang
                )
            } else {
                val colorFilter = buildAdjustmentColorFilter(
                    filterName = currentStory.filterName,
                    brightness = currentStory.brightness,
                    contrast = currentStory.contrast,
                    saturation = currentStory.saturation
                )
                AsyncImage(
                    model = currentStory.displayMediaUrl,
                    contentDescription = "Story",
                    contentScale = if (currentStory.fitMode == "fit") ContentScale.Fit else ContentScale.Crop,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = currentStory.cropZoom
                            scaleY = currentStory.cropZoom
                            translationX = currentStory.cropOffsetX
                            translationY = currentStory.cropOffsetY
                            rotationZ = currentStory.rotationDeg
                        }
                )
            }

            // Drawing paths overlay
            StoryDrawingOverlay(
                paths = currentStory.drawingPaths,
                isDrawingEnabled = false,
                activeColorHex = "#DFE104",
                activeStrokeWidth = 8f,
                isHighlighter = false,
                isEraser = false,
                onPathCompleted = {}
            )

            // Text layers
            currentStory.textLayers.forEach { layer ->
                StoryTextLayerView(layer = layer, containerSize = containerSize, editable = false)
            }

            // Interactive stickers
            val storyResponses = viewModel.responsesByStoryId[currentStory.id].orEmpty()
            currentStory.stickers.forEach { sticker ->
                val stickerResponses = storyResponses.filter { it.stickerId == sticker.id }
                StoryStickerOverlayView(
                    sticker = sticker,
                    containerSize = containerSize,
                    editable = false,
                    responses = stickerResponses,
                    currentUserId = viewModel.currentUserId,
                    music = currentStory.music,
                    onMentionTap = { targetUid ->
                        onDismiss()
                        onOpenUserProfile?.invoke(targetUid)
                    },
                    onPollVote = { idx -> viewModel.submitStickerResponse(currentStory.id, sticker, optionIndex = idx) },
                    onQuizAnswer = { idx -> viewModel.submitStickerResponse(currentStory.id, sticker, optionIndex = idx) },
                    onQuestionTap = { questionModalSticker = sticker },
                    onSliderChange = { valFloat -> viewModel.submitStickerResponse(currentStory.id, sticker, sliderValue = valFloat) },
                    onLinkTap = { url ->
                        runCatching {
                            val uri = Uri.parse(if (url.startsWith("http")) url else "https://$url")
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        }
                    },
                    onAddYoursTap = { prompt -> onAddYoursPrompt(prompt) }
                )
            }

            // TOP OVERLAY: Segmented Progress Bars + Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    currentGroup.stories.forEachIndexed { idx, _ ->
                        val segProgress = when {
                            idx < slideIndex -> 1f
                            idx == slideIndex -> progress
                            else -> 0f
                        }
                        LinearProgressIndicator(
                            progress = { segProgress },
                            modifier = Modifier.weight(1f).height(2.5.dp).clip(RoundedCornerShape(2.dp)),
                            color = if (currentStory.audience == StoryAudienceType.CLOSE_FRIENDS.wireValue) Color(0xFF22C55E) else Color.White,
                            trackColor = Color.White.copy(alpha = 0.3f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            onDismiss()
                            onOpenUserProfile?.invoke(currentStory.authorId)
                        }
                    ) {
                        AsyncImage(
                            model = currentStory.authorAvatar,
                            contentDescription = currentStory.authorUsername,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF27272A))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(currentStory.authorUsername, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                if (currentStory.audience == StoryAudienceType.CLOSE_FRIENDS.wireValue) {
                                    Surface(color = Color(0xFF22C55E), shape = RoundedCornerShape(6.dp)) {
                                        Text("Close Friends", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                    }
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isVideo) {
                            IconButton(onClick = { isMuted = !isMuted }) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Mute",
                                    tint = Color.White
                                )
                            }
                        }
                        IconButton(onClick = { viewModel.saveStoryToDevice(context, currentStory) }) {
                            Icon(Icons.Default.Download, contentDescription = "Save", tint = Color.White)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }
            }

            // BOTTOM BAR: Quick reactions, Like, Reply or Owner Insights
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (!isOwner) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        itemsIndexed(listOf("🔥", "❤️", "🙌", "🎧", "⚡", "🥳")) { _, emoji ->
                            Text(
                                text = emoji,
                                fontSize = 22.sp,
                                modifier = Modifier.clickable { viewModel.sendReaction(currentStory.id, emoji) }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isOwner) {
                        Button(
                            onClick = {
                                viewModel.loadInsights(currentStory.id)
                                showInsightsSheet = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF18181B), contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, tint = DeckKnobYellow, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            val realViewsCount = currentStory.viewers.count { it != currentStory.authorId }
                            Text("$realViewsCount Viewers & Insights", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        if (currentStory.replyPermission != "off") {
                            OutlinedTextField(
                                value = replyText,
                                onValueChange = { replyText = it },
                                placeholder = { Text("Send message...", color = Color.LightGray, fontSize = 13.sp) },
                                modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                shape = RoundedCornerShape(22.dp),
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = DeckKnobYellow,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.4f)
                                )
                            )
                            if (replyText.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        viewModel.sendReply(currentStory, replyText) { replyText = "" }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Reply", tint = DeckKnobYellow)
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        IconButton(onClick = { viewModel.toggleLike(currentStory) }) {
                            Icon(
                                imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Like Story",
                                tint = if (isLiked) Color(0xFFEF4444) else Color.White
                            )
                        }
                    }
                }
            }
        }
    }

    if (showInsightsSheet) {
        StoryInsightsSheet(
            story = currentStory,
            insights = viewModel.activeInsights,
            isLoading = viewModel.isLoadingInsights,
            onDelete = {
                showInsightsSheet = false
                viewModel.deleteStory(currentStory.id) { onDismiss() }
            },
            onDismiss = { showInsightsSheet = false }
        )
    }

    questionModalSticker?.let { qSticker ->
        AlertDialog(
            onDismissRequest = { questionModalSticker = null },
            containerColor = Color(0xFF18181B),
            title = { Text(qSticker.questionPrompt.ifBlank { "Reply to Question" }, color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = questionAnswerText,
                    onValueChange = { questionAnswerText = it },
                    placeholder = { Text("Write your answer...", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (questionAnswerText.isNotBlank()) {
                            viewModel.submitStickerResponse(currentStory.id, qSticker, textResponse = questionAnswerText)
                            questionAnswerText = ""
                            questionModalSticker = null
                        }
                    }
                ) {
                    Text("Send", color = DeckKnobYellow, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { questionModalSticker = null }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun StoryVideoSurface(
    videoUrl: String,
    isPaused: Boolean,
    isMuted: Boolean,
    isBoomerang: Boolean
) {
    val context = LocalContext.current
    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            repeatMode = if (isBoomerang) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            prepare()
            playWhenReady = true
        }
    }
    LaunchedEffect(isPaused) { exoPlayer.playWhenReady = !isPaused }
    LaunchedEffect(isMuted) { exoPlayer.volume = if (isMuted) 0f else 1f }
    DisposableEffect(videoUrl) { onDispose { exoPlayer.release() } }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = false
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
