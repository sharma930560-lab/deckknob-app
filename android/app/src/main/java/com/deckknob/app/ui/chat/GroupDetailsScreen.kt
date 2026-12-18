package com.deckknob.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.deckknob.app.data.model.GroupMediaDto
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailsScreen(
    groupId: String,
    onBack: () -> Unit,
    onGroupExited: () -> Unit,
    onOpenUserProfile: ((String) -> Unit)? = null,
    viewModel: GroupDetailsViewModel = hiltViewModel()
) {
    LaunchedEffect(groupId) {
        viewModel.initialize(groupId)
    }

    LaunchedEffect(viewModel.hasLeftGroup) {
        if (viewModel.hasLeftGroup) {
            onGroupExited()
        }
    }

    val group = viewModel.currentGroup
    val members = viewModel.members
    val memberRecords = viewModel.filteredMemberRecords
    val addMemberResults by viewModel.addMemberResults.collectAsState()
    val selectedCandidates by viewModel.selectedCandidates.collectAsState()
    val scope = rememberCoroutineScope()

    var showLeaveDialog by remember { mutableStateOf(false) }
    var showEditInfoDialog by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf("") }
    var editDesc by remember { mutableStateOf("") }
    var viewerMedia by remember { mutableStateOf<Pair<GroupMediaDto, String>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "GROUP INFO",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        letterSpacing = 1.sp
                    )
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
                    if (viewModel.isAdmin) {
                        IconButton(onClick = {
                            editName = group?.name.orEmpty()
                            editDesc = group?.description.orEmpty()
                            showEditInfoDialog = true
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Group", tint = Color.White)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF09090B)
                )
            )
        },
        containerColor = Color(0xFF09090B)
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            item {
                if (viewModel.errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = viewModel.errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Group Hero Banner
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF27272A)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!group?.imageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = group?.imageUrl,
                                contentDescription = group?.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                Icons.Default.Groups,
                                contentDescription = null,
                                tint = Color(0xFFDFE104),
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = group?.name.orEmpty(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )

                    if (!group?.description.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = group?.description.orEmpty(),
                            color = Color.Gray,
                            fontSize = 13.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${group?.memberCount ?: members.size} members",
                        color = Color(0xFFDFE104),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (viewModel.statusMessage != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = viewModel.statusMessage.orEmpty(),
                            color = Color(0xFFDFE104),
                            fontSize = 12.sp
                        )
                    }
                    if (viewModel.errorMessage != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = viewModel.errorMessage.orEmpty(),
                            color = Color(0xFFEF4444),
                            fontSize = 12.sp
                        )
                    }
                }

                // Members / Media Tabs
                TabRow(
                    selectedTabIndex = viewModel.selectedTab,
                    containerColor = Color(0xFF09090B),
                    contentColor = Color(0xFFDFE104),
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[viewModel.selectedTab]),
                            color = Color(0xFFDFE104)
                        )
                    }
                ) {
                    Tab(
                        selected = viewModel.selectedTab == 0,
                        onClick = { viewModel.selectedTab = 0 },
                        text = { Text("Members", fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = viewModel.selectedTab == 1,
                        onClick = { viewModel.selectedTab = 1 },
                        text = { Text("Media", fontWeight = FontWeight.Bold) }
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            if (viewModel.selectedTab == 0) {
                if (viewModel.isAdmin) {
                    item {
                        Button(
                            onClick = { viewModel.showAddMembersSheet = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFDFE104),
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add People (Multi-Select)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                // Search within existing group members
                item {
                    OutlinedTextField(
                        value = viewModel.memberSearchQuery,
                        onValueChange = { viewModel.memberSearchQuery = it },
                        placeholder = { Text("Search group members...", color = Color(0xFF71717A), fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.Gray) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF18181B),
                            unfocusedContainerColor = Color(0xFF18181B),
                            focusedBorderColor = Color(0xFF3F3F46),
                            unfocusedBorderColor = Color(0xFF27272A),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "MEMBERS (${group?.memberCount ?: memberRecords.size})",
                        color = Color(0xFFA1A1AA),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                items(memberRecords, key = { it.uid }) { record ->
                    val isMemberOwner = record.uid == group?.ownerId || record.role == "owner"
                    val isMemberAdmin = group?.adminIds?.contains(record.uid) == true || record.role == "admin"
                    val isSelf = record.uid == viewModel.currentUserId
                    val addedByName = if (record.addedByUid.isNotBlank() && record.addedByUid != record.uid) {
                        viewModel.memberRecords.firstOrNull { it.uid == record.addedByUid }?.username?.let { "Added by @$it" }
                    } else null

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenUserProfile?.invoke(record.uid) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF27272A)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (record.profilePic.isNotBlank()) {
                                AsyncImage(
                                    model = record.profilePic,
                                    contentDescription = record.username,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(Icons.Default.Person, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(24.dp))
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = record.displayName.ifBlank { record.username } + if (isSelf) " (You)" else "",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isMemberOwner) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(color = Color(0xFFDFE104), shape = RoundedCornerShape(4.dp)) {
                                        Text(
                                            text = "OWNER",
                                            color = Color.Black,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 9.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (isMemberAdmin) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(color = Color(0xFF3F3F46), shape = RoundedCornerShape(4.dp)) {
                                        Text(
                                            text = "ADMIN",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = listOfNotNull("@${record.username}".takeIf { record.username.isNotBlank() }, addedByName).joinToString(" • "),
                                color = Color.Gray,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isSelf && !isMemberOwner && viewModel.isAdmin) {
                            IconButton(onClick = { viewModel.removeMemberFromGroup(record.uid) }) {
                                Icon(Icons.Default.PersonRemove, contentDescription = "Remove Member", tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                            }
                        }

                        if (!isSelf && viewModel.isOwner) {
                            IconButton(onClick = { viewModel.transferOwnership(record.uid) }) {
                                Icon(Icons.Default.Shield, contentDescription = "Make Owner", tint = Color(0xFFDFE104), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFF18181B), thickness = 0.5.dp)
                }

                if (viewModel.hasMoreMembers) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { viewModel.loadMoreMembers() }, enabled = !viewModel.isLoadingMoreMembers) {
                                Text(
                                    text = if (viewModel.isLoadingMoreMembers) "Loading..." else "Load more members",
                                    color = Color(0xFFDFE104),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                // Media Gallery Tab
                item {
                    val filters = listOf(
                        "all" to "All",
                        "image" to "Photos",
                        "video" to "Videos",
                        "gif" to "GIFs",
                        "expiring" to "Expiring"
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                    ) {
                        items(filters, key = { it.first }) { (key, label) ->
                            val selected = viewModel.mediaFilter == key
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.selectMediaFilter(key) },
                                label = { Text(label, fontWeight = FontWeight.SemiBold, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFFDFE104),
                                    selectedLabelColor = Color.Black,
                                    containerColor = Color(0xFF18181B),
                                    labelColor = Color.White
                                )
                            )
                        }
                    }
                }

                if (viewModel.isLoadingMedia && viewModel.mediaItems.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color(0xFFDFE104))
                        }
                    }
                } else if (viewModel.mediaItems.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No shared media in this category yet.",
                                color = Color.Gray,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    val rows = viewModel.mediaItems.chunked(3)
                    items(rows.size) { rowIdx ->
                        val rowItems = rows[rowIdx]
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                        ) {
                            for (media in rowItems) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF18181B))
                                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                                        .clickable {
                                            scope.launch {
                                                val res = viewModel.openGalleryMediaUrl(media)
                                                res.onSuccess { url ->
                                                    viewerMedia = media to url
                                                }.onFailure { err ->
                                                    viewModel.errorMessage = err.localizedMessage
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (media.expiryMode == "view_once" || media.expiryMode == "after_open") {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(Icons.Default.VisibilityOff, contentDescription = "Disappearing media", tint = Color(0xFFDFE104))
                                            Text(
                                                text = if (media.expiryMode == "view_once") "1x" else "Timed",
                                                color = Color(0xFFDFE104),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    } else {
                                        AsyncImage(
                                            model = media.thumbnailUrl.ifBlank { media.mediaUrl },
                                            contentDescription = media.caption,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (media.mediaType == "video") {
                                            Icon(
                                                Icons.Default.PlayCircleFilled,
                                                contentDescription = "Video",
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(30.dp)
                                            )
                                        } else if (media.mediaType == "gif") {
                                            Surface(
                                                color = Color.Black.copy(alpha = 0.7f),
                                                shape = RoundedCornerShape(4.dp),
                                                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                                            ) {
                                                Text("GIF", color = Color(0xFFDFE104), fontSize = 10.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    if (viewModel.hasMoreMedia) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                TextButton(onClick = { viewModel.loadMediaGallery(reset = false) }) {
                                    Text("Load more media", color = Color(0xFFDFE104), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Leave group button
            item {
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { showLeaveDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF27272A)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = "Leave Group",
                        tint = Color(0xFFEF4444)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Leave Group",
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("Leave Group?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (viewModel.isOwner)
                        "You are the group owner. You must transfer ownership to another member before leaving."
                    else
                        "Are you sure you want to leave ${group?.name}? You will no longer receive messages from this group.",
                    color = Color(0xFFA1A1AA)
                )
            },
            confirmButton = {
                if (!viewModel.isOwner) {
                    TextButton(onClick = {
                        showLeaveDialog = false
                        viewModel.leaveGroup()
                    }) {
                        Text("Leave", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text("Cancel", color = Color.White)
                }
            },
            containerColor = Color(0xFF18181B)
        )
    }

    if (showEditInfoDialog) {
        AlertDialog(
            onDismissRequest = { showEditInfoDialog = false },
            title = { Text("Edit Group Info", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Group Name", color = Color.Gray) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        label = { Text("Description", color = Color.Gray) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEditInfoDialog = false
                        viewModel.updateGroupInfo(editName, editDesc)
                    },
                    enabled = editName.isNotBlank()
                ) {
                    Text("Save", color = Color(0xFFDFE104), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditInfoDialog = false }) {
                    Text("Cancel", color = Color.White)
                }
            },
            containerColor = Color(0xFF18181B)
        )
    }

    if (viewModel.showAddMembersSheet) {
        AddGroupMembersSheet(
            query = viewModel.addMemberQuery,
            onQueryChange = { viewModel.onSearchAddMembers(it) },
            searchResults = addMemberResults,
            selectedCandidates = selectedCandidates,
            existingMemberUids = group?.participants.orEmpty().toSet(),
            isSearching = viewModel.isSearchingMembers,
            isAdding = viewModel.isAddingMembers,
            onToggleCandidate = { viewModel.toggleCandidate(it) },
            onSelectAllVisible = { viewModel.selectAllVisibleCandidates() },
            onRemoveCandidate = { viewModel.removeCandidate(it) },
            onConfirmAdd = { viewModel.confirmBatchAddMembers() },
            onDismiss = { viewModel.showAddMembersSheet = false }
        )
    }

    val activeViewer = viewerMedia
    if (activeViewer != null) {
        MediaViewerDialog(
            mediaUrl = activeViewer.second,
            mediaType = activeViewer.first.mediaType,
            caption = activeViewer.first.caption,
            allowDownload = activeViewer.first.expiryMode == "none",
            expiryNotice = if (activeViewer.first.expiryMode != "none") "Disappearing media. Screenshots may still capture content." else null,
            onDismiss = { viewerMedia = null }
        )
    }
}
