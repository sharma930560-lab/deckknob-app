package com.deckknob.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.deckknob.app.data.model.NotificationDto
import com.deckknob.app.ui.theme.DeckKnobBlack
import com.deckknob.app.ui.theme.DeckKnobYellow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationHubSheet(
    notifications: List<NotificationDto>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onNotificationClick: ((NotificationDto) -> Unit)? = null,
    onAcceptFollowRequest: ((NotificationDto) -> Unit)? = null,
    onRejectFollowRequest: ((NotificationDto) -> Unit)? = null,
    onMarkAllRead: (() -> Unit)? = null
) {
    var selectedFilter by remember { mutableStateOf("all") }
    val filters = listOf(
        "all" to "All",
        "likes" to "Likes",
        "comments" to "Comments",
        "follows" to "Follows",
        "stories" to "Stories"
    )

    val followRequests = remember(notifications) {
        notifications.filter { it.displayType.lowercase() == "follow_request" }
    }

    val filtered = remember(notifications, selectedFilter) {
        notifications.filter { item ->
            val t = item.displayType.lowercase()
            if (t == "follow_request" && selectedFilter == "all") return@filter false
            when (selectedFilter) {
                "likes" -> t.contains("like") || t.contains("fire")
                "comments" -> t.contains("comment") || t.contains("reply") || t.contains("message")
                "follows" -> t.contains("follow")
                "stories" -> t.contains("story")
                else -> true
            }
        }
    }

    val unreadCount = remember(notifications) { notifications.count { !it.is_read } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E0E11),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.2f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 660.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LIVE ALERTS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        color = DeckKnobYellow
                    )
                    Text(
                        text = "Activity",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (unreadCount > 0 && onMarkAllRead != null) {
                        TextButton(onClick = onMarkAllRead) {
                            Text(
                                text = "Mark read",
                                color = DeckKnobYellow,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filters.forEach { (id, label) ->
                    val active = selectedFilter == id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (active) DeckKnobYellow else Color.White.copy(alpha = 0.06f))
                            .clickable { selectedFilter = id }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) DeckKnobBlack else Color.LightGray
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = DeckKnobYellow, modifier = Modifier.size(28.dp))
                }
            } else if (filtered.isEmpty() && followRequests.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.05f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsNone,
                                contentDescription = null,
                                tint = Color.Gray,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "YOU'RE ALL CAUGHT UP",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp,
                            color = Color.LightGray
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Likes, story reactions, replies, follows, and event updates appear here live.",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (selectedFilter == "all" && followRequests.isNotEmpty()) {
                        item {
                            Text(
                                text = "FOLLOW REQUESTS (${followRequests.size})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp,
                                color = DeckKnobYellow,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        items(followRequests, key = { "req_${it.id}" }) { req ->
                            NotificationRowCard(
                                item = req,
                                onClick = { onNotificationClick?.invoke(req) },
                                onAccept = onAcceptFollowRequest?.let { cb -> { cb(req) } },
                                onReject = onRejectFollowRequest?.let { cb -> { cb(req) } }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(6.dp)) }
                    }

                    items(filtered, key = { it.id }) { item ->
                        NotificationRowCard(
                            item = item,
                            onClick = { onNotificationClick?.invoke(item) },
                            onAccept = if (item.displayType.lowercase() == "follow_request") onAcceptFollowRequest?.let { cb -> { cb(item) } } else null,
                            onReject = if (item.displayType.lowercase() == "follow_request") onRejectFollowRequest?.let { cb -> { cb(item) } } else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRowCard(
    item: NotificationDto,
    onClick: () -> Unit,
    onAccept: (() -> Unit)? = null,
    onReject: (() -> Unit)? = null
) {
    val notifType = item.displayType.lowercase()
    val iconVector = when {
        notifType == "story_like" -> Icons.Default.Favorite
        notifType.contains("like") || notifType.contains("fire") -> Icons.Default.Whatshot
        notifType.contains("follow_accepted") -> Icons.Default.CheckCircle
        notifType.contains("follow") -> Icons.Default.PersonAdd
        notifType.contains("event") -> Icons.Default.DateRange
        notifType.contains("comment") || notifType.contains("reply") || notifType.contains("message") -> Icons.Default.ChatBubble
        else -> Icons.Default.Notifications
    }
    val badgeBg = when {
        notifType == "story_like" -> Color(0xFFF43F5E)
        notifType.contains("comment") || notifType.contains("reply") || notifType.contains("message") -> Color(0xFF0EA5E9)
        notifType.contains("follow_accepted") -> Color(0xFF10B981)
        else -> DeckKnobYellow
    }
    val badgeTint = if (badgeBg == DeckKnobYellow) DeckKnobBlack else Color.White

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (item.is_read) Color.White.copy(alpha = 0.02f) else DeckKnobYellow.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (item.is_read) Color.White.copy(alpha = 0.06f) else DeckKnobYellow.copy(alpha = 0.35f),
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(42.dp)) {
                if (item.fromAvatar.isNotBlank()) {
                    AsyncImage(
                        model = item.fromAvatar,
                        contentDescription = item.displaySender,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E1E26))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E1E26)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.displaySender.take(2).uppercase().ifBlank { "DK" },
                            color = DeckKnobYellow,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(badgeBg)
                        .border(1.5.dp, Color(0xFF0E0E11), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = badgeTint,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.message.ifBlank { "New activity on DECKKNOB." },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (item.displaySender.isNotBlank()) "From @${item.displaySender}" else "Live alert",
                    fontSize = 10.sp,
                    color = Color.Gray
                )
            }

            if (onAccept != null && onReject != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = onAccept,
                        colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = DeckKnobBlack),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("Confirm", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    OutlinedButton(
                        onClick = onReject,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("Delete", fontSize = 11.sp, color = Color.LightGray, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (!item.is_read) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(DeckKnobYellow)
                )
            }
        }
    }
}
