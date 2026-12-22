package com.deckknob.app.ui.feed



import android.content.ActivityNotFoundException
import android.net.Uri

import androidx.activity.compose.rememberLauncherForActivityResult

import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.background

import androidx.compose.foundation.border

import androidx.compose.foundation.clickable

import androidx.compose.foundation.gestures.detectTapGestures

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.lazy.LazyColumn

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.material.icons.Icons

import androidx.compose.material.icons.filled.*

import androidx.compose.material.icons.outlined.Whatshot

import androidx.compose.material3.*

import androidx.compose.runtime.*

import androidx.compose.ui.Alignment

import androidx.compose.ui.Modifier

import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.graphics.Brush

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.ui.layout.ContentScale

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.text.style.TextAlign

import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.ui.unit.dp

import androidx.compose.ui.unit.sp

import androidx.hilt.navigation.compose.hiltViewModel

import coil.compose.AsyncImage

import com.deckknob.app.data.model.EventDto

import com.deckknob.app.data.model.PostDto

import com.deckknob.app.data.model.UserDto
import com.deckknob.app.ui.components.AnnouncementBanner

import com.deckknob.app.ui.components.DeckKnobLogo
import com.deckknob.app.ui.components.DeckKnobPullToRefreshBox

import com.deckknob.app.ui.components.AnimatedFireLikeButton
import com.deckknob.app.ui.components.CommentGifAttachment
import com.deckknob.app.ui.components.CommentInputWithGifBar
import com.deckknob.app.ui.components.instaBounceClickable
import com.deckknob.app.ui.components.rememberInstaToggleScale
import com.deckknob.app.ui.components.FireReactionOverlay

import com.deckknob.app.ui.components.HashtagText

import com.deckknob.app.ui.components.LogoVariant

import com.deckknob.app.ui.components.MusicPickerSheet

import com.deckknob.app.ui.components.NotificationHubSheet

import com.deckknob.app.ui.stories.StoriesStrip

import com.deckknob.app.ui.theme.DeckKnobBlack

import com.deckknob.app.ui.theme.DeckKnobDarkCard

import com.deckknob.app.ui.theme.DeckKnobYellow



@Composable

