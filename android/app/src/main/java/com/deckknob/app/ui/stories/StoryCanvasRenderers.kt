package com.deckknob.app.ui.stories

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.deckknob.app.data.model.MusicDto
import com.deckknob.app.data.model.StoryDrawingPath
import com.deckknob.app.data.model.StoryPoint
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryStickerResponse
import com.deckknob.app.data.model.StoryStickerType
import com.deckknob.app.data.model.StoryTextLayer
import com.deckknob.app.ui.theme.DeckKnobYellow
import kotlin.math.roundToInt

fun parseHexColor(hex: String, fallback: Color = Color.White): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}

fun buildAdjustmentColorFilter(
    filterName: String,
    brightness: Float,
    contrast: Float,
    saturation: Float
): ColorFilter? {
    val isMono = filterName == "mono"
    val effSat = if (isMono) 0f else saturation
    if (effSat == 1f && contrast == 1f && brightness == 0f) return null

    val satMatrix = ColorMatrix().apply { setToSaturation(effSat) }
    val b = brightness * 255f
    val c = contrast
    val t = (1f - c) * 128f + b
    val bcMatrix = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )
    satMatrix.timesAssign(bcMatrix)
    return ColorFilter.colorMatrix(satMatrix)
}

@Composable
fun StoryDrawingOverlay(
    paths: List<StoryDrawingPath>,
    isDrawingEnabled: Boolean,
    activeColorHex: String,
    activeStrokeWidth: Float,
    isHighlighter: Boolean,
    isEraser: Boolean,
    onPathCompleted: (StoryDrawingPath) -> Unit,
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var currentPoints by remember { mutableStateOf<List<StoryPoint>>(emptyList()) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .then(
                if (isDrawingEnabled) {
                    Modifier.pointerInput(activeColorHex, activeStrokeWidth, isHighlighter, isEraser) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = canvasSize.width.coerceAtLeast(1).toFloat()
                                val h = canvasSize.height.coerceAtLeast(1).toFloat()
                                currentPoints = listOf(StoryPoint(offset.x / w, offset.y / h))
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val w = canvasSize.width.coerceAtLeast(1).toFloat()
                                val h = canvasSize.height.coerceAtLeast(1).toFloat()
                                currentPoints = currentPoints + StoryPoint(
                                    (change.position.x / w).coerceIn(0f, 1f),
                                    (change.position.y / h).coerceIn(0f, 1f)
                                )
                            },
                            onDragEnd = {
                                if (currentPoints.isNotEmpty()) {
                                    onPathCompleted(
                                        StoryDrawingPath(
                                            points = currentPoints,
                                            colorHex = activeColorHex,
                                            strokeWidth = activeStrokeWidth,
                                            isHighlighter = isHighlighter,
                                            isEraser = isEraser
                                        )
                                    )
                                }
                                currentPoints = emptyList()
                            },
                            onDragCancel = { currentPoints = emptyList() }
                        )
                    }
                } else Modifier
            )
    ) {
        fun drawNormPath(pts: List<StoryPoint>, colorHex: String, width: Float, highlighter: Boolean, eraser: Boolean) {
            if (pts.size < 2) return
            val path = Path().apply {
                moveTo(pts.first().x * size.width, pts.first().y * size.height)
                for (i in 1 until pts.size) {
                    lineTo(pts[i].x * size.width, pts[i].y * size.height)
                }
            }
            val baseColor = parseHexColor(colorHex, DeckKnobYellow)
            drawPath(
                path = path,
                color = if (eraser) Color.Transparent else if (highlighter) baseColor.copy(alpha = 0.42f) else baseColor,
                style = Stroke(
                    width = if (highlighter) width * 2.1f else width,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                ),
                blendMode = if (eraser) BlendMode.Clear else BlendMode.SrcOver
            )
        }

        paths.forEach { p ->
            drawNormPath(p.points, p.colorHex, p.strokeWidth, p.isHighlighter, p.isEraser)
        }
        if (currentPoints.size >= 2) {
            drawNormPath(currentPoints, activeColorHex, activeStrokeWidth, isHighlighter, isEraser)
        }
    }
}

