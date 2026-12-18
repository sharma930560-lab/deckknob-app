package com.deckknob.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deckknob.app.data.model.BatchAddMembersResult
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.GroupMediaDto
import com.deckknob.app.data.model.GroupMemberDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.repository.ChatRepository
import com.deckknob.app.data.repository.SocialRepository
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.firestore.DocumentSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GroupDetailsViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val socialRepository: SocialRepository
) : ViewModel() {

    var currentGroup by mutableStateOf<ChatDto?>(null)
        private set

    var members by mutableStateOf<List<UserDto>>(emptyList())
        private set

    var memberRecords by mutableStateOf<List<GroupMemberDto>>(emptyList())
        private set

    var memberSearchQuery by mutableStateOf("")
    var hasMoreMembers by mutableStateOf(false)
        private set
    var isLoadingMoreMembers by mutableStateOf(false)
        private set
    private var lastMemberDoc: DocumentSnapshot? = null

    var isLoading by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
    var statusMessage by mutableStateOf<String?>(null)

    var hasLeftGroup by mutableStateOf(false)
        private set

    // Multi-select Add Members Sheet
    var showAddMembersSheet by mutableStateOf(false)
    var addMemberQuery by mutableStateOf("")
    private val _addMemberResults = MutableStateFlow<List<UserDto>>(emptyList())
    val addMemberResults: StateFlow<List<UserDto>> = _addMemberResults.asStateFlow()
    private val _selectedCandidates = MutableStateFlow<List<UserDto>>(emptyList())
    val selectedCandidates: StateFlow<List<UserDto>> = _selectedCandidates.asStateFlow()
    var isSearchingMembers by mutableStateOf(false)
        private set
    var isAddingMembers by mutableStateOf(false)
        private set
    var addMembersFeedback by mutableStateOf<BatchAddMembersResult?>(null)

    // Group Media Gallery (Stage 5)
    var selectedTab by mutableStateOf(0) // 0 = Members, 1 = Media
    var mediaFilter by mutableStateOf("all") // "all", "image", "video", "gif", "expiring"
    var mediaItems by mutableStateOf<List<GroupMediaDto>>(emptyList())
        private set
    var isLoadingMedia by mutableStateOf(false)
        private set
    var hasMoreMedia by mutableStateOf(false)
        private set
    private var lastMediaDoc: DocumentSnapshot? = null

    private var searchJob: Job? = null

    val currentUserId: String?
        get() = chatRepository.currentUserId

    val isOwner: Boolean
        get() = currentGroup?.ownerId == currentUserId

    val isAdmin: Boolean
        get() = isOwner || (currentGroup?.adminIds?.contains(currentUserId) == true)

    fun initialize(groupId: String) {
        if (groupId.isBlank()) return
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                launch {
                    chatRepository.observeChat(groupId).collectLatest { chat ->
                        if (chat != null) {
                            currentGroup = chat
                            loadFirstMembersPage(groupId)
                        }
                    }
                }
                loadMediaGallery(reset = true)
            } catch (e: Exception) {
                DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "GroupDetails error: ${e.message}", e)
                errorMessage = e.localizedMessage
            } finally {
                isLoading = false
            }
        }
    }

    private suspend fun loadFirstMembersPage(groupId: String) {
        val pageRes = chatRepository.getGroupMembersPage(groupId, limit = 25, startAfter = null)
        pageRes.onSuccess { (items, lastDoc) ->
            memberRecords = items
            lastMemberDoc = lastDoc
            hasMoreMembers = items.size >= 25 && lastDoc != null
            members = items.map { m ->
                UserDto(
                    uid = m.uid,
                    name = m.displayName,
                    username = m.username,
                    profilePic = m.profilePic
                )
            }
        }
    }

    fun loadMoreMembers() {
        val groupId = currentGroup?.id ?: return
        val cursor = lastMemberDoc ?: return
        if (isLoadingMoreMembers || !hasMoreMembers) return

        viewModelScope.launch {
            isLoadingMoreMembers = true
            val res = chatRepository.getGroupMembersPage(groupId, limit = 25, startAfter = cursor)
            res.onSuccess { (items, lastDoc) ->
                val combined = (memberRecords + items).distinctBy { it.uid }
                memberRecords = combined
                lastMemberDoc = lastDoc
                hasMoreMembers = items.size >= 25 && lastDoc != null
                members = combined.map { m ->
                    UserDto(
                        uid = m.uid,
                        name = m.displayName,
                        username = m.username,
                        profilePic = m.profilePic
                    )
                }
            }
            isLoadingMoreMembers = false
        }
    }

    val filteredMemberRecords: List<GroupMemberDto>
        get() {
            val q = memberSearchQuery.trim().lowercase()
            if (q.isEmpty()) return memberRecords
            return memberRecords.filter {
                it.displayName.lowercase().contains(q) || it.username.lowercase().contains(q)
            }
        }

    fun loadMediaGallery(reset: Boolean = true) {
        val groupId = currentGroup?.id ?: return
        if (isLoadingMedia) return
        viewModelScope.launch {
            isLoadingMedia = true
            if (reset) {
                lastMediaDoc = null
            }
            val res = chatRepository.getGroupMediaPage(
                groupId = groupId,
                filterType = mediaFilter,
                limit = 24,
                startAfter = if (reset) null else lastMediaDoc
            )
            res.onSuccess { (items, lastDoc) ->
                mediaItems = if (reset) items else (mediaItems + items).distinctBy { it.id }
                lastMediaDoc = lastDoc
                hasMoreMedia = items.size >= 24 && lastDoc != null
            }
            isLoadingMedia = false
        }
    }

    fun selectMediaFilter(filter: String) {
        if (mediaFilter == filter) return
        mediaFilter = filter
        loadMediaGallery(reset = true)
    }

    suspend fun openGalleryMediaUrl(media: GroupMediaDto): Result<String> {
        val groupId = currentGroup?.id ?: return Result.failure(IllegalStateException("Group not loaded"))
        if (media.expiryMode == "none") return Result.success(media.mediaUrl)
        return chatRepository.openDisappearingMedia(groupId, media.messageId, media.id)
    }

    fun onSearchAddMembers(query: String) {
        addMemberQuery = query
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _addMemberResults.value = emptyList()
            isSearchingMembers = false
            return
        }

        searchJob = viewModelScope.launch {
            delay(300)
            isSearchingMembers = true
            val result = socialRepository.searchUsers(trimmed)
            result.onSuccess { users ->
                _addMemberResults.value = users
            }
            isSearchingMembers = false
        }
    }

    fun toggleCandidate(user: UserDto) {
        val existing = currentGroup?.participants.orEmpty().toSet()
        if (existing.contains(user.uid)) return
        val current = _selectedCandidates.value.toMutableList()
        val idx = current.indexOfFirst { it.uid == user.uid }
        if (idx >= 0) current.removeAt(idx) else current.add(user)
        _selectedCandidates.value = current
    }

    fun selectAllVisibleCandidates() {
        val existing = currentGroup?.participants.orEmpty().toSet()
        val eligible = _addMemberResults.value.filterNot { existing.contains(it.uid) }
        _selectedCandidates.value = (_selectedCandidates.value + eligible).distinctBy { it.uid }
    }

    fun removeCandidate(uid: String) {
        _selectedCandidates.value = _selectedCandidates.value.filterNot { it.uid == uid }
    }

    fun confirmBatchAddMembers() {
        val groupId = currentGroup?.id ?: return
        val uids = _selectedCandidates.value.map { it.uid }.distinct()
        if (uids.isEmpty() || isAddingMembers) return

        viewModelScope.launch {
            isAddingMembers = true
            errorMessage = null
            val res = chatRepository.addGroupMembersBatch(groupId, uids)
            res.onSuccess { summary ->
                addMembersFeedback = summary
                _selectedCandidates.value = emptyList()
                addMemberQuery = ""
                _addMemberResults.value = emptyList()
                statusMessage = buildString {
                    append("Added ${summary.addedCount} member(s)")
                    if (summary.blockedCount > 0) append(" • ${summary.blockedCount} blocked skipped")
                    if (summary.failedUids.isNotEmpty()) append(" • ${summary.failedUids.size} failed")
                }
                showAddMembersSheet = false
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to add members"
            }
            isAddingMembers = false
        }
    }

    fun addMemberToGroup(user: UserDto) {
        val groupId = currentGroup?.id ?: return
        viewModelScope.launch {
            errorMessage = null
            val result = chatRepository.addGroupMembers(groupId, listOf(user.uid))
            result.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to add member"
            }
            addMemberQuery = ""
            _addMemberResults.value = emptyList()
        }
    }

    fun removeMemberFromGroup(targetUid: String) {
        val groupId = currentGroup?.id ?: return
        viewModelScope.launch {
            errorMessage = null
            val result = chatRepository.removeGroupMember(groupId, targetUid)
            result.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to remove member"
            }
        }
    }

    fun leaveGroup() {
        val groupId = currentGroup?.id ?: return
        viewModelScope.launch {
            errorMessage = null
            val result = chatRepository.leaveGroup(groupId)
            result.onSuccess {
                hasLeftGroup = true
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to leave group"
            }
        }
    }

    fun transferOwnership(newOwnerUid: String) {
        val groupId = currentGroup?.id ?: return
        viewModelScope.launch {
            errorMessage = null
            val result = chatRepository.transferOwnership(groupId, newOwnerUid)
            result.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to transfer ownership"
            }
        }
    }

    fun updateGroupInfo(name: String, description: String?) {
        val groupId = currentGroup?.id ?: return
        viewModelScope.launch {
            errorMessage = null
            val result = chatRepository.updateGroupInfo(groupId, name, description)
            result.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to update group information"
            }
        }
    }
}
