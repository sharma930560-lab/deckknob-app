package com.deckknob.app.ui.post

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deckknob.app.data.model.PostDto
import com.deckknob.app.data.model.ReelCommentDto
import com.deckknob.app.data.repository.PostRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PostDetailViewModel @Inject constructor(
    private val postRepository: PostRepository
) : ViewModel() {

    var post by mutableStateOf<PostDto?>(null)
        private set

    var isLoading by mutableStateOf(true)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var comments by mutableStateOf<List<ReelCommentDto>>(emptyList())
        private set

    var commentInput by mutableStateOf("")

    var isSendingComment by mutableStateOf(false)
        private set

    var isLikeInFlight by mutableStateOf(false)
        private set

    var actionFeedback by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch {
            postRepository.postLikeState.collectLatest { updates ->
                val current = post ?: return@collectLatest
                val updated = updates[current.id] ?: return@collectLatest
                if (current.isLiked != updated.first || current.likesCount != updated.second) {
                    post = current.copy(isLiked = updated.first, likesCount = updated.second)
                }
            }
        }
    }

    fun loadPost(postId: String) {
        if (postId.isBlank()) {
            isLoading = false
            errorMessage = "Invalid post ID."
            return
        }
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val result = postRepository.getPostById(postId)
            result.onSuccess { loaded ->
                post = loaded
                loadComments(postId)
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "This post is unavailable or has been deleted."
            }
            isLoading = false
        }
    }

    private fun loadComments(postId: String) {
        viewModelScope.launch {
            postRepository.getComments(postId).onSuccess { list ->
                comments = list
            }
        }
    }

    fun likeFromDoubleTap() {
        val current = post ?: return
        if (!current.isLiked) {
            toggleLike()
        }
    }

    fun toggleLike() {
        val current = post ?: return
        if (isLikeInFlight) return

        val wasLiked = current.isLiked
        val prevCount = current.likesCount
        val nextLiked = !wasLiked
        val nextCount = if (nextLiked) prevCount + 1 else (prevCount - 1).coerceAtLeast(0)

        post = current.copy(isLiked = nextLiked, likesCount = nextCount)
        postRepository.publishLikeState(current.id, nextLiked, nextCount)
        isLikeInFlight = true

        viewModelScope.launch {
            val result = if (nextLiked) {
                postRepository.likePost(current.id)
            } else {
                postRepository.unlikePost(current.id)
            }
            result.onFailure {
                // Rollback optimistic update on backend failure
                post = current.copy(isLiked = wasLiked, likesCount = prevCount)
                postRepository.publishLikeState(current.id, wasLiked, prevCount)
                actionFeedback = "Failed to update like. Please try again."
            }
            isLikeInFlight = false
        }
    }

    fun toggleBookmark() {
        val current = post ?: return
        val nextBookmarked = !current.isBookmarked
        post = current.copy(isBookmarked = nextBookmarked)
        viewModelScope.launch {
            postRepository.bookmarkPost(current.id, nextBookmarked).onFailure {
                post = current.copy(isBookmarked = !nextBookmarked)
                actionFeedback = "Failed to update bookmark."
            }
        }
    }

    fun addComment() {
        val current = post ?: return
        val text = commentInput.trim()
        if (text.isEmpty() || isSendingComment) return

        isSendingComment = true
        viewModelScope.launch {
            postRepository.addComment(current.id, text).onSuccess { newComment ->
                commentInput = ""
                comments = comments + newComment
                post = current.copy(commentsCount = current.commentsCount + 1)
            }.onFailure {
                actionFeedback = "Failed to post comment."
            }
            isSendingComment = false
        }
    }
}
