package com.deckknob.app.ui.stories

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.deckknob.app.data.model.MusicDto
import com.deckknob.app.data.model.StoryAudienceType
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryStickerType
import com.deckknob.app.ui.components.MusicPickerSheet
import com.deckknob.app.ui.theme.DeckKnobYellow

enum class StoryFilter(val id: String, val label: String, val tintColor: Color? = null, val isMono: Boolean = false) {
    NORMAL("normal", "Normal", null),
    WARM("warm", "Warm Club", Color(0xFFFF9800)),
    COOL("cool", "Cyberpunk", Color(0xFF00E5FF)),
    VINTAGE("vintage", "Retro 90s", Color(0xFF8D6E63)),
    MONO("mono", "Techno B&W", null, isMono = true),
    GLOW("glow", "Neon Rave", Color(0xFFDFE104))
}

private val DRAW_COLORS = listOf("#DFE104", "#FFFFFF", "#FF3B30", "#00E5FF", "#22C55E", "#A855F7", "#000000")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryEditorDialog(
    viewModel: StoriesViewModel,
    onDismiss: () -> Unit
) {
    var showMusicPicker by remember { mutableStateOf(false) }
    var showTextEditor by remember { mutableStateOf(false) }
    var showStickerPicker by remember { mutableStateOf(false) }
    var showFiltersStrip by remember { mutableStateOf(false) }
    var showAdjustments by remember { mutableStateOf(false) }
    var showAudienceSheet by remember { mutableStateOf(false) }
    var showCloseFriends by remember { mutableStateOf(false) }

    var isDrawingMode by remember { mutableStateOf(false) }
    var drawColorHex by remember { mutableStateOf("#DFE104") }
    var drawStrokeWidth by remember { mutableFloatStateOf(10f) }
    var isHighlighter by remember { mutableStateOf(false) }
    var isEraser by remember { mutableStateOf(false) }

    var canvasSize by remember { mutableStateOf(IntSize(1080, 1920)) }

    val addSlidesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.appendSlidesToStudio(uris, isVideo = false)
        }
    }

    val draft = viewModel.activeDraft ?: return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(parseHexColor(draft.backgroundHex, Color.Black))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // MAIN STORY CANVAS
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 118.dp)
                    .onSizeChanged { canvasSize = it }
                    .then(
                        if (!isDrawingMode) {
                            Modifier.pointerInput(draft.id) {
                                detectTransformGestures { _, pan, zoom, rotation ->
                                    viewModel.updateActiveDraft { d ->
                                        d.copy(
                                            cropZoom = (d.cropZoom * zoom).coerceIn(0.6f, 4f),
                                            cropOffsetX = d.cropOffsetX + pan.x,
                                            cropOffsetY = d.cropOffsetY + pan.y,
                                            rotationDeg = d.rotationDeg + rotation
                                        )
                                    }
                                }
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                val currentFilter = StoryFilter.entries.firstOrNull { it.id == draft.filterName } ?: StoryFilter.NORMAL
                val colorFilter = buildAdjustmentColorFilter(
                    filterName = draft.filterName,
                    brightness = draft.brightness,
                    contrast = draft.contrast,
                    saturation = draft.saturation
                )

                AsyncImage(
                    model = draft.mediaUri,
                    contentDescription = "Story Media",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = draft.cropZoom
                            scaleY = draft.cropZoom
                            translationX = draft.cropOffsetX
                            translationY = draft.cropOffsetY
                            rotationZ = draft.rotationDeg
                        },
                    contentScale = if (draft.fitMode == "fit") ContentScale.Fit else ContentScale.Crop,
                    colorFilter = colorFilter
                )

                currentFilter.tintColor?.let { tint ->
                    Box(modifier = Modifier.fillMaxSize().background(tint.copy(alpha = 0.22f)))
                }

                // Drawing overlay
                StoryDrawingOverlay(
                    paths = draft.drawingPaths,
                    isDrawingEnabled = isDrawingMode,
                    activeColorHex = drawColorHex,
                    activeStrokeWidth = drawStrokeWidth,
                    isHighlighter = isHighlighter,
                    isEraser = isEraser,
                    onPathCompleted = { viewModel.addDrawingPath(it) }
                )

                // Draggable/resizable/rotatable Text layers
                draft.textLayers.forEach { layer ->
                    StoryTextLayerView(
                        layer = layer,
                        containerSize = canvasSize,
                        editable = !isDrawingMode,
                        onTransformChange = { viewModel.updateTextLayer(it) },
                        onDelete = { viewModel.removeTextLayer(layer.id) }
                    )
                }

                // Draggable/resizable/rotatable Stickers
                draft.stickers.forEach { sticker ->
                    StoryStickerOverlayView(
                        sticker = sticker,
                        containerSize = canvasSize,
                        editable = !isDrawingMode,
                        music = draft.music,
                        onTransformChange = { viewModel.updateSticker(it) },
                        onDelete = { viewModel.removeSticker(sticker.id) }
                    )
                }
            }

            // TOP STUDIO BAR
            Column(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Discard", tint = Color.White)
                    }

                    // Audience Pill
                    Surface(
                        color = if (viewModel.selectedAudience == StoryAudienceType.CLOSE_FRIENDS) Color(0xFF22C55E) else Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.clickable { showAudienceSheet = true }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (viewModel.selectedAudience == StoryAudienceType.CLOSE_FRIENDS) Icons.Default.Star else Icons.Default.Public,
                                contentDescription = null,
                                tint = if (viewModel.selectedAudience == StoryAudienceType.CLOSE_FRIENDS) Color.Black else DeckKnobYellow,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = viewModel.selectedAudience.label,
                                color = if (viewModel.selectedAudience == StoryAudienceType.CLOSE_FRIENDS) Color.Black else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = {
                                viewModel.updateActiveDraft { d ->
                                    d.copy(fitMode = if (d.fitMode == "crop") "fit" else "crop")
                                }
                            },
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                        ) {
                            Icon(Icons.Default.AspectRatio, contentDescription = "Fit/Fill", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { viewModel.updateActiveDraft { it.copy(rotationDeg = (it.rotationDeg + 90f) % 360f) } },
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                        ) {
                            Icon(Icons.Default.RotateRight, contentDescription = "Rotate", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Multi-slide strip
                if (viewModel.slideDrafts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        itemsIndexed(viewModel.slideDrafts) { idx, slide ->
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(2.dp, if (idx == viewModel.activeSlideIndex) DeckKnobYellow else Color.White.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { viewModel.selectSlide(idx) }
                            ) {
                                AsyncImage(model = slide.mediaUri, contentDescription = "Slide ${idx + 1}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                if (viewModel.slideDrafts.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(14.dp)
                                            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                                            .clickable { viewModel.removeSlide(idx) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove slide", tint = Color.White, modifier = Modifier.size(10.dp))
                                    }
                                }
                            }
                        }
                        item {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .border(1.dp, DeckKnobYellow, RoundedCornerShape(8.dp))
                                    .clickable {
                                        addSlidesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Add slide", tint = DeckKnobYellow, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // DRAWING CONTROLS BAR
            AnimatedVisibility(
                visible = isDrawingMode,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 122.dp)
            ) {
                Surface(color = Color.Black.copy(alpha = 0.85f), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = !isHighlighter && !isEraser, onClick = { isHighlighter = false; isEraser = false }, label = { Text("Pen", fontSize = 11.sp) })
                                FilterChip(selected = isHighlighter, onClick = { isHighlighter = true; isEraser = false }, label = { Text("Highlight", fontSize = 11.sp) })
                                FilterChip(selected = isEraser, onClick = { isEraser = true; isHighlighter = false }, label = { Text("Eraser", fontSize = 11.sp) })
                            }
                            Row {
                                IconButton(onClick = { viewModel.undoDrawingPath() }) { Icon(Icons.Default.Undo, contentDescription = "Undo", tint = Color.White) }
                                IconButton(onClick = { viewModel.redoDrawingPath() }) { Icon(Icons.Default.Redo, contentDescription = "Redo", tint = Color.White) }
                                TextButton(onClick = { isDrawingMode = false }) { Text("Done", color = DeckKnobYellow, fontWeight = FontWeight.Bold) }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            items(DRAW_COLORS) { hex ->
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(hex))
                                        .border(2.dp, if (drawColorHex == hex) DeckKnobYellow else Color.Gray, CircleShape)
                                        .clickable { drawColorHex = hex; isEraser = false }
                                )
                            }
                            item {
                                Slider(value = drawStrokeWidth, onValueChange = { drawStrokeWidth = it }, valueRange = 4f..28f, modifier = Modifier.width(120.dp))
                            }
                        }
                    }
                }
            }

            // FILTERS & ADJUSTMENTS BAR
            AnimatedVisibility(
                visible = showFiltersStrip || showAdjustments,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 122.dp)
            ) {
                Surface(color = Color.Black.copy(alpha = 0.85f), shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        if (showFiltersStrip) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StoryFilter.entries.forEach { f ->
                                    val selected = draft.filterName == f.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.updateActiveDraft { it.copy(filterName = f.id) } },
                                        label = { Text(f.label, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                        if (showAdjustments) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Bright", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                                Slider(value = draft.brightness, onValueChange = { v -> viewModel.updateActiveDraft { it.copy(brightness = v) } }, valueRange = -0.4f..0.4f, modifier = Modifier.weight(1f))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Contr", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                                Slider(value = draft.contrast, onValueChange = { v -> viewModel.updateActiveDraft { it.copy(contrast = v) } }, valueRange = 0.5f..1.8f, modifier = Modifier.weight(1f))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Sat", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.width(50.dp))
                                Slider(value = draft.saturation, onValueChange = { v -> viewModel.updateActiveDraft { it.copy(saturation = v) } }, valueRange = 0f..2f, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // BOTTOM CREATIVE DOCK & PUBLISH BAR
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xFF09090B))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                viewModel.errorMessage?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    item { StudioToolChip(Icons.Default.TextFields, "Text") { showTextEditor = true } }
                    item { StudioToolChip(Icons.Default.Brush, "Draw") { isDrawingMode = !isDrawingMode } }
                    item { StudioToolChip(Icons.Default.AutoAwesome, "Stickers") { showStickerPicker = true } }
                    item { StudioToolChip(Icons.Default.MusicNote, "Music") { showMusicPicker = true } }
                    item { StudioToolChip(Icons.Default.FilterVintage, "Filters") { showFiltersStrip = !showFiltersStrip; showAdjustments = false } }
                    item { StudioToolChip(Icons.Default.Tune, "Adjust") { showAdjustments = !showAdjustments; showFiltersStrip = false } }
                    if (draft.mediaType == "video") {
                        item {
                            StudioToolChip(Icons.Default.Loop, if (draft.isBoomerang) "Boomerang ON" else "Boomerang") {
                                viewModel.updateActiveDraft { it.copy(isBoomerang = !it.isBoomerang) }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.submitStory() },
                    enabled = !viewModel.isUploading,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = Color.Black)
                ) {
                    if (viewModel.isUploading) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Publishing...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Share Story (${viewModel.slideDrafts.size})", fontWeight = FontWeight.Black, fontSize = 15.sp)
                    }
                }
            }
        }
    }

    if (showTextEditor) {
        StoryTextEditorSheet(
            onAddText = { viewModel.addTextLayer(it) },
            onDismiss = { showTextEditor = false }
        )
    }

    if (showStickerPicker) {
        StoryStickerPickerSheet(
            viewModel = viewModel,
            onAddSticker = { viewModel.addSticker(it) },
            onDismiss = { showStickerPicker = false }
        )
    }

    if (showAudienceSheet) {
        StoryAudienceSheet(
            viewModel = viewModel,
            onManageCloseFriends = { showAudienceSheet = false; showCloseFriends = true },
            onDismiss = { showAudienceSheet = false }
        )
    }

    if (showCloseFriends) {
        CloseFriendsSheet(viewModel = viewModel, onDismiss = { showCloseFriends = false })
    }

    if (showMusicPicker) {
        MusicPickerSheet(
            onTrackSelected = { track: MusicDto ->
                viewModel.updateActiveDraft { d ->
                    val hasMusicSticker = d.stickers.any { it.type == StoryStickerType.MUSIC.wireValue }
                    val updatedStickers = if (hasMusicSticker) d.stickers else {
                        d.stickers + StorySticker(
                            type = StoryStickerType.MUSIC.wireValue,
                            label = "${track.title} • ${track.artist}"
                        )
                    }
                    d.copy(music = track, stickers = updatedStickers)
                }
                showMusicPicker = false
            },
            onDismiss = { showMusicPicker = false }
        )
    }
}

@Composable
private fun StudioToolChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        color = Color(0xFF18181B),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = label, tint = DeckKnobYellow, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
