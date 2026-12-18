package com.deckknob.app.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.deckknob.app.BuildConfig
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.ui.theme.DeckKnobYellow
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

private data class GroupViewerPayload(
    val url: String,
    val mediaType: String,
    val caption: String,
    val allowDownload: Boolean,
    val expiryNotice: String?
)

@Composable
fun GroupChatScreen(
    groupId: String,
    onBack: () -> Unit,
    onOpenGroupDetails: (String) -> Unit,
    onOpenUserProfile: ((String) -> Unit)? = null,
    viewModel: ChatViewModel = hiltViewModel()
) {
    LaunchedEffect(groupId) {
        viewModel.initializeGroupChat(groupId)
    }

    val messages by viewModel.messages.collectAsState()
    val participantProfiles by viewModel.participantProfiles.collectAsState()
    val context = LocalContext.current
    var viewerPayload by remember { mutableStateOf<GroupViewerPayload?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addSelectedMedia(uris, isVideo = false)
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.addSelectedMedia(listOf(uri), isVideo = true)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            runCatching {
                val outFile = File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                }
                viewModel.addSelectedMedia(listOf(Uri.fromFile(outFile)), isVideo = false)
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraLauncher.launch(null)
        } else {
            viewModel.errorMessage = "Camera permission is required to take a photo."
        }
    }

    GroupChatContent(
        groupId = groupId,
        group = viewModel.currentChat,
        messages = messages,
        participantProfiles = participantProfiles,
        currentUserId = viewModel.currentUserId,
        messageInput = viewModel.messageInput,
        onMessageInputChange = { viewModel.messageInput = it },
        isSending = viewModel.isSending,
        isLoading = viewModel.isLoading,
        errorMessage = viewModel.errorMessage,
        onSendMessage = { viewModel.sendMediaOrText() },
        onBack = onBack,
        onOpenGroupDetails = onOpenGroupDetails,
        onOpenUserProfile = onOpenUserProfile,
        pendingAttachments = viewModel.pendingAttachments,
        selectedExpiryOption = viewModel.selectedExpiryOption,
        isUploadingMedia = viewModel.isUploadingMedia,
        onAddPhotosClick = {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onAddVideoClick = {
            videoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
        },
        onCameraClick = {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                cameraLauncher.launch(null)
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        },
        onOpenGifPicker = { viewModel.openGifPicker() },
        onRemovePendingMedia = { viewModel.removePendingMedia(it) },
        onClearPendingMedia = { viewModel.clearPendingMedia() },
        onCancelUpload = { viewModel.cancelCurrentUpload() },
        onRetryUpload = { viewModel.uploadAndSendPendingMedia() },
        onSelectExpiryOption = { viewModel.selectedExpiryOption = it },
        onOpenMediaMessage = { msg ->
            if (msg.isDisappearing) {
                viewModel.openDisappearingMedia(msg) { resolvedUrl ->
                    val notice = if (msg.expiryMode == "view_once") {
                        "View-once media. Screenshots or external cameras may still capture content."
                    } else {
                        MediaExpiryHelper.computeExpiryLabel(msg)
                            ?: "Disappearing media. Screenshots may still capture content."
                    }
                    viewerPayload = GroupViewerPayload(
                        url = resolvedUrl,
                        mediaType = msg.messageType,
                        caption = msg.caption,
                        allowDownload = false,
                        expiryNotice = notice
                    )
                }
            } else {
                val url = msg.mediaUrl?.takeIf { it.isNotBlank() } ?: return@GroupChatContent
                viewerPayload = GroupViewerPayload(
                    url = url,
                    mediaType = msg.messageType,
                    caption = msg.caption,
                    allowDownload = true,
                    expiryNotice = null
                )
            }
        }
    )

    if (viewModel.showGifPicker) {
        GifPickerSheet(
            gifs = viewModel.gifResults,
            query = viewModel.gifQuery,
            isLoading = viewModel.isLoadingGifs,
            errorMessage = viewModel.gifErrorMessage,
            onQueryChange = { viewModel.onGifQueryChanged(it) },
            onCategorySelected = { category ->
                viewModel.onGifQueryChanged(if (category == "Trending") "" else category)
            },
            onSelectGif = { gif -> viewModel.sendGifMessage(gif) },
            onDismiss = { viewModel.showGifPicker = false }
        )
    }

    viewerPayload?.let { payload ->
        MediaViewerDialog(
            mediaUrl = payload.url,
            mediaType = payload.mediaType,
            caption = payload.caption,
            allowDownload = payload.allowDownload,
            expiryNotice = payload.expiryNotice,
            onDismiss = { viewerPayload = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupChatContent(
    groupId: String,
    group: ChatDto?,
    messages: List<ChatMessageDto>,
    participantProfiles: Map<String, UserDto>,
    currentUserId: String?,
    messageInput: String,
    onMessageInputChange: (String) -> Unit,
    isSending: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    onSendMessage: () -> Unit,
    onBack: () -> Unit,
    onOpenGroupDetails: (String) -> Unit,
    onOpenUserProfile: ((String) -> Unit)? = null,
    pendingAttachments: List<PendingMediaAttachment> = emptyList(),
    selectedExpiryOption: ExpiryOption = ExpiryOption.NONE,
    isUploadingMedia: Boolean = false,
    onAddPhotosClick: () -> Unit = {},
    onAddVideoClick: () -> Unit = {},
    onCameraClick: () -> Unit = {},
    onOpenGifPicker: () -> Unit = {},
    onRemovePendingMedia: (String) -> Unit = {},
    onClearPendingMedia: () -> Unit = {},
    onCancelUpload: () -> Unit = {},
    onRetryUpload: () -> Unit = {},
    onSelectExpiryOption: (ExpiryOption) -> Unit = {},
    onOpenMediaMessage: (ChatMessageDto) -> Unit = {}
) {
    var showAttachMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val groupedMessages = remember(messages, currentUserId) {
        buildGroupedMessages(messages, currentUserId)
    }

    val headerMemberAvatars = remember(group?.participants, participantProfiles, currentUserId) {
        group?.participants
            .orEmpty()
            .filter { it != currentUserId }
            .mapNotNull { uid -> participantProfiles[uid]?.profilePic?.trim()?.ifBlank { null } }
            .take(2)
    }

    // Auto-scroll to latest message
    LaunchedEffect(groupedMessages.size) {
        if (groupedMessages.isNotEmpty()) {
            listState.animateScrollToItem(groupedMessages.size - 1)
        }
    }

    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenGroupDetails(groupId) }
                    ) {
                        GroupAvatarView(
                            groupImageUrl = group?.imageUrl,
                            memberAvatarUrls = headerMemberAvatars,
                            contentDescription = group?.name ?: "Group Chat",
                            size = 40.dp
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group?.name ?: "Group Chat",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${group?.memberCount ?: group?.participants?.size ?: 0} members",
                                color = Color(0xFFA1A1AA),
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onOpenGroupDetails(groupId) }) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = "Group Details",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF09090B)
                )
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
            // Independent scrolling message history filling available space
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isLoading && messages.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color(0xFFDFE104))
                    }
                } else if (messages.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Welcome to ${group?.name ?: "the group"}!",
                                color = Color.Gray,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Send the first message to get the conversation going",
                                color = Color(0xFF52525B),
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(groupedMessages, key = { it.message.id }) { item ->
                            val msg = item.message
                            val isMine = item.isMine
                            val cachedProfile = participantProfiles[msg.senderId]
                            val senderDisplayName = if (!isMine) {
                                resolveSenderDisplayName(cachedProfile, msg.senderName)
                            } else {
                                ""
                            }
                            val senderAvatarUrl = if (!isMine) {
                                resolveSenderAvatarUrl(cachedProfile, msg.senderAvatar)
                            } else {
                                null
                            }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (item.showDateHeader && !item.dateHeaderLabel.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            color = Color(0xFF18181B),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = item.dateHeaderLabel,
                                                color = Color(0xFFA1A1AA),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                } else if (item.isFirstInGroup) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (!isMine) {
                                        if (item.isFirstInGroup) {
                                            SafeCircleAvatar(
                                                imageUrl = senderAvatarUrl,
                                                contentDescription = "$senderDisplayName profile picture",
                                                size = 30.dp,
                                                modifier = Modifier
                                                    .padding(top = 14.dp)
                                                    .clickable(
                                                        enabled = msg.senderId.isNotBlank() && onOpenUserProfile != null
                                                    ) {
                                                        onOpenUserProfile?.invoke(msg.senderId)
                                                    }
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.width(30.dp))
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }

                                    Column(
                                        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
                                    ) {
                                        if (!isMine && item.isFirstInGroup) {
                                            Text(
                                                text = senderDisplayName,
                                                color = Color(0xFFA1A1AA),
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .widthIn(max = 260.dp)
                                                    .padding(start = 4.dp, bottom = 3.dp)
                                                    .clickable(
                                                        enabled = msg.senderId.isNotBlank() && onOpenUserProfile != null
                                                    ) {
                                                        onOpenUserProfile?.invoke(msg.senderId)
                                                    }
                                                    .semantics {
                                                        contentDescription = "Sender: $senderDisplayName"
                                                    }
                                            )
                                        }

                                        val bubbleShape = if (isMine) {
                                            RoundedCornerShape(
                                                topStart = 18.dp,
                                                topEnd = if (item.isFirstInGroup) 18.dp else 6.dp,
                                                bottomStart = 18.dp,
                                                bottomEnd = if (item.isLastInGroup) 18.dp else 6.dp
                                            )
                                        } else {
                                            RoundedCornerShape(
                                                topStart = if (item.isFirstInGroup) 18.dp else 6.dp,
                                                topEnd = 18.dp,
                                                bottomStart = if (item.isLastInGroup) 18.dp else 6.dp,
                                                bottomEnd = 18.dp
                                            )
                                        }

                                        Surface(
                                            shape = bubbleShape,
                                            color = if (isMine) Color(0xFFDFE104) else Color(0xFF27272A),
                                            modifier = Modifier.widthIn(max = 280.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                                if (msg.isDisappearing) {
                                                    val expired = MediaExpiryHelper.isMessageExpired(msg)
                                                    val alreadyViewedByMe = msg.expiryMode == "view_once" &&
                                                        (msg.consumed || (currentUserId != null && msg.openedByUids.contains(currentUserId)))
                                                    val canOpen = !expired && !alreadyViewedByMe
                                                    val cardLabel = when {
                                                        alreadyViewedByMe -> "Opened"
                                                        expired -> "Media expired"
                                                        msg.expiryMode == "view_once" ->
                                                            if (msg.messageType == "video") "View-once video" else "View-once photo"
                                                        else ->
                                                            if (msg.messageType == "video") "Disappearing video" else "Disappearing photo"
                                                    }
                                                    val expirySub = if (canOpen) MediaExpiryHelper.computeExpiryLabel(msg) else null

                                                    Surface(
                                                        color = if (isMine) Color(0x26000000) else Color(0xFF18181B),
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable(enabled = canOpen) { onOpenMediaMessage(msg) }
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Icon(
                                                                imageVector = if (canOpen) Icons.Default.Timer else Icons.Default.VisibilityOff,
                                                                contentDescription = cardLabel,
                                                                tint = if (isMine) Color.Black else if (canOpen) DeckKnobYellow else Color(0xFF71717A),
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Column {
                                                                Text(
                                                                    text = cardLabel,
                                                                    color = if (isMine) Color.Black else Color.White,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    fontSize = 13.sp
                                                                )
                                                                if (expirySub != null) {
                                                                    Text(
                                                                        text = expirySub,
                                                                        color = if (isMine) Color(0x99000000) else Color(0xFFA1A1AA),
                                                                        fontSize = 11.sp
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                } else if (msg.isMediaMessage && !(msg.thumbnailUrl ?: msg.mediaUrl).isNullOrBlank()) {
                                                    val previewUrl = msg.thumbnailUrl?.takeIf { it.isNotBlank() } ?: msg.mediaUrl.orEmpty()
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 130.dp, max = 210.dp)
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(Color.Black)
                                                            .clickable { onOpenMediaMessage(msg) }
                                                    ) {
                                                        AsyncImage(
                                                            model = previewUrl,
                                                            contentDescription = msg.messageType,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxWidth().height(180.dp)
                                                        )
                                                        if (msg.messageType == "video") {
                                                            Box(
                                                                modifier = Modifier
                                                                    .align(Alignment.Center)
                                                                    .size(44.dp)
                                                                    .clip(CircleShape)
                                                                    .background(Color.Black.copy(alpha = 0.65f)),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Icon(
                                                                    Icons.Default.PlayArrow,
                                                                    contentDescription = "Play video",
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(28.dp)
                                                                )
                                                            }
                                                            val dur = MediaExpiryHelper.formatDuration(msg.durationMs)
                                                            if (dur.isNotEmpty()) {
                                                                Surface(
                                                                    color = Color.Black.copy(alpha = 0.72f),
                                                                    shape = RoundedCornerShape(6.dp),
                                                                    modifier = Modifier
                                                                        .align(Alignment.BottomEnd)
                                                                        .padding(6.dp)
                                                                ) {
                                                                    Text(
                                                                        text = dur,
                                                                        color = Color.White,
                                                                        fontSize = 10.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        } else if (msg.messageType == "gif") {
                                                            Surface(
                                                                color = Color.Black.copy(alpha = 0.72f),
                                                                shape = RoundedCornerShape(6.dp),
                                                                modifier = Modifier
                                                                    .align(Alignment.TopStart)
                                                                    .padding(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = "GIF",
                                                                    color = DeckKnobYellow,
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                val displayBody = when {
                                                    msg.caption.isNotBlank() -> msg.caption
                                                    !msg.isMediaMessage -> msg.text
                                                    msg.text.isNotBlank() &&
                                                        msg.text != MediaExpiryHelper.previewTextForMessageType(msg.messageType, msg.expiryMode, msg.caption) -> msg.text
                                                    else -> ""
                                                }
                                                if (displayBody.isNotBlank()) {
                                                    if (msg.isMediaMessage) {
                                                        Spacer(modifier = Modifier.height(6.dp))
                                                    }
                                                    Text(
                                                        text = displayBody,
                                                        color = if (isMine) Color.Black else Color.White,
                                                        fontSize = 14.sp
                                                    )
                                                }

                                                if (msg.createdAt != null) {
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = timeFormat.format(msg.createdAt.toDate()),
                                                        color = if (isMine) Color(0x99000000) else Color(0xFF71717A),
                                                        fontSize = 10.sp,
                                                        modifier = Modifier.align(Alignment.End)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Message Composer anchored immediately above keyboard / navigation bar
            Surface(
                color = Color(0xFF18181B),
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.exclude(WindowInsets.ime)
                    )
            ) {
                Column {
                    if (errorMessage != null) {
                        Text(
                            text = errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    AnimatedVisibility(visible = showAttachMenu) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ComposerAttachChip(
                                icon = Icons.Default.Image,
                                label = "Photos",
                                onClick = {
                                    showAttachMenu = false
                                    onAddPhotosClick()
                                }
                            )
                            ComposerAttachChip(
                                icon = Icons.Default.Videocam,
                                label = "Video",
                                onClick = {
                                    showAttachMenu = false
                                    onAddVideoClick()
                                }
                            )
                            ComposerAttachChip(
                                icon = Icons.Default.CameraAlt,
                                label = "Camera",
                                onClick = {
                                    showAttachMenu = false
                                    onCameraClick()
                                }
                            )
                            ComposerAttachChip(
                                icon = Icons.Default.GifBox,
                                label = "GIF",
                                onClick = {
                                    showAttachMenu = false
                                    onOpenGifPicker()
                                }
                            )
                        }
                    }

                    if (pendingAttachments.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${pendingAttachments.size} attachment(s) ready",
                                    color = Color(0xFFA1A1AA),
                                    fontSize = 12.sp
                                )
                                TextButton(
                                    onClick = if (isUploadingMedia) onCancelUpload else onClearPendingMedia,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (isUploadingMedia) "Cancel upload" else "Clear all",
                                        color = DeckKnobYellow,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(pendingAttachments, key = { it.id }) { item ->
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF27272A))
                                            .border(
                                                1.dp,
                                                if (item.state == MediaUploadState.FAILED) MaterialTheme.colorScheme.error else Color(0xFF3F3F46),
                                                RoundedCornerShape(10.dp)
                                            )
                                    ) {
                                        AsyncImage(
                                            model = item.uri,
                                            contentDescription = if (item.isVideo) "Pending video" else "Pending image",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (item.isVideo) {
                                            Icon(
                                                Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(22.dp)
                                                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                            )
                                        }
                                        if (item.state == MediaUploadState.UPLOADING) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.6f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${item.progress}%",
                                                    color = DeckKnobYellow,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        } else if (item.state == MediaUploadState.FAILED) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.65f))
                                                    .clickable { onRetryUpload() },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                    Icon(
                                                        Icons.Default.Refresh,
                                                        contentDescription = "Retry upload",
                                                        tint = DeckKnobYellow,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = "Retry",
                                                        color = Color.White,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        if (!isUploadingMedia) {
                                            IconButton(
                                                onClick = { onRemovePendingMedia(item.id) },
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(22.dp)
                                                    .padding(2.dp)
                                                    .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Remove attachment",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                item {
                                    Icon(
                                        Icons.Default.Timer,
                                        contentDescription = "Expiry",
                                        tint = if (selectedExpiryOption == ExpiryOption.NONE) Color(0xFFA1A1AA) else DeckKnobYellow,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                items(ExpiryOption.entries) { option ->
                                    val isOptionEnabled = !option.requiresTrustedBackend || BuildConfig.ENABLE_PRIVATE_DISAPPEARING_MEDIA
                                    val selected = option == selectedExpiryOption && isOptionEnabled
                                    FilterChip(
                                        selected = selected,
                                        enabled = isOptionEnabled && !isUploadingMedia,
                                        onClick = { if (isOptionEnabled && !isUploadingMedia) onSelectExpiryOption(option) },
                                        label = {
                                            Text(
                                                text = if (isOptionEnabled) option.label else "${option.label} (Unavailable)",
                                                fontSize = 11.sp
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DeckKnobYellow,
                                            selectedLabelColor = Color.Black,
                                            containerColor = Color(0xFF27272A),
                                            labelColor = Color.White,
                                            disabledContainerColor = Color(0xFF1F1F23),
                                            disabledLabelColor = Color(0xFF71717A)
                                        )
                                    )
                                }
                            }

                            if (!BuildConfig.ENABLE_PRIVATE_DISAPPEARING_MEDIA) {
                                Text(
                                    text = "View Once & After Open are disabled on Spark Free (requires Blaze private-media backend). Normal & After Send sharing remain active.",
                                    color = Color(0xFFA1A1AA),
                                    fontSize = 10.sp,
                                    lineHeight = 13.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            } else if (selectedExpiryOption != ExpiryOption.NONE) {
                                Text(
                                    text = "Disappearing mode hides media in-app after expiry. OS screenshots and external cameras cannot be blocked.",
                                    color = Color(0xFFA1A1AA),
                                    fontSize = 10.sp,
                                    lineHeight = 13.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { showAttachMenu = !showAttachMenu },
                            enabled = !isUploadingMedia,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (showAttachMenu) DeckKnobYellow else Color(0xFF27272A))
                        ) {
                            Icon(
                                imageVector = if (showAttachMenu) Icons.Default.Close else Icons.Default.Add,
                                contentDescription = "Attachments",
                                tint = if (showAttachMenu) Color.Black else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        IconButton(
                            onClick = {
                                showAttachMenu = false
                                onOpenGifPicker()
                            },
                            enabled = !isUploadingMedia,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF27272A))
                        ) {
                            Icon(
                                imageVector = Icons.Default.GifBox,
                                contentDescription = "GIF",
                                tint = DeckKnobYellow,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        OutlinedTextField(
                            value = messageInput,
                            onValueChange = onMessageInputChange,
                            placeholder = {
                                Text(
                                    text = if (pendingAttachments.isNotEmpty()) "Add a caption..." else "Message in group...",
                                    color = Color(0xFF71717A),
                                    fontSize = 14.sp
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp, max = 120.dp),
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color(0xFF27272A),
                                unfocusedContainerColor = Color(0xFF27272A),
                                focusedBorderColor = Color(0xFF3F3F46),
                                unfocusedBorderColor = Color.Transparent,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            maxLines = 4
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        val canSend = (messageInput.isNotBlank() || pendingAttachments.isNotEmpty()) && !isSending && !isUploadingMedia
                        IconButton(
                            onClick = {
                                showAttachMenu = false
                                onSendMessage()
                            },
                            enabled = canSend,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (canSend) DeckKnobYellow else Color(0xFF27272A))
                        ) {
                            if (isSending || isUploadingMedia) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.Black,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send",
                                    tint = if (canSend) Color.Black else Color.Gray,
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

@Composable
private fun ComposerAttachChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = Color(0xFF27272A),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = label, tint = DeckKnobYellow, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}