fun FeedScreen(

    reselectTrigger: Int = 0,

    onOpenCamera: () -> Unit = {},

    onOpenUserProfile: (String) -> Unit = {},

    onOpenEventDetails: (String) -> Unit = {},

    onNavigateToEvents: () -> Unit = {},

    onOpenMessages: () -> Unit = {},

    onOpenSearch: () -> Unit = {},

    onOpenMusicStudio: () -> Unit = {},

    viewModel: FeedViewModel = hiltViewModel()

) {

    val listState = rememberLazyListState()

    LaunchedEffect(reselectTrigger) {
        if (reselectTrigger > 0) {
            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                listState.animateScrollToItem(0)
            } else {
                viewModel.loadFeed()
            }
        }
    }

    Scaffold(

        containerColor = DeckKnobBlack

    ) { padding ->

        Column(

            modifier = Modifier

                .fillMaxSize()

                .padding(padding)

                .statusBarsPadding()

        ) {

            // Header Bar: Brand Logo + Notification Bell + Camera Action

            Row(

                modifier = Modifier

                    .fillMaxWidth()

                    .padding(horizontal = 16.dp, vertical = 8.dp),

                verticalAlignment = Alignment.CenterVertically,

                horizontalArrangement = Arrangement.SpaceBetween

            ) {

                DeckKnobLogo(variant = LogoVariant.Header)



                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {

                    // Music Studio
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .instaBounceClickable(onClick = onOpenMusicStudio),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(DeckKnobYellow.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = "Music Studio",
                                tint = DeckKnobYellow,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Search / Discover
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .instaBounceClickable(onClick = onOpenSearch),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search Users",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Direct Messages
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .instaBounceClickable(onClick = onOpenMessages),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = "Messages",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Notification Bell
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .instaBounceClickable { viewModel.showNotificationHub = true },
                        contentAlignment = Alignment.Center
                    ) {

                        Box(

                            modifier = Modifier

                                .size(38.dp)

                                .clip(CircleShape)

                                .background(Color.White.copy(alpha = 0.08f)),

                            contentAlignment = Alignment.Center

                        ) {

                            BadgedBox(

                                badge = {

                                    if (viewModel.notifications.isNotEmpty()) {

                                        Badge(

                                            containerColor = DeckKnobYellow,

                                            contentColor = Color.Black

                                        ) {

                                            Text(

                                                text = viewModel.notifications.size.toString(),

                                                fontSize = 9.sp,

                                                fontWeight = FontWeight.Black

                                            )

                                        }

                                    }

                                }

                            ) {

                                Icon(

                                    imageVector = Icons.Default.Notifications,

                                    contentDescription = "Notifications",

                                    tint = if (viewModel.notifications.isNotEmpty()) DeckKnobYellow else Color.White,

                                    modifier = Modifier.size(20.dp)

                                )

                            }

                        }

                    }



                    // Camera Button

                    IconButton(

                        onClick = onOpenCamera,

                        modifier = Modifier.size(44.dp)

                    ) {

                        Box(

                            modifier = Modifier

                                .size(38.dp)

                                .clip(CircleShape)

                                .background(Color.White.copy(alpha = 0.08f)),

                            contentAlignment = Alignment.Center

                        ) {

                            Icon(

                                imageVector = Icons.Default.PhotoCamera,

                                contentDescription = "Open Camera",

                                tint = DeckKnobYellow,

                                modifier = Modifier.size(20.dp)

                            )

                        }

                    }

                }

            }



            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 1.dp)



            DeckKnobPullToRefreshBox(
                isRefreshing = viewModel.isLoading,
                onRefresh = { viewModel.loadFeed() },
                modifier = Modifier.weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {

                // Remote Announcement Banner (OTA Configurable)
                item {
                    val remoteConfig by viewModel.remoteConfig.collectAsState()
                    AnnouncementBanner(bannerConfig = remoteConfig.announcementBanner)
                }

                // Extreme Christmas Winter Festival Hero Card
                item {
                    com.deckknob.app.ui.components.ChristmasHeroCard()
                }

                // 1. Editorial Hero Banner (Website Parity)

                item {

                    Box(

                        modifier = Modifier

                            .fillMaxWidth()

                            .background(

                                Brush.verticalGradient(

                                    colors = listOf(

                                        Color(0xFF141416),

                                        Color(0xFF09090B)

                                    )

                                )

                            )

                            .padding(horizontal = 16.dp, vertical = 14.dp)

                    ) {

                        Column {

                            Text(

                                text = "LIVE FROM THE UNDERGROUND",

                                fontSize = 10.sp,

                                fontWeight = FontWeight.Black,

                                letterSpacing = 2.sp,

                                color = DeckKnobYellow

                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(

                                text = "DROP THE NIGHT",

                                fontSize = 28.sp,

                                fontWeight = FontWeight.Black,

                                letterSpacing = (-0.5).sp,

                                color = Color.White

                            )

                            Spacer(modifier = Modifier.height(10.dp))



                            // Running ticker banner pill

                            Box(

                                modifier = Modifier

                                    .fillMaxWidth()

                                    .clip(RoundedCornerShape(20.dp))

                                    .background(Color.White.copy(alpha = 0.04f))

                                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(20.dp))

                                    .padding(horizontal = 14.dp, vertical = 6.dp)

                            ) {

                                Text(

                                    text = "Techno  /  House  /  Klyps  /  Events  /  Backstage  /  Lineups  /  Tonight",

                                    fontSize = 10.sp,

                                    fontWeight = FontWeight.Bold,

                                    letterSpacing = 1.sp,

                                    color = Color.Gray,

                                    maxLines = 1,

                                    overflow = TextOverflow.Ellipsis

                                )

                            }

                        }

                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 1.dp)

                }



                // 2. Stories Strip

                item {

                    StoriesStrip(onOpenUserProfile = onOpenUserProfile)

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 1.dp)

                }



                // 3. Music-Scene Category Filters (Horizontal Chips)

                item {

                    LazyRow(

                        modifier = Modifier

                            .fillMaxWidth()

                            .background(Color(0xFF09090B))

                            .padding(horizontal = 16.dp, vertical = 10.dp),

                        horizontalArrangement = Arrangement.spacedBy(8.dp)

                    ) {

                        items(GENRE_TABS, key = { it }) { genre ->

                            val isSelected = viewModel.activeGenre == genre

                            Box(

                                modifier = Modifier

                                    .clip(RoundedCornerShape(20.dp))

                                    .background(if (isSelected) DeckKnobYellow else Color.White.copy(alpha = 0.04f))

                                    .border(

                                        1.dp,

                                        if (isSelected) DeckKnobYellow else Color.White.copy(alpha = 0.12f),

                                        RoundedCornerShape(20.dp)

                                    )

                                    .clickable { viewModel.activeGenre = genre }

                                    .padding(horizontal = 14.dp, vertical = 6.dp)

                            ) {

                                Text(

                                    text = genre.uppercase(),

                                    fontSize = 10.sp,

                                    fontWeight = FontWeight.Black,

                                    letterSpacing = 1.sp,

                                    color = if (isSelected) Color.Black else Color.LightGray

                                )

                            }

                        }

                    }

                    if (!viewModel.activeHashtag.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "FILTERED BY #${viewModel.activeHashtag!!.uppercase()}",
                                color = DeckKnobYellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = "CLEAR ×",
                                color = Color.LightGray,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.1f))
                                    .clickable { viewModel.activeHashtag = null }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp)

                }



                // 4. Upcoming Events Carousel (Tonight's Gigs)

                if (viewModel.upcomingEvents.isNotEmpty()) {

                    item {

                        Column(

                            modifier = Modifier

                                .fillMaxWidth()

                                .padding(vertical = 12.dp)

                        ) {

                            Row(

                                modifier = Modifier

                                    .fillMaxWidth()

                                    .padding(horizontal = 16.dp),

                                horizontalArrangement = Arrangement.SpaceBetween,

                                verticalAlignment = Alignment.CenterVertically

                            ) {

                                Text(

                                    text = "TONIGHT'S GIGS",

                                    fontSize = 11.sp,

                                    fontWeight = FontWeight.Black,

                                    letterSpacing = 1.5.sp,

                                    color = DeckKnobYellow

                                )

                                Text(

                                    text = "See all →",

                                    fontSize = 11.sp,

                                    fontWeight = FontWeight.Bold,

                                    color = Color.Gray,

                                    modifier = Modifier.clickable { onNavigateToEvents() }

                                )

                            }



                            Spacer(modifier = Modifier.height(10.dp))



                            LazyRow(

                                contentPadding = PaddingValues(horizontal = 16.dp),

                                horizontalArrangement = Arrangement.spacedBy(12.dp)

                            ) {

                                items(viewModel.upcomingEvents, key = { it.id }) { event ->

                                    UpcomingEventMiniCard(

                                        event = event,

                                        onCardClick = { onOpenEventDetails(event.id) }

                                    )

                                }

                            }

                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 1.dp)

                    }

                }



                // 5. Scene Radar (DJ Discovery Section)

                if (viewModel.sceneRadarDjs.isNotEmpty()) {

                    item {

                        Column(

                            modifier = Modifier

                                .fillMaxWidth()

                                .padding(vertical = 12.dp)

                        ) {

                            Row(

                                modifier = Modifier

                                    .fillMaxWidth()

                                    .padding(horizontal = 16.dp),

                                horizontalArrangement = Arrangement.SpaceBetween,

                                verticalAlignment = Alignment.CenterVertically

                            ) {

                                Row(verticalAlignment = Alignment.CenterVertically) {

                                    Text(

                                        text = "SCENE RADAR",

                                        fontSize = 11.sp,

                                        fontWeight = FontWeight.Black,

                                        letterSpacing = 1.5.sp,

                                        color = Color.White

                                    )

                                    Spacer(modifier = Modifier.width(6.dp))

                                    Text(text = "⚡", fontSize = 11.sp)

                                }

                                Text(

                                    text = "Trending DJs",

                                    fontSize = 10.sp,

                                    fontWeight = FontWeight.Bold,

                                    color = Color.Gray

                                )

                            }



                            Spacer(modifier = Modifier.height(10.dp))



                            LazyRow(

                                contentPadding = PaddingValues(horizontal = 16.dp),

                                horizontalArrangement = Arrangement.spacedBy(10.dp)

                            ) {

                                items(viewModel.sceneRadarDjs, key = { it.uid }) { dj ->

                                    val isFollowed = viewModel.followedDjs.contains(dj.uid)

                                    SceneRadarDjCard(

                                        dj = dj,

                                        isFollowed = isFollowed,

                                        onToggleFollow = { viewModel.toggleFollowDj(dj.uid) },

                                        onOpenProfile = {

                                            if (dj.uid.isNotBlank()) onOpenUserProfile(dj.uid)

                                        }

                                    )

                                }

                            }

                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 1.dp)

                    }

                }



                // 6. Social Feed Posts

                if (viewModel.isLoading && viewModel.posts.isEmpty()) {

                    item {

                        Box(

                            modifier = Modifier

                                .fillMaxWidth()

                                .padding(48.dp),

                            contentAlignment = Alignment.Center

                        ) {

                            CircularProgressIndicator(color = DeckKnobYellow, modifier = Modifier.size(32.dp))

                        }

                    }

                } else if (viewModel.filteredPosts.isEmpty()) {

                    item {

                        Box(

                            modifier = Modifier

                                .fillMaxWidth()

                                .padding(vertical = 48.dp, horizontal = 24.dp),

                            contentAlignment = Alignment.Center

                        ) {

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {

                                Text(text = "🎚️", fontSize = 32.sp)

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(

                                    text = if (viewModel.activeGenre == "All") "NO POSTS YET" else "NO ${viewModel.activeGenre.uppercase()} POSTS",

                                    fontWeight = FontWeight.Bold,

                                    fontSize = 13.sp,

                                    letterSpacing = 1.sp,

                                    color = Color.LightGray

                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(

                                    text = "Be the first underground DJ to share track drops, set transitions, and booth signals.",

                                    fontSize = 11.sp,

                                    color = Color.Gray,

                                    textAlign = TextAlign.Center

                                )

                            }

                        }

                    }

                } else {

                    items(viewModel.filteredPosts, key = { it.id }) { post ->
                        PostCard(
                            post = post,
                            isOwnPost = post.authorId == viewModel.currentUserId,
                            onDeletePost = { viewModel.deletePost(post.id) },
                            onToggleLike = { viewModel.toggleLike(post) },
                            onToggleBookmark = { viewModel.toggleBookmark(post) },
                            onCommentClick = { viewModel.openComments(post.id) },
onHashtagClick = { tag -> viewModel.activeHashtag = if (viewModel.activeHashtag == tag) null else tag },
                            onOpenAuthorProfile = { authorUid ->
                                if (authorUid.isNotBlank()) onOpenUserProfile(authorUid)
                            }
                        )
                    }

                }

                }
            }

        }



        // Notification Hub Bottom Sheet

        if (viewModel.showNotificationHub) {

            NotificationHubSheet(

                notifications = viewModel.notifications,

                isLoading = viewModel.isNotificationsLoading,

                onDismiss = { viewModel.showNotificationHub = false }

            )

        }



        // Create Post Dialog

        if (viewModel.showCreatePostDialog && !viewModel.showMusicPicker) {

            CreatePostDialog(

                caption = viewModel.newPostCaption,

                onCaptionChange = { viewModel.newPostCaption = it },

                mediaUri = viewModel.newPostMediaUri,

                onMediaSelected = { viewModel.newPostMediaUri = it },

                selectedMusic = viewModel.newPostMusic,

                onOpenMusicPicker = { viewModel.showMusicPicker = true },

                onRemoveMusic = { viewModel.newPostMusic = null },

                isPosting = viewModel.isPosting,

                onDismiss = { viewModel.showCreatePostDialog = false },

                onSubmit = { viewModel.submitPost() }

            )

        }



        // Attached Music Soundtrack Picker
        if (viewModel.showMusicPicker) {
            MusicPickerSheet(
                onTrackSelected = { track ->
                    viewModel.newPostMusic = track
                    viewModel.showMusicPicker = false
                },
                onDismiss = { viewModel.showMusicPicker = false }
            )
        }

        // Post Comments Bottom Sheet
        if (viewModel.activeCommentPostId != null) {
            val activePost = viewModel.posts.find { it.id == viewModel.activeCommentPostId }
            PostCommentsSheet(
                post = activePost,
                viewModel = viewModel,
                onDismiss = { viewModel.closeComments() }
            )
        }
    }
}



