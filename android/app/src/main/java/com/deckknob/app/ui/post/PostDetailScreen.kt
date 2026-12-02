package com.deckknob.app.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.deckknob.app.ui.components.AnimatedFireLikeButton
import com.deckknob.app.ui.components.FireReactionOverlay
import com.deckknob.app.ui.theme.DeckKnobYellow
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailScreen(
    postId: String,
    onBack: () -> Unit,
    onOpenUserProfile: (String) -> Unit,
    viewModel: PostDetailViewModel = hiltViewModel()
) {
    LaunchedEffect(postId) {
        viewModel.loadPost(postId)
    }

    val post = viewModel.post
    val timeFormat = remember { SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()) }

    var showBurst by remember { mutableStateOf(false) }
    var tapOffset by remember { mutableStateOf<Offset?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "POST",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp,
                        letterSpacing = 1.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF09090B))
            )
        },
        containerColor = Color(0xFF09090B),
        contentWindowInsets = WindowInsets.statusBars
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding()
        ) {
            when {
                viewModel.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = DeckKnobYellow)
                    }
                }
                viewModel.errorMessage != null || post == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = viewModel.errorMessage ?: "Post not found.",
                                color = Color(0xFFA1A1AA),
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = onBack,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DeckKnobYellow,
                                    contentColor = Color.Black
                                )
                            ) {
                                Text("Go Back", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        item {
                            // Author Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = post.authorId.isNotBlank()) {
                                        onOpenUserProfile(post.authorId)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF27272A)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (post.authorAvatar.isNotBlank()) {
                                        AsyncImage(
                                            model = post.authorAvatar,
                                            contentDescription = post.authorUsername,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = null,
                                            tint = Color.Gray,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = post.authorUsername.ifBlank { "DECKKNOB Artist" },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    val createdAtText = post.createdAt?.let { timeFormat.format(it) }.orEmpty()
                                    if (createdAtText.isNotBlank()) {
                                        Text(
                                            text = createdAtText,
                                            color = Color(0xFF71717A),
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }

                            // Media with Double-Tap Fire Like
                            if (post.mediaUrl.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .background(Color(0xFF18181B))
                                        .pointerInput(post.id) {
                                            detectTapGestures(
                                                onDoubleTap = { offset ->
                                                    tapOffset = offset
                                                    showBurst = true
                                                    viewModel.likeFromDoubleTap()
                                                }
                                            )
                                        }
                                ) {
                                    AsyncImage(
                                        model = post.mediaUrl,
                                        contentDescription = post.caption,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    FireReactionOverlay(
                                        visible = showBurst,
                                        onDismiss = { showBurst = false },
                                        tapOffset = tapOffset
                                    )
                                }
                            }

                            // Action Bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AnimatedFireLikeButton(
                                    isLiked = post.isLiked,
                                    likesCount = post.likesCount,
                                    onToggleLike = { viewModel.toggleLike() },
                                    isPending = viewModel.isLikeInFlight
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.ChatBubbleOutline,
                                        contentDescription = "Comments",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${maxOf(post.commentsCount, viewModel.comments.size)}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }

                                Spacer(modifier = Modifier.weight(1f))

                                IconButton(onClick = { viewModel.toggleBookmark() }) {
                                    Icon(
                                        imageVector = if (post.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        contentDescription = if (post.isBookmarked) "Remove bookmark" else "Bookmark post",
                                        tint = if (post.isBookmarked) DeckKnobYellow else Color.White
                                    )
                                }
                            }

                            // Caption
                            if (post.caption.isNotBlank()) {
                                Text(
                                    text = post.caption,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                            }

                            if (viewModel.actionFeedback != null) {
                                Text(
                                    text = viewModel.actionFeedback.orEmpty(),
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                            }

                            HorizontalDivider(
                                color = Color(0xFF27272A),
                                modifier = Modifier.padding(vertical = 10.dp)
                            )

                            Text(
                                text = "COMMENTS (${viewModel.comments.size})",
                                color = Color(0xFFA1A1AA),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }

                        if (viewModel.comments.isEmpty()) {
                            item {
                                Text(
                                    text = "No comments yet. Be the first to comment.",
                                    color = Color(0xFF71717A),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        } else {
                            items(viewModel.comments, key = { it.id }) { comment ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF27272A)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (comment.authorAvatar.isNotBlank()) {
                                            AsyncImage(
                                                model = comment.authorAvatar,
                                                contentDescription = comment.authorUsername,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Icon(
                                                Icons.Default.Person,
                                                contentDescription = null,
                                                tint = Color.Gray,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = comment.authorUsername.ifBlank { "User" },
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = comment.text,
                                            color = Color(0xFFE4E4E7),
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Comment Composer
                    Surface(
                        color = Color(0xFF18181B),
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = viewModel.commentInput,
                                onValueChange = { viewModel.commentInput = it },
                                placeholder = {
                                    Text("Add a comment...", color = Color(0xFF71717A), fontSize = 13.sp)
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(22.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = Color(0xFF27272A),
                                    unfocusedContainerColor = Color(0xFF27272A),
                                    focusedBorderColor = Color(0xFF3F3F46),
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                maxLines = 3
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = { viewModel.addComment() },
                                enabled = viewModel.commentInput.isNotBlank() && !viewModel.isSendingComment,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (viewModel.commentInput.isNotBlank() && !viewModel.isSendingComment) DeckKnobYellow else Color(0xFF27272A)
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send comment",
                                    tint = if (viewModel.commentInput.isNotBlank()) Color.Black else Color.Gray,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
