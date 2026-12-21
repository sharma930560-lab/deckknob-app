package com.deckknob.app.ui.chat

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.repository.ChatRepository
import com.deckknob.app.data.repository.GifItem
import com.deckknob.app.data.repository.GifRepository
import com.deckknob.app.data.repository.StorageRepository
import com.deckknob.app.util.DeckKnobLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.Call
import java.util.UUID
import javax.inject.Inject

enum class MediaUploadState { IDLE, UPLOADING, FAILED }

data class PendingMediaAttachment(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val isVideo: Boolean,
    val progress: Int = 0,
    val state: MediaUploadState = MediaUploadState.IDLE,
    val errorMessage: String? = null
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val storageRepository: StorageRepository,
    private val gifRepository: GifRepository
) : ViewModel() {

    var recipientUser by mutableStateOf<UserDto?>(null)
        private set

    var currentChat by mutableStateOf<ChatDto?>(null)
        private set

    var currentChatId by mutableStateOf<String?>(null)
        private set

    var messageInput by mutableStateOf("")

    var isSending by mutableStateOf(false)
        private set

    var isLoading by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)

    private val _messages = MutableStateFlow<List<ChatMessageDto>>(emptyList())
    val messages: StateFlow<List<ChatMessageDto>> = _messages.asStateFlow()

    private val _userChats = MutableStateFlow<List<ChatDto>>(emptyList())
    val userChats: StateFlow<List<ChatDto>> = _userChats.asStateFlow()

    val participantProfiles: StateFlow<Map<String, UserDto>> = chatRepository.profileCache

    // Media Attachment & Expiry Composer State
    var pendingAttachments by mutableStateOf<List<PendingMediaAttachment>>(emptyList())
        private set
    var selectedExpiryOption by mutableStateOf(ExpiryOption.NONE)
    var isUploadingMedia by mutableStateOf(false)
        private set
    private var activeUploadCall: Call? = null
    private var uploadJob: Job? = null

    // GIF Picker State
    var showGifPicker by mutableStateOf(false)
    var gifQuery by mutableStateOf("")
    var gifResults by mutableStateOf<List<GifItem>>(emptyList())
        private set
    var isLoadingGifs by mutableStateOf(false)
        private set
    var gifErrorMessage by mutableStateOf<String?>(null)
        private set
    private var gifSearchJob: Job? = null

    private var chatObserverJob: Job? = null
    private var messagesObserverJob: Job? = null
    private var userChatsJob: Job? = null

    val currentUserId: String?
        get() = chatRepository.currentUserId

    fun sanitizeError(e: Throwable?): String {
        val msg = e?.message.orEmpty()
        return when {
            msg.contains("PERMISSION_DENIED", ignoreCase = true) || msg.contains("insufficient permissions", ignoreCase = true) ->
                "Access restricted. You do not have permission to view or participate in this conversation."
            msg.contains("UNAVAILABLE", ignoreCase = true) || msg.contains("network", ignoreCase = true) ->
                "Connection failed. Please check your internet connection."
            msg.contains("NOT_FOUND", ignoreCase = true) ->
                "Conversation not found."
            else -> e?.localizedMessage ?: "An unexpected error occurred"
        }
    }

    fun initializeChat(targetUid: String) {
        if (targetUid.isBlank()) return
        chatObserverJob?.cancel()
        messagesObserverJob?.cancel()
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                recipientUser = chatRepository.getOtherUser(targetUid)
                val result = chatRepository.getOrCreateChat(targetUid)
                result.onSuccess { chatId ->
                    currentChatId = chatId
                    chatObserverJob = launch {
                        chatRepository.observeChat(chatId).collectLatest { chat ->
                            currentChat = chat
                            val myUid = currentUserId
                            if (chat != null && myUid != null && !chat.readBy.contains(myUid)) {
                                chatRepository.markChatAsRead(chatId)
                            }
                        }
                    }
                    messagesObserverJob = launch {
                        chatRepository.observeMessages(chatId).collectLatest { msgs ->
                            _messages.value = msgs
                            val myUid = currentUserId
                            val latest = msgs.lastOrNull()
                            if (myUid != null && latest != null && latest.senderId != myUid) {
                                chatRepository.markChatAsRead(chatId)
                            }
                        }
                    }
                }.onFailure { err ->
                    DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "initializeChat failure: ${err.message}", err)
                    errorMessage = sanitizeError(err)
                }
            } catch (e: Exception) {
                DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "initializeChat exception: ${e.message}", e)
                errorMessage = sanitizeError(e)
            } finally {
                isLoading = false
            }
        }
    }

    fun initializeGroupChat(groupId: String) {
        if (groupId.isBlank()) return
        chatObserverJob?.cancel()
        messagesObserverJob?.cancel()
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                currentChatId = groupId
                val detailsResult = chatRepository.getChatDetails(groupId)
                detailsResult.onSuccess { chat ->
                    currentChat = chat
                    chatRepository.resolveParticipantProfiles(chat.participants)
                    val myUid = currentUserId
                    if (myUid != null && !chat.readBy.contains(myUid)) {
                        chatRepository.markChatAsRead(groupId)
                    }
                }.onFailure { err ->
                    errorMessage = sanitizeError(err)
                }

                chatObserverJob = launch {
                    chatRepository.observeChat(groupId).collectLatest { chat ->
                        if (chat != null) {
                            currentChat = chat
                            chatRepository.resolveParticipantProfiles(chat.participants)
                            val myUid = currentUserId
                            if (myUid != null && !chat.readBy.contains(myUid)) {
                                chatRepository.markChatAsRead(groupId)
                            }
                        }
                    }
                }
                messagesObserverJob = launch {
                    chatRepository.observeMessages(groupId).collectLatest { msgs ->
                        _messages.value = msgs
                        val senderUids = msgs.map { it.senderId }.filter { it.isNotBlank() }.distinct()
                        if (senderUids.isNotEmpty()) {
                            chatRepository.resolveParticipantProfiles(senderUids)
                        }
                        val myUid = currentUserId
                        val latest = msgs.lastOrNull()
                        if (myUid != null && latest != null && latest.senderId != myUid) {
                            chatRepository.markChatAsRead(groupId)
                        }
                    }
                }
            } catch (e: Exception) {
                DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "initializeGroupChat exception: ${e.message}", e)
                errorMessage = sanitizeError(e)
            } finally {
                isLoading = false
            }
        }
    }

    fun sendMessage() {
        val chatId = currentChatId ?: return
        val text = messageInput.trim()
        if (text.isEmpty() || isSending) return

        viewModelScope.launch {
            isSending = true
            errorMessage = null
            val result = chatRepository.sendMessage(chatId, text)
            result.onSuccess {
                messageInput = ""
            }.onFailure { err ->
                DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "sendMessage failure: ${err.message}", err)
                errorMessage = sanitizeError(err)
            }
            isSending = false
        }
    }

    fun loadUserChats() {
        userChatsJob?.cancel()
        userChatsJob = viewModelScope.launch {
            val myUid = currentUserId ?: return@launch
            chatRepository.observeUserChats().collectLatest { chats ->
                // Batch-resolve all direct recipients + group last senders + up to 2 other group members for avatar collage
                val uidsToResolve = chats.flatMap { chat ->
                    if (!chat.isGroup) {
                        listOfNotNull(chat.participants.firstOrNull { it != myUid })
                    } else {
                        val previewMembers = chat.participants.filter { it != myUid }.take(2)
                        listOfNotNull(chat.lastSenderId) + previewMembers
                    }
                }.distinct()

                val profiles = chatRepository.resolveParticipantProfiles(uidsToResolve)

                val enrichedChats = chats.map { chat ->
                    if (!chat.isGroup) {
                        val otherUid = chat.participants.firstOrNull { it != myUid }
                        val user = if (otherUid != null) profiles[otherUid] ?: chatRepository.getOtherUser(otherUid) else null
                        chat.copy(otherUser = user)
                    } else {
                        val senderProfile = chat.lastSenderId?.let { profiles[it] }
                        val senderName = if (chat.lastSenderId == myUid) {
                            "You"
                        } else {
                            senderProfile?.let { resolveSenderDisplayName(it, null) }
                        }
                        val avatars = chat.participants
                            .filter { it != myUid }
                            .mapNotNull { uid -> profiles[uid]?.profilePic?.trim()?.ifBlank { null } }
                            .take(2)
                        chat.copy(
                            lastSenderName = senderName,
                            memberAvatars = avatars
                        )
                    }
                }
                _userChats.value = enrichedChats
            }
        }
    }

    fun addSelectedMedia(uris: List<Uri>, isVideo: Boolean) {
        if (uris.isEmpty()) return
        val newItems = uris.map { uri -> PendingMediaAttachment(uri = uri, isVideo = isVideo) }
        pendingAttachments = pendingAttachments + newItems
    }

    fun removePendingMedia(id: String) {
        pendingAttachments = pendingAttachments.filterNot { it.id == id }
    }

    fun clearPendingMedia() {
        cancelCurrentUpload()
        pendingAttachments = emptyList()
        selectedExpiryOption = ExpiryOption.NONE
    }

    fun cancelCurrentUpload() {
        runCatching { activeUploadCall?.cancel() }
        activeUploadCall = null
        uploadJob?.cancel()
        uploadJob = null
        isUploadingMedia = false
        pendingAttachments = pendingAttachments.map {
            if (it.state == MediaUploadState.UPLOADING) {
                it.copy(state = MediaUploadState.IDLE, progress = 0)
            } else it
        }
    }

    fun sendMediaOrText() {
        if (pendingAttachments.isNotEmpty()) {
            uploadAndSendPendingMedia()
        } else {
            sendMessage()
        }
    }

    fun uploadAndSendPendingMedia() {
        val groupId = currentChatId ?: return
        if (pendingAttachments.isEmpty() || isUploadingMedia) return

        val caption = messageInput.trim()
        val expiry = selectedExpiryOption

        uploadJob = viewModelScope.launch {
            isUploadingMedia = true
            errorMessage = null

            val snapshot = pendingAttachments
            var allSucceeded = true
            for (item in snapshot) {
                pendingAttachments = pendingAttachments.map {
                    if (it.id == item.id) it.copy(state = MediaUploadState.UPLOADING, progress = 5, errorMessage = null) else it
                }

                val uploadRes = storageRepository.uploadGroupMediaWithProgress(
                    uri = item.uri,
                    groupId = groupId,
                    isVideo = item.isVideo,
                    onProgress = { pct ->
                        pendingAttachments = pendingAttachments.map {
                            if (it.id == item.id) it.copy(progress = pct) else it
                        }
                    },
                    onCallCreated = { call -> activeUploadCall = call }
                )

                if (uploadRes.isSuccess) {
                    val uploaded = uploadRes.getOrThrow()
                    val msgType = if (item.isVideo) "video" else "image"
                    val sendRes = chatRepository.sendGroupMediaMessage(
                        groupId = groupId,
                        messageType = msgType,
                        mediaUrl = uploaded.mediaUrl,
                        thumbnailUrl = uploaded.thumbnailUrl,
                        storagePath = uploaded.storagePath,
                        mimeType = uploaded.mimeType,
                        fileSizeBytes = uploaded.fileSizeBytes,
                        width = uploaded.width,
                        height = uploaded.height,
                        durationMs = uploaded.durationMs,
                        caption = if (item == snapshot.last()) caption else "",
                        expiryOption = expiry
                    )
                    if (sendRes.isSuccess) {
                        pendingAttachments = pendingAttachments.filterNot { it.id == item.id }
                    } else {
                        allSucceeded = false
                        val msg = sendRes.exceptionOrNull()?.localizedMessage ?: "Send failed"
                        pendingAttachments = pendingAttachments.map {
                            if (it.id == item.id) it.copy(state = MediaUploadState.FAILED, errorMessage = msg) else it
                        }
                    }
                } else {
                    allSucceeded = false
                    val msg = uploadRes.exceptionOrNull()?.localizedMessage ?: "Upload failed"
                    pendingAttachments = pendingAttachments.map {
                        if (it.id == item.id) it.copy(state = MediaUploadState.FAILED, errorMessage = msg) else it
                    }
                    errorMessage = msg
                }
            }

            if (allSucceeded) {
                messageInput = ""
                selectedExpiryOption = ExpiryOption.NONE
            }
            activeUploadCall = null
            isUploadingMedia = false
        }
    }

    fun openGifPicker() {
        showGifPicker = true
        if (gifResults.isEmpty()) {
            viewModelScope.launch { loadGifs(gifQuery) }
        }
    }

    fun onGifQueryChanged(query: String) {
        gifQuery = query
        gifSearchJob?.cancel()
        gifSearchJob = viewModelScope.launch {
            delay(300)
            loadGifs(query)
        }
    }

    private suspend fun loadGifs(query: String) {
        isLoadingGifs = true
        gifErrorMessage = null
        val res = if (query.isBlank()) gifRepository.getTrending() else gifRepository.search(query)
        res.onSuccess { items ->
            gifResults = items
        }.onFailure { err ->
            gifResults = emptyList()
            gifErrorMessage = err.localizedMessage ?: "Unable to load GIFs"
        }
        isLoadingGifs = false
    }

    fun sendGifMessage(gif: GifItem) {
        val groupId = currentChatId ?: return
        val caption = messageInput.trim()
        val expiry = selectedExpiryOption
        viewModelScope.launch {
            isSending = true
            val res = chatRepository.sendGroupMediaMessage(
                groupId = groupId,
                messageType = "gif",
                mediaUrl = gif.fullUrl,
                thumbnailUrl = gif.previewUrl,
                mimeType = "image/gif",
                width = gif.width,
                height = gif.height,
                caption = caption,
                expiryOption = expiry,
                includeMediaDoc = currentChat?.isGroup == true
            )
            res.onSuccess {
                messageInput = ""
                selectedExpiryOption = ExpiryOption.NONE
            }.onFailure { err ->
                errorMessage = sanitizeError(err)
            }
            isSending = false
        }
    }

    /** Uploads a GIF / rich image pasted from Google Keyboard (Gboard) and sends it in the active chat. */
    fun sendImeGif(uri: Uri) {
        val chatId = currentChatId ?: return
        if (isUploadingMedia || isSending) return
        val caption = messageInput.trim()
        val expiry = selectedExpiryOption
        viewModelScope.launch {
            isUploadingMedia = true
            isSending = true
            errorMessage = null
            try {
                val uploadRes = storageRepository.uploadGroupMediaWithProgress(
                    uri = uri,
                    groupId = chatId,
                    isVideo = false,
                    onProgress = {},
                    onCallCreated = { call -> activeUploadCall = call }
                )
                uploadRes.onSuccess { uploaded ->
                    val sendRes = chatRepository.sendGroupMediaMessage(
                        groupId = chatId,
                        messageType = "gif",
                        mediaUrl = uploaded.mediaUrl,
                        thumbnailUrl = uploaded.thumbnailUrl.ifBlank { uploaded.mediaUrl },
                        storagePath = uploaded.storagePath,
                        mimeType = uploaded.mimeType.ifBlank { "image/gif" },
                        fileSizeBytes = uploaded.fileSizeBytes,
                        width = uploaded.width,
                        height = uploaded.height,
                        durationMs = uploaded.durationMs,
                        caption = caption,
                        expiryOption = expiry,
                        includeMediaDoc = currentChat?.isGroup == true
                    )
                    sendRes.onSuccess {
                        messageInput = ""
                        selectedExpiryOption = ExpiryOption.NONE
                    }.onFailure { err ->
                        errorMessage = sanitizeError(err)
                    }
                }.onFailure { err ->
                    errorMessage = err.localizedMessage ?: "Failed to upload GIF"
                }
            } finally {
                activeUploadCall = null
                isUploadingMedia = false
                isSending = false
            }
        }
    }

    fun openDisappearingMedia(message: ChatMessageDto, onOpened: (String) -> Unit) {
        val groupId = currentChatId ?: return
        if (!message.isDisappearing) {
            if (message.mediaUrl.isNotBlank()) onOpened(message.mediaUrl)
            return
        }
        viewModelScope.launch {
            val res = chatRepository.openDisappearingMedia(groupId, message.id, message.mediaId)
            res.onSuccess { url ->
                onOpened(url)
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Media is no longer available"
            }
        }
    }
}