@Composable

fun UpcomingEventMiniCard(

    event: EventDto,

    onCardClick: () -> Unit = {},

    onRsvpClick: () -> Unit = {}

) {

    Box(

        modifier = Modifier

            .width(220.dp)

            .clip(RoundedCornerShape(16.dp))

            .background(Color(0xFF141416))

            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))

            .clickable { onCardClick() }

            .padding(12.dp)

    ) {

        val flyer = if (event.image.isNotBlank()) event.image else event.media_url

        Column {

            if (flyer.isNotBlank()) {

                AsyncImage(

                    model = flyer,

                    contentDescription = event.title,

                    modifier = Modifier

                        .fillMaxWidth()

                        .height(90.dp)

                        .clip(RoundedCornerShape(10.dp)),

                    contentScale = ContentScale.Crop

                )

                Spacer(modifier = Modifier.height(8.dp))

            }



            Text(

                text = event.title,

                fontSize = 13.sp,

                fontWeight = FontWeight.Bold,

                color = Color.White,

                maxLines = 1,

                overflow = TextOverflow.Ellipsis

            )



            Spacer(modifier = Modifier.height(2.dp))



            Text(

                text = "${event.venue}${if (event.city.isNotBlank()) " • " + event.city else ""}",

                fontSize = 11.sp,

                color = Color.Gray,

                maxLines = 1,

                overflow = TextOverflow.Ellipsis

            )



            Spacer(modifier = Modifier.height(8.dp))



            Row(

                modifier = Modifier.fillMaxWidth(),

                horizontalArrangement = Arrangement.SpaceBetween,

                verticalAlignment = Alignment.CenterVertically

            ) {

                Text(

                    text = event.date.ifBlank { "TONIGHT" },

                    fontSize = 10.sp,

                    fontWeight = FontWeight.Black,

                    color = DeckKnobYellow

                )



                Box(

                    modifier = Modifier

                        .clip(RoundedCornerShape(8.dp))

                        .background(DeckKnobYellow)

                        .clickable { onRsvpClick() }

                        .padding(horizontal = 8.dp, vertical = 3.dp)

                ) {

                    Text(

                        text = "RSVP",

                        fontSize = 9.sp,

                        fontWeight = FontWeight.Black,

                        color = Color.Black

                    )

                }

            }

        }

    }

}



