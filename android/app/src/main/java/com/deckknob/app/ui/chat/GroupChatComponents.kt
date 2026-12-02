package com.deckknob.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/**
 * Circular avatar with graceful fallback to a default DECKKNOB person icon
 * when the URL is null/blank or fails to load.
 */
@Composable
fun SafeCircleAvatar(
    imageUrl: String?,
    contentDescription: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color(0xFF27272A),
    iconTint: Color = Color(0xFFA1A1AA)
) {
    var loadFailed by remember(imageUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        if (!imageUrl.isNullOrBlank() && !loadFailed) {
            AsyncImage(
                model = imageUrl,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true }
            )
        } else {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

/**
 * Displays the group's custom image, or an overlapping two-member avatar collage
 * when member profile images are available, or the DECKKNOB group icon fallback.
 */
@Composable
fun GroupAvatarView(
    groupImageUrl: String?,
    memberAvatarUrls: List<String>,
    contentDescription: String?,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    var groupImageFailed by remember(groupImageUrl) { mutableStateOf(false) }
    val validMemberAvatars = remember(memberAvatarUrls) {
        memberAvatarUrls.filter { it.isNotBlank() }.distinct().take(2)
    }

    when {
        !groupImageUrl.isNullOrBlank() && !groupImageFailed -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFF27272A)),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = groupImageUrl,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onError = { groupImageFailed = true }
                )
            }
        }
        validMemberAvatars.size >= 2 -> {
            val miniSize = size * 0.66f
            Box(
                modifier = modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                SafeCircleAvatar(
                    imageUrl = validMemberAvatars[0],
                    contentDescription = contentDescription,
                    size = miniSize,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .border(1.5.dp, Color(0xFF09090B), CircleShape)
                )
                SafeCircleAvatar(
                    imageUrl = validMemberAvatars[1],
                    contentDescription = contentDescription,
                    size = miniSize,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (-1).dp, y = (-1).dp)
                        .border(1.5.dp, Color(0xFF09090B), CircleShape)
                )
            }
        }
        else -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color(0xFF27272A)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Groups,
                    contentDescription = contentDescription,
                    tint = Color(0xFFDFE104),
                    modifier = Modifier.size(size * 0.58f)
                )
            }
        }
    }
}
