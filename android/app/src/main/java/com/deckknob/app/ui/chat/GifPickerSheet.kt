package com.deckknob.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.deckknob.app.data.repository.GifItem
import com.deckknob.app.ui.theme.DeckKnobYellow

private val GIF_CATEGORIES = listOf("Trending", "DJ", "Party", "Fire", "Hype", "Dance", "Bass")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GifPickerSheet(
    gifs: List<GifItem>,
    query: String,
    isLoading: Boolean,
    errorMessage: String?,
    onQueryChange: (String) -> Unit,
    onCategorySelected: (String) -> Unit,
    onSelectGif: (GifItem) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedGifPreview by remember { mutableStateOf<GifItem?>(null) }
    var customGifUrl by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101014),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 600.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.GifBox, contentDescription = null, tint = DeckKnobYellow)
                    Text("Send a GIF", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search GIFs...", color = Color.Gray, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.Gray) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = DeckKnobYellow,
                    unfocusedBorderColor = Color(0xFF27272A),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF18181B),
                    unfocusedContainerColor = Color(0xFF18181B)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(GIF_CATEGORIES) { cat ->
                    val isSelected = (cat == "Trending" && query.isBlank()) || query.equals(cat, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onCategorySelected(if (cat == "Trending") "" else cat) },
                        label = { Text(cat, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeckKnobYellow,
                            selectedLabelColor = Color.Black,
                            containerColor = Color(0xFF18181B),
                            labelColor = Color.White
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val preview = selectedGifPreview
            if (preview != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF18181B))
                        .border(1.dp, DeckKnobYellow.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AsyncImage(
                        model = preview.fullUrl,
                        contentDescription = preview.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { selectedGifPreview = null },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Back", color = Color.White)
                        }
                        Button(
                            onClick = {
                                onSelectGif(preview)
                                selectedGifPreview = null
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = Color.Black),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Send GIF", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (isLoading) {
                        CircularProgressIndicator(color = DeckKnobYellow, modifier = Modifier.align(Alignment.Center))
                    } else if (!errorMessage.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = errorMessage,
                                color = Color(0xFFD4D4D8),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                            OutlinedTextField(
                                value = customGifUrl,
                                onValueChange = { customGifUrl = it },
                                placeholder = { Text("Paste https://...gif link", color = Color.Gray, fontSize = 13.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = DeckKnobYellow,
                                    unfocusedBorderColor = Color(0xFF27272A),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedContainerColor = Color(0xFF18181B),
                                    unfocusedContainerColor = Color(0xFF18181B)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            val trimmedUrl = customGifUrl.trim()
                            val validUrl = trimmedUrl.startsWith("https://", ignoreCase = true)
                            if (validUrl) {
                                AsyncImage(
                                    model = trimmedUrl,
                                    contentDescription = "GIF preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF18181B))
                                )
                            }
                            Button(
                                onClick = {
                                    onSelectGif(
                                        GifItem(
                                            id = "url_${System.currentTimeMillis()}",
                                            title = "GIF",
                                            previewUrl = trimmedUrl,
                                            fullUrl = trimmedUrl
                                        )
                                    )
                                    customGifUrl = ""
                                    onDismiss()
                                },
                                enabled = validUrl,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DeckKnobYellow,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Send GIF", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else if (gifs.isEmpty()) {
                        Text(
                            text = "No GIFs found",
                            color = Color.Gray,
                            fontSize = 13.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(gifs, key = { it.id }) { gif ->
                                AsyncImage(
                                    model = gif.previewUrl,
                                    contentDescription = gif.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF18181B))
                                        .clickable { selectedGifPreview = gif }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
