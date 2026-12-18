package com.deckknob.app.ui.stories

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deckknob.app.data.model.MusicDto
import com.deckknob.app.data.model.StoryAudienceType
import com.deckknob.app.data.model.StoryDrawingPath
import com.deckknob.app.data.model.StoryDto
import com.deckknob.app.data.model.StoryHighlightDto
import com.deckknob.app.data.model.StoryInsightsSummary
import com.deckknob.app.data.model.StorySlideDraft
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryStickerResponse
import com.deckknob.app.data.model.StoryStickerType
import com.deckknob.app.data.model.StoryTextLayer
import com.deckknob.app.data.model.StoryUserGroup
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.repository.GifItem
import com.deckknob.app.data.repository.GifRepository
import com.deckknob.app.data.repository.StoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StoriesViewModel @Inject constructor(
    private val storyRepository: StoryRepository,
    private val gifRepository: GifRepository
) : ViewModel() {

    val currentUserId: String?
        get() = storyRepository.currentUserId

    var storyGroups by mutableStateOf<List<StoryUserGroup>>(emptyList())
    var stories by mutableStateOf<List<StoryDto>>(emptyList())
    var isLoading by mutableStateOf(false)
    var statusMessage by mutableStateOf<String?>(null)
    var errorMessage by mutableStateOf<String?>(null)

    // Studio state
    var showCreateStoryDialog by mutableStateOf(false)
    var slideDrafts by mutableStateOf<List<StorySlideDraft>>(emptyList())
    var activeSlideIndex by mutableIntStateOf(0)
    var selectedAudience by mutableStateOf(StoryAudienceType.EVERYONE)
    var hiddenFromUids by mutableStateOf<List<String>>(emptyList())
    var replyPermission by mutableStateOf("everyone")
    var allowSharing by mutableStateOf(true)
    var isUploading by mutableStateOf(false)

    // Legacy single-slide properties kept for backward compatibility
    var selectedMediaUri by mutableStateOf<Uri?>(null)
    var selectedMediaType by mutableStateOf("image")
    var caption by mutableStateOf("")
    var filterName by mutableStateOf("normal")
    var textOverlay by mutableStateOf("")
    var attachedMusic by mutableStateOf<MusicDto?>(null)
    var brightness by mutableFloatStateOf(0f)
    var contrast by mutableFloatStateOf(1f)
    var saturation by mutableFloatStateOf(1f)

    // Undo / redo drawing stack for active slide
    private var undonePaths = mutableListOf<StoryDrawingPath>()

    // Mentions search state
    var mentionSearchQuery by mutableStateOf("")
    var mentionCandidates by mutableStateOf<List<UserDto>>(emptyList())
    var isSearchingMentions by mutableStateOf(false)
    var mentionErrorMessage by mutableStateOf<String?>(null)
    private var mentionSearchJob: Job? = null

    // GIF sticker search state
    var gifQuery by mutableStateOf("")
    var gifResults by mutableStateOf<List<GifItem>>(emptyList())
    var isLoadingGifs by mutableStateOf(false)
    var gifErrorMessage by mutableStateOf<String?>(null)
    private var gifJob: Job? = null

    // Viewer & interactions state
    var responsesByStoryId by mutableStateOf<Map<String, List<StoryStickerResponse>>>(emptyMap())
    var activeInsights by mutableStateOf<StoryInsightsSummary?>(null)
    var isLoadingInsights by mutableStateOf(false)

    // Archive, Close Friends & Highlights
    var showArchiveAndHighlights by mutableStateOf(false)
    var showCloseFriendsSheet by mutableStateOf(false)
    var archivedStories by mutableStateOf<List<StoryDto>>(emptyList())
    var highlights by mutableStateOf<List<StoryHighlightDto>>(emptyList())
    var closeFriends by mutableStateOf<List<UserDto>>(emptyList())
    var deepLinkedStory by mutableStateOf<StoryDto?>(null)

    val activeDraft: StorySlideDraft?
        get() = slideDrafts.getOrNull(activeSlideIndex)

    init {
        loadStories()
    }

    fun loadStories() {
        viewModelScope.launch {
            isLoading = true
            val result = storyRepository.getActiveStoryGroups()
            result.onSuccess { groups ->
                storyGroups = groups
                stories = groups.flatMap { it.stories }
            }.onFailure { err ->
                errorMessage = err.localizedMessage
            }
            isLoading = false
        }
    }

    fun startStudioWithMedia(uris: List<Uri>, isVideo: Boolean = false, addYoursPrompt: String? = null) {
        if (uris.isEmpty()) return
        val initialStickers = if (!addYoursPrompt.isNullOrBlank()) {
            listOf(
                StorySticker(
                    type = StoryStickerType.ADD_YOURS.wireValue,
                    label = "Add Yours",
                    questionPrompt = addYoursPrompt
                )
            )
        } else emptyList()

        val newDrafts = uris.mapIndexed { idx, uri ->
            StorySlideDraft(
                mediaUri = uri,
                mediaType = if (isVideo) "video" else "image",
                stickers = if (idx == 0) initialStickers else emptyList()
            )
        }
        slideDrafts = newDrafts
        activeSlideIndex = 0
        selectedMediaUri = uris.first()
        selectedMediaType = if (isVideo) "video" else "image"
        undonePaths.clear()
        showCreateStoryDialog = true
    }

    fun appendSlidesToStudio(uris: List<Uri>, isVideo: Boolean = false) {
        if (uris.isEmpty()) return
        val appended = uris.map { uri ->
            StorySlideDraft(mediaUri = uri, mediaType = if (isVideo) "video" else "image")
        }
        slideDrafts = slideDrafts + appended
        if (slideDrafts.isNotEmpty() && selectedMediaUri == null) {
            selectedMediaUri = slideDrafts.first().mediaUri
        }
    }

    fun selectSlide(index: Int) {
        if (index in slideDrafts.indices) {
            activeSlideIndex = index
            undonePaths.clear()
            syncLegacyFieldsFromDraft(slideDrafts[index])
        }
    }

    fun removeSlide(index: Int) {
        if (slideDrafts.size <= 1) return
        val mutable = slideDrafts.toMutableList()
        if (index in mutable.indices) {
            mutable.removeAt(index)
            slideDrafts = mutable
            activeSlideIndex = activeSlideIndex.coerceIn(0, mutable.lastIndex)
            syncLegacyFieldsFromDraft(slideDrafts[activeSlideIndex])
        }
    }

    fun updateActiveDraft(transform: (StorySlideDraft) -> StorySlideDraft) {
        val current = activeDraft ?: return
        val updated = transform(current)
        val list = slideDrafts.toMutableList()
        list[activeSlideIndex] = updated
        slideDrafts = list
        syncLegacyFieldsFromDraft(updated)
    }

    private fun syncLegacyFieldsFromDraft(draft: StorySlideDraft) {
        selectedMediaUri = draft.mediaUri
        selectedMediaType = draft.mediaType
        filterName = draft.filterName
        brightness = draft.brightness
        contrast = draft.contrast
        saturation = draft.saturation
        attachedMusic = draft.music
        caption = draft.caption
    }

    fun addTextLayer(layer: StoryTextLayer) {
        updateActiveDraft { it.copy(textLayers = it.textLayers + layer) }
    }

    fun updateTextLayer(layer: StoryTextLayer) {
        updateActiveDraft { draft ->
            draft.copy(textLayers = draft.textLayers.map { if (it.id == layer.id) layer else it })
        }
    }

    fun removeTextLayer(layerId: String) {
        updateActiveDraft { draft ->
            draft.copy(textLayers = draft.textLayers.filterNot { it.id == layerId })
        }
    }

    fun addDrawingPath(path: StoryDrawingPath) {
        if (path.points.isEmpty()) return
        undonePaths.clear()
        updateActiveDraft { it.copy(drawingPaths = it.drawingPaths + path) }
    }

    fun undoDrawingPath() {
        val current = activeDraft ?: return
        if (current.drawingPaths.isEmpty()) return
        val last = current.drawingPaths.last()
        undonePaths.add(last)
        updateActiveDraft { it.copy(drawingPaths = it.drawingPaths.dropLast(1)) }
    }

    fun redoDrawingPath() {
        if (undonePaths.isEmpty()) return
        val restored = undonePaths.removeAt(undonePaths.lastIndex)
        updateActiveDraft { it.copy(drawingPaths = it.drawingPaths + restored) }
    }

    fun addSticker(sticker: StorySticker) {
        updateActiveDraft { it.copy(stickers = it.stickers + sticker) }
    }

    fun updateSticker(sticker: StorySticker) {
        updateActiveDraft { draft ->
            draft.copy(stickers = draft.stickers.map { if (it.id == sticker.id) sticker else it })
        }
    }

    fun removeSticker(stickerId: String) {
        updateActiveDraft { draft ->
            draft.copy(stickers = draft.stickers.filterNot { it.id == stickerId })
        }
    }

    fun onSearchMentions(query: String) {
        mentionSearchQuery = query
        mentionErrorMessage = null
        mentionSearchJob?.cancel()
        mentionSearchJob = viewModelScope.launch {
            delay(250)
            isSearchingMentions = true
            storyRepository.searchMentionCandidates(query)
                .onSuccess { mentionCandidates = it }
                .onFailure { mentionErrorMessage = it.localizedMessage }
            isSearchingMentions = false
        }
    }

    fun addMentionSticker(user: UserDto, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            mentionErrorMessage = null
            val check = storyRepository.validateMentionPermission(user.uid)
            check.onSuccess {
                val sticker = StorySticker(
                    type = StoryStickerType.MENTION.wireValue,
                    label = "@${user.username}",
                    mentionedUserId = user.uid,
                    mentionedUsername = user.username,
                    mentionedDisplayName = user.name.ifBlank { user.username },
                    mentionedAvatar = user.profilePic ?: ""
                )
                addSticker(sticker)
                onSuccess()
            }.onFailure { err ->
                mentionErrorMessage = err.localizedMessage ?: "Cannot mention this user"
            }
        }
    }

    fun loadGifStickers(query: String) {
        gifQuery = query
        gifJob?.cancel()
        gifJob = viewModelScope.launch {
            delay(250)
            isLoadingGifs = true
            gifErrorMessage = null
            val res = if (query.isBlank()) gifRepository.getTrending() else gifRepository.search(query)
            res.onSuccess { gifResults = it }
                .onFailure { gifErrorMessage = it.localizedMessage }
            isLoadingGifs = false
        }
    }

    fun resetStoryEditor() {
        showCreateStoryDialog = false
        slideDrafts = emptyList()
        activeSlideIndex = 0
        selectedMediaUri = null
        selectedMediaType = "image"
        caption = ""
        filterName = "normal"
        textOverlay = ""
        attachedMusic = null
        brightness = 0f
        contrast = 1f
        saturation = 1f
        selectedAudience = StoryAudienceType.EVERYONE
        hiddenFromUids = emptyList()
        replyPermission = "everyone"
        allowSharing = true
        undonePaths.clear()
        isUploading = false
    }

    fun submitStory() {
        val drafts = if (slideDrafts.isNotEmpty()) slideDrafts else {
            val uri = selectedMediaUri ?: return
            listOf(
                StorySlideDraft(
                    mediaUri = uri,
                    mediaType = selectedMediaType,
                    caption = caption,
                    filterName = filterName,
                    brightness = brightness,
                    contrast = contrast,
                    saturation = saturation,
                    music = attachedMusic,
                    textLayers = if (textOverlay.isNotBlank()) listOf(StoryTextLayer(text = textOverlay)) else emptyList()
                )
            )
        }

        viewModelScope.launch {
            isUploading = true
            errorMessage = null
            val result = storyRepository.publishStorySlides(
                slides = drafts,
                audience = selectedAudience,
                hiddenFrom = hiddenFromUids,
                replyPermission = replyPermission,
                allowSharing = allowSharing
            )
            result.onSuccess {
                statusMessage = "Story published!"
                resetStoryEditor()
                loadStories()
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to publish story"
            }
            isUploading = false
        }
    }

    fun recordView(storyId: String) {
        viewModelScope.launch {
            storyRepository.recordStoryView(storyId)
            storyRepository.getStickerResponses(storyId).onSuccess { list ->
                responsesByStoryId = responsesByStoryId + (storyId to list)
            }
        }
    }

    fun toggleLike(story: StoryDto) {
        val uid = currentUserId ?: return
        val currentlyLiked = story.likedBy.contains(uid)
        viewModelScope.launch {
            storyRepository.toggleStoryLike(story.id, currentlyLiked).onSuccess { nowLiked ->
                stories = stories.map { s ->
                    if (s.id == story.id) {
                        val nextLikes = if (nowLiked) (s.likedBy + uid).distinct() else s.likedBy - uid
                        s.copy(likedBy = nextLikes)
                    } else s
                }
                loadStories()
            }
        }
    }

    fun sendReaction(storyId: String, emoji: String) {
        viewModelScope.launch {
            storyRepository.sendStoryReaction(storyId, emoji).onSuccess {
                statusMessage = "Sent $emoji reaction"
            }
        }
    }

    fun sendReply(story: StoryDto, text: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            storyRepository.sendStoryReply(story, text).onSuccess {
                statusMessage = "Reply sent"
                onDone()
            }.onFailure { err ->
                errorMessage = err.localizedMessage
            }
        }
    }

    fun submitStickerResponse(
        storyId: String,
        sticker: StorySticker,
        optionIndex: Int = -1,
        textResponse: String = "",
        sliderValue: Float = 0f
    ) {
        viewModelScope.launch {
            storyRepository.submitStickerResponse(storyId, sticker, optionIndex, textResponse, sliderValue)
                .onSuccess { resp ->
                    val existing = responsesByStoryId[storyId].orEmpty()
                    responsesByStoryId = responsesByStoryId + (storyId to (existing + resp))
                    statusMessage = "Response recorded"
                }
                .onFailure { err ->
                    errorMessage = err.localizedMessage
                }
        }
    }

    fun loadInsights(storyId: String) {
        viewModelScope.launch {
            isLoadingInsights = true
            storyRepository.getStoryInsights(storyId)
                .onSuccess { activeInsights = it }
                .onFailure { errorMessage = it.localizedMessage }
            isLoadingInsights = false
        }
    }

    fun deleteStory(storyId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            storyRepository.deleteStory(storyId).onSuccess {
                statusMessage = "Story deleted"
                loadStories()
                loadArchiveAndHighlights()
                onDeleted()
            }.onFailure { err ->
                errorMessage = err.localizedMessage
            }
        }
    }

    fun saveStoryToDevice(context: Context, story: StoryDto) {
        viewModelScope.launch {
            val isVid = story.displayMediaType == "video"
            storyRepository.saveStoryToGallery(context, story.displayMediaUrl, isVid)
                .onSuccess { statusMessage = "Saved to device gallery" }
                .onFailure { err -> errorMessage = err.localizedMessage }
        }
    }

    fun loadArchiveAndHighlights() {
        val uid = currentUserId ?: return
        viewModelScope.launch {
            storyRepository.getArchivedStories().onSuccess { archivedStories = it }
            storyRepository.getHighlights(uid).onSuccess { highlights = it }
            storyRepository.getCloseFriends().onSuccess { closeFriends = it }
        }
    }

    fun createHighlight(title: String, coverUrl: String, storyIds: List<String>) {
        viewModelScope.launch {
            storyRepository.createHighlight(title, coverUrl, storyIds).onSuccess {
                statusMessage = "Highlight created"
                loadArchiveAndHighlights()
            }.onFailure { err ->
                errorMessage = err.localizedMessage
            }
        }
    }

    fun deleteHighlight(highlightId: String) {
        viewModelScope.launch {
            storyRepository.deleteHighlight(highlightId).onSuccess {
                loadArchiveAndHighlights()
            }
        }
    }

    fun addCloseFriend(user: UserDto) {
        viewModelScope.launch {
            storyRepository.addCloseFriend(user).onSuccess {
                closeFriends = (closeFriends + user).distinctBy { it.uid }
            }
        }
    }

    fun removeCloseFriend(targetUid: String) {
        viewModelScope.launch {
            storyRepository.removeCloseFriend(targetUid).onSuccess {
                closeFriends = closeFriends.filterNot { it.uid == targetUid }
            }
        }
    }

    fun openStoryById(storyId: String) {
        viewModelScope.launch {
            storyRepository.getStoryById(storyId)
                .onSuccess { deepLinkedStory = it }
                .onFailure { err -> errorMessage = err.localizedMessage ?: "Story unavailable" }
        }
    }
}