@Composable

fun SceneRadarDjCard(

    dj: UserDto,

    isFollowed: Boolean,

    onToggleFollow: () -> Unit,

    onOpenProfile: () -> Unit = {}

) {

    Box(

        modifier = Modifier

            .width(130.dp)

            .clip(RoundedCornerShape(16.dp))

            .background(Color(0xFF141416))

            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))

            .clickable { onOpenProfile() }

            .padding(12.dp)

    ) {

        Column(

            horizontalAlignment = Alignment.CenterHorizontally,

            modifier = Modifier.fillMaxWidth()

        ) {

            AsyncImage(

                model = dj.profilePic ?: "",

                contentDescription = dj.username,

                modifier = Modifier

                    .size(52.dp)

                    .clip(CircleShape)

                    .background(Color(0xFF27272A)),

                contentScale = ContentScale.Crop

            )



            Spacer(modifier = Modifier.height(8.dp))



            Text(

                text = "@${dj.username}",

                fontSize = 12.sp,

                fontWeight = FontWeight.Bold,

                color = Color.White,

                maxLines = 1,

                overflow = TextOverflow.Ellipsis

            )



            Text(

                text = dj.genre.ifBlank { dj.role.ifBlank { "DJ" } }.uppercase(),

                fontSize = 9.sp,

                fontWeight = FontWeight.Black,

                color = DeckKnobYellow,

                maxLines = 1

            )



            Spacer(modifier = Modifier.height(8.dp))



            Button(

                onClick = onToggleFollow,

                modifier = Modifier

                    .fillMaxWidth()

                    .height(28.dp),

                contentPadding = PaddingValues(0.dp),

                colors = ButtonDefaults.buttonColors(

                    containerColor = if (isFollowed) Color.White.copy(alpha = 0.1f) else DeckKnobYellow,

                    contentColor = if (isFollowed) Color.White else Color.Black

                ),

                shape = RoundedCornerShape(8.dp)

            ) {

                Text(

                    text = if (isFollowed) "Following" else "Follow",

                    fontSize = 10.sp,

                    fontWeight = FontWeight.Black

                )

            }

        }

    }

}



