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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.ui.theme.DeckKnobYellow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddGroupMembersSheet(
    query: String,
    onQueryChange: (String) -> Unit,
    searchResults: List<UserDto>,
    selectedCandidates: List<UserDto>,
    existingMemberUids: Set<String>,
    isSearching: Boolean,
    isAdding: Boolean,
    onToggleCandidate: (UserDto) -> Unit,
    onSelectAllVisible: () -> Unit,
    onRemoveCandidate: (String) -> Unit,
    onConfirmAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    val eligibleResults = searchResults.filterNot { existingMemberUids.contains(it.uid) }
    val alreadyInGroup = searchResults.filter { existingMemberUids.contains(it.uid) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101014),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 640.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Add Members",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "${selectedCandidates.size} selected",
                        color = DeckKnobYellow,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (eligibleResults.isNotEmpty()) {
                    TextButton(onClick = onSelectAllVisible) {
                        Text("Select all", color = DeckKnobYellow, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search by name or @username", color = Color.Gray, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.Gray) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.Gray)
                        }
                    }
                },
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

            if (selectedCandidates.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(selectedCandidates, key = { it.uid }) { user ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = DeckKnobYellow.copy(alpha = 0.16f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, DeckKnobYellow.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .clickable { onRemoveCandidate(user.uid) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = user.name.ifBlank { user.username },
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove",
                                    tint = DeckKnobYellow,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isSearching) {
                    CircularProgressIndicator(
                        color = DeckKnobYellow,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else if (query.trim().length < 2) {
                    Text(
                        text = "Type at least 2 characters to search users",
                        color = Color.Gray,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else if (searchResults.isEmpty()) {
                    Text(
                        text = "No users found matching \"$query\"",
                        color = Color.Gray,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(eligibleResults, key = { it.uid }) { user ->
                            val isSelected = selectedCandidates.any { it.uid == user.uid }
                            CandidateRow(
                                user = user,
                                isSelected = isSelected,
                                isAlreadyMember = false,
                                onClick = { onToggleCandidate(user) }
                            )
                        }
                        if (alreadyInGroup.isNotEmpty()) {
                            item {
                                Text(
                                    text = "ALREADY IN GROUP",
                                    color = Color.Gray,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                            items(alreadyInGroup, key = { "existing_${it.uid}" }) { user ->
                                CandidateRow(
                                    user = user,
                                    isSelected = true,
                                    isAlreadyMember = true,
                                    onClick = {}
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onConfirmAdd,
                enabled = selectedCandidates.isNotEmpty() && !isAdding,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DeckKnobYellow,
                    contentColor = Color.Black
                )
            ) {
                if (isAdding) {
                    CircularProgressIndicator(
                        color = Color.Black,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (selectedCandidates.isEmpty()) "Select people to add" else "Add ${selectedCandidates.size} Member(s)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CandidateRow(
    user: UserDto,
    isSelected: Boolean,
    isAlreadyMember: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isAlreadyMember, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color(0xFF27272A)),
            contentAlignment = Alignment.Center
        ) {
            if (!user.profilePic.isNullOrBlank()) {
                AsyncImage(
                    model = user.profilePic,
                    contentDescription = user.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.Person, contentDescription = null, tint = Color.Gray)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = user.name.ifBlank { user.username },
                color = if (isAlreadyMember) Color.Gray else Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "@${user.username}",
                color = Color.Gray,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isAlreadyMember) {
            Text("Member", color = Color.Gray, fontSize = 12.sp)
        } else {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) DeckKnobYellow else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = if (isSelected) DeckKnobYellow else Color.Gray,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.Black,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
