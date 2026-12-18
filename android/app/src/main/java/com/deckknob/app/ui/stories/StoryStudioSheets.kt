package com.deckknob.app.ui.stories

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.deckknob.app.data.model.StoryAudienceType
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryStickerType
import com.deckknob.app.data.model.StoryTextLayer
import com.deckknob.app.ui.theme.DeckKnobYellow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TEXT_COLORS = listOf("#FFFFFF", "#DFE104", "#000000", "#FF3B30", "#00E5FF", "#22C55E", "#A855F7")
private val QUICK_EMOJIS = listOf("🔥", "🎧", "⚡", "🪩", "🙌", "❤️", "💯", "🥳", "🎶", "🔊")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryTextEditorSheet(
    onAddText: (StoryTextLayer) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    var fontFamily by remember { mutableStateOf("default") }
    var colorHex by remember { mutableStateOf("#FFFFFF") }
    var highlightStyle by remember { mutableStateOf("translucent") }
    var animationPreset by remember { mutableStateOf("none") }
    var fontSizeSp by remember { mutableFloatStateOf(24f) }
    var isBold by remember { mutableStateOf(true) }
    var isItalic by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF101014)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Add Text Layer", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Type your story text...", color = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("default" to "Sans", "serif" to "Serif", "mono" to "Mono", "display" to "Display")) { (id, label) ->
                    FilterChip(
                        selected = fontFamily == id,
                        onClick = { fontFamily = id },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TEXT_COLORS) { hex ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(hex))
                            .border(2.dp, if (colorHex == hex) DeckKnobYellow else Color.Gray, CircleShape)
                            .clickable { colorHex = hex }
                    )
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("none" to "Plain", "translucent" to "Glass", "solid" to "Solid", "outline" to "Outline")) { (id, label) ->
                    FilterChip(selected = highlightStyle == id, onClick = { highlightStyle = id }, label = { Text(label, fontSize = 11.sp) })
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("none" to "Static", "pulse" to "Pulse", "fade" to "Fade")) { (id, label) ->
                    FilterChip(selected = animationPreset == id, onClick = { animationPreset = id }, label = { Text(label, fontSize = 11.sp) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(selected = isBold, onClick = { isBold = !isBold }, label = { Text("Bold") })
                FilterChip(selected = isItalic, onClick = { isItalic = !isItalic }, label = { Text("Italic") })
                Text("Size ${fontSizeSp.toInt()}", color = Color.Gray, fontSize = 12.sp)
                Slider(value = fontSizeSp, onValueChange = { fontSizeSp = it }, valueRange = 14f..44f, modifier = Modifier.weight(1f))
            }
            Button(
                onClick = {
                    if (text.isNotBlank()) {
                        onAddText(
                            StoryTextLayer(
                                text = text.trim(),
                                fontFamily = fontFamily,
                                fontSizeSp = fontSizeSp,
                                colorHex = colorHex,
                                highlightStyle = highlightStyle,
                                animationPreset = animationPreset,
                                isBold = isBold,
                                isItalic = isItalic
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = Color.Black)
            ) {
                Text("Add to Story", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryStickerPickerSheet(
    viewModel: StoriesViewModel,
    onAddSticker: (StorySticker) -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf("all") } // all, mention, poll, quiz, question, slider, gif, custom
    var promptText by remember { mutableStateOf("") }
    var opt1 by remember { mutableStateOf("Yes") }
    var opt2 by remember { mutableStateOf("No") }
    var opt3 by remember { mutableStateOf("") }
    var correctIdx by remember { mutableIntStateOf(0) }
    var linkUrl by remember { mutableStateOf("") }
    var sliderEmoji by remember { mutableStateOf("🔥") }

    val customStickerPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onAddSticker(
                StorySticker(
                    type = StoryStickerType.CUSTOM_IMAGE.wireValue,
                    label = "Photo",
                    customImageUrl = uri.toString()
                )
            )
            onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF101014)) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 380.dp, max = 560.dp).padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Stickers", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                if (activeTab != "all") {
                    TextButton(onClick = { activeTab = "all" }) { Text("Back", color = DeckKnobYellow) }
                }
            }

            when (activeTab) {
                "all" -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        items(QUICK_EMOJIS) { emoji ->
                            Text(
                                text = emoji,
                                fontSize = 28.sp,
                                modifier = Modifier.clickable {
                                    onAddSticker(StorySticker(type = StoryStickerType.EMOJI.wireValue, emoji = emoji))
                                    onDismiss()
                                }
                            )
                        }
                    }
                    val tiles = listOf(
                        "mention" to "@Mention",
                        "poll" to "Poll",
                        "quiz" to "Quiz",
                        "question" to "Questions",
                        "slider" to "Emoji Slider",
                        "add_yours" to "Add Yours",
                        "countdown" to "Countdown",
                        "link" to "Link",
                        "location" to "Location",
                        "hashtag" to "#Hashtag",
                        "time" to "Time",
                        "date" to "Date",
                        "gif" to "GIFs",
                        "photo" to "Photo Sticker"
                    )
                    LazyVerticalGrid(columns = GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(tiles) { (key, label) ->
                            Surface(
                                color = Color(0xFF18181B),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.clickable {
                                    when (key) {
                                        "time" -> {
                                            val t = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                                            onAddSticker(StorySticker(type = StoryStickerType.TIME.wireValue, label = t))
                                            onDismiss()
                                        }
                                        "date" -> {
                                            val d = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date())
                                            onAddSticker(StorySticker(type = StoryStickerType.DATE.wireValue, label = d))
                                            onDismiss()
                                        }
                                        "photo" -> customStickerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        "mention" -> {
                                            viewModel.onSearchMentions("")
                                            activeTab = "mention"
                                        }
                                        "gif" -> {
                                            viewModel.loadGifStickers("")
                                            activeTab = "gif"
                                        }
                                        else -> activeTab = key
                                    }
                                }
                            ) {
                                Box(modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                    Text(label, color = DeckKnobYellow, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                "mention" -> {
                    OutlinedTextField(
                        value = viewModel.mentionSearchQuery,
                        onValueChange = { viewModel.onSearchMentions(it) },
                        placeholder = { Text("Search @username or name...", color = Color.Gray) },
                        leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null, tint = DeckKnobYellow) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    viewModel.mentionErrorMessage?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (viewModel.isSearchingMentions) {
                        CircularProgressIndicator(color = DeckKnobYellow, modifier = Modifier.align(Alignment.CenterHorizontally))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(viewModel.mentionCandidates, key = { it.uid }) { user ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF18181B))
                                        .clickable { viewModel.addMentionSticker(user, onSuccess = onDismiss) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = user.profilePic,
                                        contentDescription = user.username,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF27272A))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(user.name.ifBlank { user.username }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("@${user.username}", color = DeckKnobYellow, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                "gif" -> {
                    OutlinedTextField(
                        value = viewModel.gifQuery,
                        onValueChange = { viewModel.loadGifStickers(it) },
                        placeholder = { Text("Search GIFs...", color = Color.Gray) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    when {
                        viewModel.isLoadingGifs -> CircularProgressIndicator(color = DeckKnobYellow, modifier = Modifier.align(Alignment.CenterHorizontally))
                        viewModel.gifErrorMessage != null -> Text(viewModel.gifErrorMessage.orEmpty(), color = Color.Gray, fontSize = 13.sp)
                        else -> {
                            LazyVerticalGrid(columns = GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(viewModel.gifResults, key = { it.id }) { gif ->
                                    AsyncImage(
                                        model = gif.previewUrl,
                                        contentDescription = gif.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.height(90.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                            onAddSticker(StorySticker(type = StoryStickerType.GIF.wireValue, label = gif.title, gifUrl = gif.fullUrl))
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = promptText,
                            onValueChange = { promptText = it },
                            label = {
                                Text(
                                    when (activeTab) {
                                        "location" -> "Location name"
                                        "hashtag" -> "Hashtag (without #)"
                                        "link" -> "Link label"
                                        else -> "Prompt / Question"
                                    },
                                    color = Color.Gray
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                        )
                        if (activeTab == "poll" || activeTab == "quiz") {
                            OutlinedTextField(value = opt1, onValueChange = { opt1 = it }, label = { Text("Option 1", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                            OutlinedTextField(value = opt2, onValueChange = { opt2 = it }, label = { Text("Option 2", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                        }
                        if (activeTab == "quiz") {
                            OutlinedTextField(value = opt3, onValueChange = { opt3 = it }, label = { Text("Option 3 (optional)", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0, 1, 2).forEach { idx ->
                                    FilterChip(selected = correctIdx == idx, onClick = { correctIdx = idx }, label = { Text("Correct #${idx + 1}") })
                                }
                            }
                        }
                        if (activeTab == "link") {
                            OutlinedTextField(value = linkUrl, onValueChange = { linkUrl = it }, label = { Text("https://...", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                        }
                        if (activeTab == "slider") {
                            OutlinedTextField(value = sliderEmoji, onValueChange = { sliderEmoji = it }, label = { Text("Slider Emoji", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                        }
                        Button(
                            onClick = {
                                val sticker = when (activeTab) {
                                    "poll" -> StorySticker(type = StoryStickerType.POLL.wireValue, questionPrompt = promptText.ifBlank { "Vote now" }, options = listOf(opt1, opt2).filter { it.isNotBlank() })
                                    "quiz" -> StorySticker(type = StoryStickerType.QUIZ.wireValue, questionPrompt = promptText.ifBlank { "Quiz" }, options = listOf(opt1, opt2, opt3).filter { it.isNotBlank() }, correctOptionIndex = correctIdx)
                                    "question" -> StorySticker(type = StoryStickerType.QUESTION.wireValue, questionPrompt = promptText.ifBlank { "Ask me anything" })
                                    "slider" -> StorySticker(type = StoryStickerType.EMOJI_SLIDER.wireValue, questionPrompt = promptText.ifBlank { "Rate this" }, emoji = sliderEmoji.ifBlank { "🔥" })
                                    "add_yours" -> StorySticker(type = StoryStickerType.ADD_YOURS.wireValue, questionPrompt = promptText.ifBlank { "Your Turn" })
                                    "countdown" -> StorySticker(type = StoryStickerType.COUNTDOWN.wireValue, label = promptText.ifBlank { "Set Countdown" }, targetTimestampMs = System.currentTimeMillis() + 86_400_000L)
                                    "link" -> StorySticker(type = StoryStickerType.LINK.wireValue, label = promptText.ifBlank { "Open Link" }, linkUrl = linkUrl)
                                    "location" -> StorySticker(type = StoryStickerType.LOCATION.wireValue, label = promptText.ifBlank { "Club Night" })
                                    else -> StorySticker(type = StoryStickerType.HASHTAG.wireValue, label = "#${promptText.removePrefix("#").ifBlank { "deckknob" }}")
                                }
                                onAddSticker(sticker)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = Color.Black)
                        ) {
                            Text("Add Sticker", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryAudienceSheet(
    viewModel: StoriesViewModel,
    onManageCloseFriends: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF101014)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Story Audience & Privacy", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
            StoryAudienceType.entries.forEach { aud ->
                val isSelected = viewModel.selectedAudience == aud
                Surface(
                    color = if (isSelected) Color(0xFF27272A) else Color(0xFF18181B),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.selectedAudience = aud }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (aud == StoryAudienceType.CLOSE_FRIENDS) Icons.Default.Star else Icons.Default.Public,
                                contentDescription = null,
                                tint = if (aud == StoryAudienceType.CLOSE_FRIENDS) Color(0xFF22C55E) else DeckKnobYellow
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(aud.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        if (isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = DeckKnobYellow)
                    }
                }
            }
            TextButton(onClick = onManageCloseFriends) {
                Text("Manage Close Friends (${viewModel.closeFriends.size})", color = Color(0xFF22C55E), fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Allow Story Sharing", color = Color.White, fontSize = 14.sp)
                Switch(checked = viewModel.allowSharing, onCheckedChange = { viewModel.allowSharing = it })
            }
            Text("Replies", color = Color.Gray, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("everyone" to "Everyone", "followers" to "Followers", "off" to "Off").forEach { (id, label) ->
                    FilterChip(selected = viewModel.replyPermission == id, onClick = { viewModel.replyPermission = id }, label = { Text(label) })
                }
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = Color.Black)
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    }
}