@Composable
fun PostCard(
    post: PostDto,
    isOwnPost: Boolean = false,
    onDeletePost: () -> Unit = {},
    onToggleLike: () -> Unit,
    onToggleBookmark: () -> Unit = {},
    onCommentClick: () -> Unit = {},
    onOpenAuthorProfile: (String) -> Unit = {},
    onHashtagClick: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var showBurst by remember { mutableStateOf(false) }
    var showPostMenu by remember { mutableStateOf(false) }

    var tapOffset by remember { mutableStateOf<Offset?>(null) }



    Column(

        modifier = Modifier

            .fillMaxWidth()

            .padding(vertical = 8.dp)

    ) {

        // Author Header

        Row(

            modifier = Modifier

                .fillMaxWidth()

                .padding(horizontal = 16.dp, vertical = 8.dp),

            verticalAlignment = Alignment.CenterVertically

        ) {

            AsyncImage(

                model = post.authorAvatar,

                contentDescription = post.authorUsername,

                modifier = Modifier

                    .size(38.dp)

                    .clip(CircleShape)

                    .background(Color(0xFF27272A))

                    .clickable {

                        if (post.authorId.isNotBlank()) onOpenAuthorProfile(post.authorId)

                    },

                contentScale = ContentScale.Crop

            )



            Spacer(modifier = Modifier.width(10.dp))



            Column {

                Row(verticalAlignment = Alignment.CenterVertically) {

                    Text(

                        text = post.authorUsername,

                        fontWeight = FontWeight.Bold,

                        fontSize = 13.sp,

                        color = Color.White,

                        modifier = Modifier.clickable {

                            if (post.authorId.isNotBlank()) onOpenAuthorProfile(post.authorId)

                        }

                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(

                        modifier = Modifier

                            .clip(RoundedCornerShape(4.dp))

                            .background(DeckKnobYellow.copy(alpha = 0.15f))

                            .padding(horizontal = 5.dp, vertical = 1.dp)

                    ) {

                        Text(

                            text = post.authorRole.ifBlank { "DJ" }.uppercase(),

                            fontSize = 8.sp,

                            fontWeight = FontWeight.Black,

                            color = DeckKnobYellow

                        )

                    }

                }

            }

            Spacer(modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { showPostMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Post options",
                        tint = Color.Gray
                    )
                }
                DropdownMenu(
                    expanded = showPostMenu,
                    onDismissRequest = { showPostMenu = false },
                    modifier = Modifier.background(Color(0xFF18181B))
                ) {
                    DropdownMenuItem(
                        text = { Text("Save / Unsave", color = Color.White, fontWeight = FontWeight.SemiBold) },
                        leadingIcon = {
                            Icon(Icons.Default.BookmarkBorder, contentDescription = null, tint = DeckKnobYellow)
                        },
                        onClick = {
                            showPostMenu = false
                            onToggleBookmark()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share Post", color = Color.White, fontWeight = FontWeight.SemiBold) },
                        leadingIcon = {
                            Icon(Icons.Default.Share, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            showPostMenu = false
                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, "Check out this post on DECKKNOB: ${post.caption}\nhttps://deckknob.com")
                            }
                            context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Post"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("View Profile", color = Color.White, fontWeight = FontWeight.SemiBold) },
                        leadingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            showPostMenu = false
                            onOpenAuthorProfile(post.authorId)
                        }
                    )
                    if (isOwnPost) {
                        DropdownMenuItem(
                            text = { Text("Delete Post", color = Color(0xFFFF453A), fontWeight = FontWeight.Bold) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFF453A))
                            },
                            onClick = {
                                showPostMenu = false
                                onDeletePost()
                            }
                        )
                    }
                }
            }

        }



        // Post Media with tap-position-aware Fire reaction

        if (post.mediaUrl.isNotEmpty()) {

            Box(

                modifier = Modifier

                    .fillMaxWidth()

                    .aspectRatio(4f / 5f)

                    .background(DeckKnobDarkCard)

                    .pointerInput(Unit) {

                        detectTapGestures(

                            onDoubleTap = { offset ->
                                tapOffset = offset
                                showBurst = true
                                if (!post.isLiked) {
                                    onToggleLike()
                                }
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



                // Tap-position-aware Fire reaction animation

                FireReactionOverlay(

                    visible = showBurst,

                    tapOffset = tapOffset,

                    onDismiss = {

                        showBurst = false

                        tapOffset = null

                    }

                )



                // Music Pill

                post.music?.let { music ->

                    Box(

                        modifier = Modifier

                            .align(Alignment.BottomStart)

                            .padding(12.dp)

                            .clip(RoundedCornerShape(20.dp))

                            .background(Color.Black.copy(alpha = 0.75f))

                            .padding(horizontal = 12.dp, vertical = 6.dp)

                    ) {

                        Row(verticalAlignment = Alignment.CenterVertically) {

                            Text(text = "🎵", fontSize = 11.sp)

                            Spacer(modifier = Modifier.width(6.dp))

                            Text(

                                text = "${music.title} • ${music.artist}",

                                color = Color.White,

                                fontSize = 11.sp,

                                fontWeight = FontWeight.Bold

                            )

                        }

                    }

                }

            }

        }



        // Post Action Bar: Fire, Comments, Share

        Row(

            modifier = Modifier

                .fillMaxWidth()

                .padding(horizontal = 16.dp, vertical = 8.dp),

            verticalAlignment = Alignment.CenterVertically,

            horizontalArrangement = Arrangement.spacedBy(16.dp)

        ) {

            AnimatedFireLikeButton(
                isLiked = post.isLiked,
                likesCount = post.likesCount,
                onToggleLike = onToggleLike
            )



            // Comments Button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .instaBounceClickable { onCommentClick() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ChatBubbleOutline,
                    contentDescription = "Comments",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${post.commentsCount}",
                    color = Color.White,
                    fontSize = 13.sp
                )
            }

            // Share Button
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .instaBounceClickable {
                        val sendIntent = android.content.Intent().apply {
                            action = android.content.Intent.ACTION_SEND
                            putExtra(android.content.Intent.EXTRA_TEXT, "Check out this signal on DECKKNOB: ${post.caption}\nhttps://deckknob.com")
                            type = "text/plain"
                        }
                        try {
                            context.startActivity(android.content.Intent.createChooser(sendIntent, "Share Signal"))
                        } catch (_: ActivityNotFoundException) {
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Share",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Bookmark / Save Button
            val bookmarkScale = rememberInstaToggleScale(post.isBookmarked)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .instaBounceClickable(onClick = onToggleBookmark),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (post.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    contentDescription = if (post.isBookmarked) "Saved to vault" else "Save to vault",
                    tint = if (post.isBookmarked) DeckKnobYellow else Color.White,
                    modifier = Modifier
                        .size(22.dp)
                        .scale(bookmarkScale)
                )
            }
        }



        // Caption with clickable yellow hashtags

        if (post.caption.isNotEmpty()) {

            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {

                HashtagText(

                    text = post.caption,

                    color = Color.White,

                    fontSize = 13.sp,

                    onHashtagClick = onHashtagClick

                )

            }

        }



        Spacer(modifier = Modifier.height(12.dp))

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 1.dp)

    }

}



