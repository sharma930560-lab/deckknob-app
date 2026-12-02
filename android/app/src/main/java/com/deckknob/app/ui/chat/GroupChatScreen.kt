package com.deckknob.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import java.text.SimpleDateFormat
import java.util.*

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
        onSendMessage = { viewModel.sendMessage() },
        onBack = onBack,
        onOpenGroupDetails = onOpenGroupDetails,
        onOpenUserProfile = onOpenUserProfile
    )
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
    onOpenUserProfile: ((String) -> Unit)? = null
) {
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
                                                Text(
                                                    text = msg.text,
                                                    color = if (isMine) Color.Black else Color.White,
                                                    fontSize = 14.sp
                                                )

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

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = messageInput,
                            onValueChange = onMessageInputChange,
                            placeholder = {
                                Text("Message in group...", color = Color(0xFF71717A), fontSize = 14.sp)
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

                        IconButton(
                            onClick = onSendMessage,
                            enabled = messageInput.isNotBlank() && !isSending,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (messageInput.isNotBlank() && !isSending) Color(0xFFDFE104) else Color(0xFF27272A)
                                )
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.Black,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send",
                                    tint = if (messageInput.isNotBlank()) Color.Black else Color.Gray,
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