@Composable
fun StoryTextLayerView(
    layer: StoryTextLayer,
    containerSize: IntSize,
    editable: Boolean,
    onTransformChange: (StoryTextLayer) -> Unit = {},
    onDelete: (() -> Unit)? = null
) {
    val infinite = rememberInfiniteTransition(label = "textAnim")
    val pulseScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = if (layer.animationPreset == "pulse") 1.07f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulse"
    )
    val fadeAlpha by infinite.animateFloat(
        initialValue = if (layer.animationPreset == "fade") 0.55f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "fade"
    )

    val textColor = parseHexColor(layer.colorHex, Color.White)
    val bgColor = parseHexColor(layer.backgroundHex, Color.Black)
    val resolvedBg = when (layer.highlightStyle) {
        "solid" -> bgColor
        "translucent" -> bgColor.copy(alpha = 0.65f)
        else -> Color.Transparent
    }
    val fontFamily = when (layer.fontFamily) {
        "serif" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        "display" -> FontFamily.Cursive
        else -> FontFamily.SansSerif
    }
    val textAlign = when (layer.alignment) {
        "start" -> TextAlign.Start
        "end" -> TextAlign.End
        else -> TextAlign.Center
    }

    val pxX = (layer.offsetX * containerSize.width).roundToInt() - 120
    val pxY = (layer.offsetY * containerSize.height).roundToInt() - 40

    Box(
        modifier = Modifier
            .offset { IntOffset(pxX, pxY) }
            .graphicsLayer {
                scaleX = layer.scale * pulseScale
                scaleY = layer.scale * pulseScale
                rotationZ = layer.rotationDeg
            }
            .alpha(fadeAlpha)
            .then(
                if (editable) {
                    Modifier.pointerInput(layer.id, containerSize) {
                        detectTransformGestures { _, pan, zoom, rotation ->
                            val w = containerSize.width.coerceAtLeast(1).toFloat()
                            val h = containerSize.height.coerceAtLeast(1).toFloat()
                            onTransformChange(
                                layer.copy(
                                    offsetX = (layer.offsetX + pan.x / w).coerceIn(0.05f, 0.95f),
                                    offsetY = (layer.offsetY + pan.y / h).coerceIn(0.05f, 0.95f),
                                    scale = (layer.scale * zoom).coerceIn(0.5f, 3f),
                                    rotationDeg = layer.rotationDeg + rotation
                                )
                            )
                        }
                    }
                } else Modifier
            )
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(resolvedBg)
                .then(
                    if (layer.highlightStyle == "outline") {
                        Modifier.border(1.5.dp, textColor, RoundedCornerShape(10.dp))
                    } else Modifier
                )
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = layer.text,
                color = textColor,
                fontSize = layer.fontSizeSp.sp,
                fontFamily = fontFamily,
                fontWeight = if (layer.isBold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (layer.isItalic) FontStyle.Italic else FontStyle.Normal,
                textAlign = textAlign
            )
        }
        if (editable && onDelete != null) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .background(Color.Black.copy(alpha = 0.75f), CircleShape)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Remove text", tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