@Composable

fun CreatePostDialog(

    caption: String,

    onCaptionChange: (String) -> Unit,

    mediaUri: Uri?,

    onMediaSelected: (Uri?) -> Unit,

    selectedMusic: com.deckknob.app.data.model.MusicDto?,

    onOpenMusicPicker: () -> Unit,

    onRemoveMusic: () -> Unit,

    isPosting: Boolean,

    onDismiss: () -> Unit,

    onSubmit: () -> Unit

) {

    val launcher = rememberLauncherForActivityResult(

        contract = ActivityResultContracts.GetContent()

    ) { uri: Uri? ->

        onMediaSelected(uri)

    }



    AlertDialog(

        onDismissRequest = onDismiss,

        containerColor = Color(0xFF141416),

        title = {

            Text("DROP A SIGNAL", color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)

        },

        text = {

            Column {

                OutlinedTextField(

                    value = caption,

                    onValueChange = onCaptionChange,

                    placeholder = { Text("What's vibrating tonight? #techno #berlin", color = Color.Gray) },

                    colors = OutlinedTextFieldDefaults.colors(

                        focusedTextColor = Color.White,

                        unfocusedTextColor = Color.White,

                        focusedBorderColor = DeckKnobYellow,

                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)

                    ),

                    modifier = Modifier.fillMaxWidth(),

                    minLines = 3

                )



                Spacer(modifier = Modifier.height(12.dp))

                // Photo Selection & Visual Thumbnail Preview
                if (mediaUri != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1E1E22))
                            .border(1.dp, DeckKnobYellow.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        AsyncImage(
                            model = mediaUri,
                            contentDescription = "Selected Photo Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Top & bottom subtle gradient overlays
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.6f),
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.7f)
                                        )
                                    )
                                )
                        )

                        // Close / Remove Button
                        IconButton(
                            onClick = { onMediaSelected(null) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(32.dp)
                                .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove photo",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Change photo badge at bottom left
                        Surface(
                            color = Color.Black.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .clickable { launcher.launch("image/*") }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.PhotoCamera,
                                    contentDescription = null,
                                    tint = DeckKnobYellow,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "CHANGE PHOTO",
                                    color = DeckKnobYellow,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = { launcher.launch("image/*") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DeckKnobYellow,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SELECT PHOTO FROM GALLERY",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }



                Spacer(modifier = Modifier.height(8.dp))



                // Music Soundtrack Attachment

                if (selectedMusic != null) {

                    Row(

                        modifier = Modifier

                            .fillMaxWidth()

                            .clip(RoundedCornerShape(8.dp))

                            .background(Color(0xFF27272A))

                            .padding(horizontal = 12.dp, vertical = 8.dp),

                        verticalAlignment = Alignment.CenterVertically,

                        horizontalArrangement = Arrangement.SpaceBetween

                    ) {

                        Row(verticalAlignment = Alignment.CenterVertically) {

                            Text(text = "🎵", fontSize = 12.sp)

                            Spacer(modifier = Modifier.width(6.dp))

                            Text(

                                text = "${selectedMusic.title} • ${selectedMusic.artist}",

                                color = DeckKnobYellow,

                                fontSize = 12.sp,

                                fontWeight = FontWeight.Bold,

                                maxLines = 1

                            )

                        }

                        IconButton(onClick = onRemoveMusic, modifier = Modifier.size(24.dp)) {

                            Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.Gray, modifier = Modifier.size(16.dp))

                        }

                    }

                } else {

                    OutlinedButton(

                        onClick = onOpenMusicPicker,

                        modifier = Modifier.fillMaxWidth(),

                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DeckKnobYellow),

                        border = androidx.compose.foundation.BorderStroke(1.dp, DeckKnobYellow.copy(alpha = 0.5f)),

                        shape = RoundedCornerShape(8.dp)

                    ) {

                        Text("🎵 ATTACH ELECTRONIC SOUNDTRACK", fontSize = 11.sp, fontWeight = FontWeight.Bold)

                    }

                }

            }

        },

        confirmButton = {

            Button(

                onClick = onSubmit,

                enabled = !isPosting,

                colors = ButtonDefaults.buttonColors(

                    containerColor = DeckKnobYellow,

                    contentColor = Color.Black

                ),

                shape = RoundedCornerShape(8.dp)

            ) {

                Text(

                    text = if (isPosting) "POSTING..." else "POST SIGNAL",

                    fontWeight = FontWeight.Black

                )

            }

        },

        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = Color.Gray)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostCommentsSheet(
    post: PostDto?,
    viewModel: FeedViewModel,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121214),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "COMMENTS (${post?.commentsCount ?: viewModel.comments.size})",
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    letterSpacing = 1.sp,
                    color = Color.White
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.Gray)
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 340.dp)
                    .padding(vertical = 12.dp)
            ) {
                if (viewModel.isLoadingComments) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = DeckKnobYellow
                    )
                } else if (viewModel.comments.isEmpty()) {
                    Text(
                        text = "No comments yet. Drop the first beat!",
                        color = Color.Gray,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(viewModel.comments, key = { it.id }) { comment ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF27272A)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (comment.authorAvatar.isNotEmpty()) {
                                        coil.compose.AsyncImage(
                                            model = comment.authorAvatar,
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    } else {
                                        Text(
                                            text = comment.authorUsername.take(1).uppercase(),
                                            fontWeight = FontWeight.Bold,
                                            color = DeckKnobYellow
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "@${comment.authorUsername}",
                                        color = DeckKnobYellow,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = comment.text,
                                        color = Color.White,
                                        fontSize = 13.sp
                                    )
                                    CommentGifAttachment(gifUrl = comment.gifUrl)
                                }
                            }
                        }
                    }
                }
            }

            // Input Bar with Gboard GIF support
            CommentInputWithGifBar(
                text = viewModel.newCommentText,
                onTextChange = { viewModel.newCommentText = it },
                selectedGifUri = viewModel.newCommentGifUri,
                onGifSelected = { viewModel.newCommentGifUri = it },
                isSubmitting = viewModel.isSubmittingComment,
                onSend = {
                    post?.id?.let { pid ->
                        viewModel.addComment(pid, viewModel.newCommentText, viewModel.newCommentGifUri)
                    }
                }
            )
        }
    }
}

