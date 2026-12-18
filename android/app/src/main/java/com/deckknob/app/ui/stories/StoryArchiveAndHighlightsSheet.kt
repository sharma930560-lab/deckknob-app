package com.deckknob.app.ui.stories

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
import com.deckknob.app.data.model.StoryDto
import com.deckknob.app.data.model.StoryInsightsSummary
import com.deckknob.app.ui.theme.DeckKnobYellow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryInsightsSheet(
    story: StoryDto,
    insights: StoryInsightsSummary?,
    isLoading: Boolean,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF101014)) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 340.dp, max = 560.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Story Insights & Viewers", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Story", tint = Color(0xFFEF4444))
                }
            }
            if (isLoading || insights == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DeckKnobYellow)
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    InsightStatChip("Views", insights.totalViews.toString())
                    InsightStatChip("Likes", insights.likesCount.toString())
                    InsightStatChip("Replies", insights.repliesCount.toString())
                    InsightStatChip("Stickers", insights.stickerResponseCount.toString())
                }
                HorizontalDivider(color = Color(0xFF27272A))
                if (insights.viewers.isEmpty()) {
                    Text("No viewers yet.", color = Color.Gray, fontSize = 13.sp)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(insights.viewers, key = { it.uid }) { viewer ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AsyncImage(
                                        model = viewer.avatar,
                                        contentDescription = viewer.username,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF27272A))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("@${viewer.username.ifBlank { viewer.uid }}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (viewer.reactionEmoji.isNotBlank()) Text(viewer.reactionEmoji, fontSize = 18.sp)
                                    if (viewer.liked) Icon(Icons.Default.Favorite, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightStatChip(label: String, value: String) {
    Surface(color = Color(0xFF18181B), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = DeckKnobYellow, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Text(label, color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryArchiveAndHighlightsSheet(
    viewModel: StoriesViewModel,
    onOpenStory: (StoryDto) -> Unit,
    onDismiss: () -> Unit
) {
    LaunchedEffect(Unit) { viewModel.loadArchiveAndHighlights() }
    var selectedStoryIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var highlightTitle by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF101014)) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 420.dp, max = 640.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Story Archive & Highlights", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)

            if (viewModel.highlights.isNotEmpty()) {
                Text("YOUR HIGHLIGHTS", color = DeckKnobYellow, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(viewModel.highlights, key = { it.id }) { hl ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, DeckKnobYellow, CircleShape)
                                    .background(Color(0xFF18181B)),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = hl.coverUrl,
                                    contentDescription = hl.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Text(hl.title, color = Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }

            if (selectedStoryIds.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = highlightTitle,
                        onValueChange = { highlightTitle = it },
                        placeholder = { Text("Highlight title", color = Color.Gray) },
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    Button(
                        onClick = {
                            val cover = viewModel.archivedStories.firstOrNull { selectedStoryIds.contains(it.id) }?.displayMediaUrl.orEmpty()
                            viewModel.createHighlight(highlightTitle, cover, selectedStoryIds.toList())
                            selectedStoryIds = emptySet()
                            highlightTitle = ""
                        },
                        enabled = highlightTitle.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = Color.Black)
                    ) {
                        Text("Save (${selectedStoryIds.size})", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Text("ARCHIVE (${viewModel.archivedStories.size})", color = Color.Gray, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            if (viewModel.archivedStories.isEmpty()) {
                Text("No archived or active stories yet.", color = Color.Gray, fontSize = 13.sp)
            } else {
                LazyVerticalGrid(columns = GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(viewModel.archivedStories, key = { it.id }) { story ->
                        val picked = selectedStoryIds.contains(story.id)
                        Box(
                            modifier = Modifier
                                .aspectRatio(0.75f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(2.dp, if (picked) DeckKnobYellow else Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable { onOpenStory(story) }
                        ) {
                            AsyncImage(
                                model = story.displayMediaUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            IconButton(
                                onClick = {
                                    selectedStoryIds = if (picked) selectedStoryIds - story.id else selectedStoryIds + story.id
                                },
                                modifier = Modifier.align(Alignment.TopEnd).size(26.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = if (picked) Icons.Default.CheckCircle else Icons.Default.AddCircleOutline,
                                    contentDescription = "Select for Highlight",
                                    tint = if (picked) DeckKnobYellow else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloseFriendsSheet(
    viewModel: StoriesViewModel,
    onDismiss: () -> Unit
) {
    LaunchedEffect(Unit) {
        viewModel.loadArchiveAndHighlights()
        viewModel.onSearchMentions("")
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF101014)) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 360.dp, max = 560.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFF22C55E))
                Text("Close Friends", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
            OutlinedTextField(
                value = viewModel.mentionSearchQuery,
                onValueChange = { viewModel.onSearchMentions(it) },
                placeholder = { Text("Search users to add...", color = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
            val cfIds = viewModel.closeFriends.map { it.uid }.toSet()
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(viewModel.mentionCandidates, key = { it.uid }) { user ->
                    val isCf = cfIds.contains(user.uid)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = user.profilePic,
                                contentDescription = user.username,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF27272A))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("@${user.username}", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        Switch(
                            checked = isCf,
                            onCheckedChange = { checked ->
                                if (checked) viewModel.addCloseFriend(user) else viewModel.removeCloseFriend(user.uid)
                            }
                        )
                    }
                }
            }
        }
    }
}