fun StoryStickerOverlayView(
    sticker: StorySticker,
    containerSize: IntSize,
    editable: Boolean,
    responses: List<StoryStickerResponse> = emptyList(),
    currentUserId: String? = null,
    music: MusicDto? = null,
    onTransformChange: (StorySticker) -> Unit = {},
    onDelete: (() -> Unit)? = null,
    onMentionTap: (String) -> Unit = {},
    onPollVote: (Int) -> Unit = {},
    onQuizAnswer: (Int) -> Unit = {},
    onQuestionTap: () -> Unit = {},
    onSliderChange: (Float) -> Unit = {},
    onLinkTap: (String) -> Unit = {},
    onAddYoursTap: (String) -> Unit = {}
) {
    val pxX = (sticker.offsetX * containerSize.width).roundToInt() - 130
    val pxY = (sticker.offsetY * containerSize.height).roundToInt() - 45

    Box(
        modifier = Modifier
            .offset { IntOffset(pxX, pxY) }
            .graphicsLayer {
                scaleX = sticker.scale
                scaleY = sticker.scale
                rotationZ = sticker.rotationDeg
            }
            .then(
                if (editable) {
                    Modifier.pointerInput(sticker.id, containerSize) {
                        detectTransformGestures { _, pan, zoom, rotation ->
                            val w = containerSize.width.coerceAtLeast(1).toFloat()
                            val h = containerSize.height.coerceAtLeast(1).toFloat()
                            onTransformChange(
                                sticker.copy(
                                    offsetX = (sticker.offsetX + pan.x / w).coerceIn(0.05f, 0.95f),
                                    offsetY = (sticker.offsetY + pan.y / h).coerceIn(0.05f, 0.95f),
                                    scale = (sticker.scale * zoom).coerceIn(0.5f, 2.5f),
                                    rotationDeg = sticker.rotationDeg + rotation
                                )
                            )
                        }
                    }
                } else Modifier
            )
    ) {
        when (sticker.type) {
            StoryStickerType.MENTION.wireValue -> {
                Surface(
                    color = Color.Black.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .border(1.5.dp, DeckKnobYellow, RoundedCornerShape(20.dp))
                        .clickable(enabled = !editable && sticker.mentionedUserId.isNotBlank()) {
                            onMentionTap(sticker.mentionedUserId)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.AlternateEmail, contentDescription = null, tint = DeckKnobYellow, modifier = Modifier.size(16.dp))
                        Text(
                            text = sticker.mentionedUsername.ifBlank { sticker.label.removePrefix("@") },
                            color = DeckKnobYellow,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
            StoryStickerType.POLL.wireValue -> {
                val myVote = responses.firstOrNull { it.responderUid == currentUserId }?.selectedOptionIndex
                val totalVotes = responses.size.coerceAtLeast(1)
                Surface(
                    color = Color(0xFF18181B).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.width(230.dp).border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(sticker.questionPrompt.ifBlank { "Poll" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        sticker.options.forEachIndexed { idx, opt ->
                            val votesForOpt = responses.count { it.selectedOptionIndex == idx }
                            val pct = if (responses.isEmpty()) 0 else ((votesForOpt * 100f) / totalVotes).roundToInt()
                            val isSelected = myVote == idx
                            Surface(
                                color = if (isSelected) DeckKnobYellow else Color(0xFF27272A),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !editable && myVote == null) { onPollVote(idx) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(opt, color = if (isSelected) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    if (myVote != null) {
                                        Text("$pct%", color = if (isSelected) Color.Black else DeckKnobYellow, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            StoryStickerType.QUIZ.wireValue -> {
                val myAnswer = responses.firstOrNull { it.responderUid == currentUserId }?.selectedOptionIndex
                Surface(
                    color = Color(0xFF18181B).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.width(230.dp).border(1.dp, DeckKnobYellow.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(sticker.questionPrompt.ifBlank { "Quiz" }, color = DeckKnobYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        sticker.options.forEachIndexed { idx, opt ->
                            val bg = when {
                                myAnswer == null -> Color(0xFF27272A)
                                idx == sticker.correctOptionIndex -> Color(0xFF22C55E)
                                idx == myAnswer -> Color(0xFFEF4444)
                                else -> Color(0xFF27272A)
                            }
                            Surface(
                                color = bg,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !editable && myAnswer == null) { onQuizAnswer(idx) }
                            ) {
                                Text(
                                    text = opt,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
            StoryStickerType.QUESTION.wireValue -> {
                Surface(
                    color = Color(0xFF18181B).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .width(220.dp)
                        .border(1.dp, DeckKnobYellow.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .clickable(enabled = !editable) { onQuestionTap() }
                ) {
                    Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(sticker.questionPrompt.ifBlank { "Ask me anything" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(color = Color(0xFF27272A), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("Type something...", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
                        }
                    }
                }
            }
            StoryStickerType.EMOJI_SLIDER.wireValue -> {
                val mySlider = responses.firstOrNull { it.responderUid == currentUserId }?.sliderValue
                var sliderPos by remember(sticker.id, mySlider) { mutableFloatStateOf(mySlider ?: 0.5f) }
                Surface(
                    color = Color(0xFF18181B).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.width(220.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("${sticker.emoji} ${sticker.questionPrompt.ifBlank { "Rate this" }}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Slider(
                            value = sliderPos,
                            onValueChange = { if (!editable && mySlider == null) sliderPos = it },
                            onValueChangeFinished = { if (!editable && mySlider == null) onSliderChange(sliderPos) },
                            colors = SliderDefaults.colors(thumbColor = DeckKnobYellow, activeTrackColor = DeckKnobYellow)
                        )
                    }
                }
            }
            StoryStickerType.ADD_YOURS.wireValue -> {
                Surface(
                    color = Color(0xFF18181B).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .border(1.5.dp, DeckKnobYellow, RoundedCornerShape(16.dp))
                        .clickable(enabled = !editable) { onAddYoursTap(sticker.questionPrompt) }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(sticker.questionPrompt.ifBlank { "Add Yours" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Tap to join prompt", color = DeckKnobYellow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            StoryStickerType.LINK.wireValue -> {
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.clickable(enabled = !editable && sticker.linkUrl.isNotBlank()) {
                        onLinkTap(sticker.linkUrl)
                    }
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Link, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(sticker.label.ifBlank { sticker.linkUrl }, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
            StoryStickerType.GIF.wireValue, StoryStickerType.CUSTOM_IMAGE.wireValue -> {
                val url = if (sticker.type == StoryStickerType.GIF.wireValue) sticker.gifUrl else sticker.customImageUrl
                AsyncImage(
                    model = url,
                    contentDescription = sticker.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(130.dp).clip(RoundedCornerShape(12.dp))
                )
            }
            StoryStickerType.EMOJI.wireValue -> {
                Text(text = sticker.emoji.ifBlank { "🔥" }, fontSize = 44.sp)
            }
            StoryStickerType.MUSIC.wireValue -> {
                Surface(color = Color.Black.copy(alpha = 0.78f), shape = RoundedCornerShape(14.dp)) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = DeckKnobYellow, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = music?.let { "${it.title} • ${it.artist}" } ?: sticker.label.ifBlank { "Music" },
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            else -> {
                val icon = when (sticker.type) {
                    StoryStickerType.LOCATION.wireValue -> Icons.Default.LocationOn
                    StoryStickerType.HASHTAG.wireValue -> Icons.Default.Tag
                    StoryStickerType.TIME.wireValue, StoryStickerType.DATE.wireValue, StoryStickerType.COUNTDOWN.wireValue -> Icons.Default.Schedule
                    else -> Icons.Default.AutoAwesome
                }
                Surface(color = Color.Black.copy(alpha = 0.75f), shape = RoundedCornerShape(14.dp)) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = null, tint = DeckKnobYellow, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(sticker.label.ifBlank { sticker.type }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        if (editable && onDelete != null) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .background(Color.Black.copy(alpha = 0.8f), CircleShape)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Remove sticker", tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}
