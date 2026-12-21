package com.deckknob.app.ui.feed

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deckknob.app.data.model.EventDto
import com.deckknob.app.data.model.NotificationDto
import com.deckknob.app.data.model.PostDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.repository.AuthRepository
import com.deckknob.app.data.repository.EventRepository
import com.deckknob.app.data.repository.PostRepository
import com.deckknob.app.data.repository.SocialRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

val GENRE_TABS = listOf("All", "Techno", "House", "Afro House", "Drum & Bass", "Ambient")

@HiltViewModel
class FeedViewModel @Inject constructor(
    private val postRepository: PostRepository,
    private val eventRepository: EventRepository,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val socialRepository: SocialRepository,
    private val authRepository: AuthRepository,
    private val remoteConfigRepository: com.deckknob.app.data.repository.RemoteConfigRepository
) : ViewModel() {

    val remoteConfig: kotlinx.coroutines.flow.StateFlow<com.deckknob.app.data.model.update.RemoteAppConfig> = remoteConfigRepository.config

    var posts by mutableStateOf<List<PostDto>>(emptyList())
    var isLoading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    // Genre & Hashtag Filtering
    var activeGenre by mutableStateOf("All")
    var activeHashtag by mutableStateOf<String?>(null)

    // Editorial Upcoming Events
    var upcomingEvents by mutableStateOf<List<EventDto>>(emptyList())

    // Scene Radar / Suggested DJs
    var sceneRadarDjs by mutableStateOf<List<UserDto>>(emptyList())
    var followedDjs by mutableStateOf<Set<String>>(emptySet())

    // Notifications
    var notifications by mutableStateOf<List<NotificationDto>>(emptyList())
    var showNotificationHub by mutableStateOf(false)
    var isNotificationsLoading by mutableStateOf(false)

    // Create Post Dialog
    var showCreatePostDialog by mutableStateOf(false)
    var newPostCaption by mutableStateOf("")
    var newPostMediaUri by mutableStateOf<Uri?>(null)
    var newPostMediaType by mutableStateOf("image")
    var newPostMusic by mutableStateOf<com.deckknob.app.data.model.MusicDto?>(null)
    var showMusicPicker by mutableStateOf(false)
    var isPosting by mutableStateOf(false)

    // Comments State for Feed Posts
    var activeCommentPostId by mutableStateOf<String?>(null)
    var comments by mutableStateOf<List<com.deckknob.app.data.model.ReelCommentDto>>(emptyList())
    var isLoadingComments by mutableStateOf(false)
    var isSubmittingComment by mutableStateOf(false)
    var newCommentText by mutableStateOf("")
    var newCommentGifUri by mutableStateOf<Uri?>(null)

    init {
        loadFeed()
        loadUpcomingEvents()
        loadSceneRadar()
        loadNotifications()
        observeSocialSync()
        observeLikeSync()
    }

    private fun observeLikeSync() {
        viewModelScope.launch {
            postRepository.postLikeState.collect { updates ->
                if (updates.isEmpty()) return@collect
                posts = posts.map { p ->
                    val upd = updates[p.id]
                    if (upd != null && (p.isLiked != upd.first || p.likesCount != upd.second)) {
                        p.copy(likesCount = upd.second).apply {
                            isLiked = upd.first
                            isBookmarked = p.isBookmarked
                        }
                    } else {
                        p
                    }
                }
            }
        }
    }

    private fun observeSocialSync() {
        viewModelScope.launch {
            socialRepository.followingState.collect { stateMap ->
                val current = followedDjs.toMutableSet()
                stateMap.forEach { (targetUid, isFollowing) ->
                    if (isFollowing) current.add(targetUid) else current.remove(targetUid)
                }
                followedDjs = current
            }
        }
    }

    val filteredPosts: List<PostDto>
        get() {
            val tagFilter = activeHashtag?.trim()?.lowercase()?.removePrefix("#")
            val byTag = if (!tagFilter.isNullOrBlank()) {
                posts.filter { p ->
                    p.caption.lowercase().contains("#$tagFilter") ||
                        p.caption.lowercase().contains(tagFilter)
                }
            } else {
                posts
            }
            if (activeGenre == "All") return byTag
            val kw = activeGenre.lowercase().replace(" ", "")
            val kw2 = activeGenre.lowercase()
            val aliases = when (kw2) {
                "drum & bass" -> listOf("drum & bass", "drum&bass", "drum and bass", "dnb", "#dnb")
                "afro house" -> listOf("afro house", "afrohouse", "#afrohouse")
                else -> listOf(kw, kw2, "#$kw")
            }
            return byTag.filter { p ->
                val cap = p.caption.lowercase()
                val musicTitle = p.music?.title?.lowercase().orEmpty()
                aliases.any { alias -> cap.contains(alias) || musicTitle.contains(alias) }
            }
        }

    fun loadFeed() {
        viewModelScope.launch {
            isLoading = true
            error = null
            val result = postRepository.getFeedPosts()
            result.onSuccess { posts = it }
            result.onFailure { error = it.message }
            isLoading = false
        }
    }

    fun loadUpcomingEvents() {
        viewModelScope.launch {
            eventRepository.getEvents(limit = 4).onSuccess {
                upcomingEvents = it.filter { ev -> ev.status != "trashed" }
            }
        }
    }

    fun loadSceneRadar() {
        viewModelScope.launch {
            try {
                val currentUid = auth.currentUser?.uid ?: ""
                val snap = firestore.collection("users").limit(10).get().await()
                val djs = mutableListOf<UserDto>()
                for (doc in snap.documents) {
                    val user = doc.toObject(UserDto::class.java)?.copy(uid = doc.id)
                    if (user != null && user.uid != currentUid) {
                        val followers = doc.getLong("followersCount")?.toInt() ?: doc.getLong("followers_count")?.toInt() ?: user.followersCount
                        val following = doc.getLong("followingCount")?.toInt() ?: doc.getLong("following_count")?.toInt() ?: user.followingCount
                        djs.add(user.copy(followersCount = followers, followingCount = following))
                    }
                }
                sceneRadarDjs = djs

                // Load existing following via SocialRepository for unified state
                if (currentUid.isNotBlank()) {
                    val followingRes = socialRepository.getFollowing(currentUid)
                    val followingUids = followingRes.getOrDefault(emptyList()).map { it.uid }.toSet()
                    followedDjs = followingUids
                    socialRepository.seedFollowingState(followingUids)
                }
            } catch (e: Exception) {
                // non-critical discovery failure
            }
        }
    }

    fun loadNotifications() {
        viewModelScope.launch {
            isNotificationsLoading = true
            try {
                val currentUid = auth.currentUser?.uid ?: ""
                if (currentUid.isNotBlank()) {
                    val snap = firestore.collection("notifications")
                        .whereEqualTo("targetUid", currentUid)
                        .limit(20)
                        .get()
                        .await()
                    notifications = snap.documents.mapNotNull { d ->
                        d.toObject(NotificationDto::class.java)?.copy(id = d.id)
                    }
                }
            } catch (e: Exception) {
                // non-critical
            } finally {
                isNotificationsLoading = false
            }
        }
    }

    fun toggleFollowDj(djUid: String) {
        val currentUid = auth.currentUser?.uid ?: return
        if (djUid.isBlank() || djUid == currentUid) return

        val isNowFollowed = !followedDjs.contains(djUid)
        // Optimistic UI update
        followedDjs = if (isNowFollowed) followedDjs + djUid else followedDjs - djUid

        viewModelScope.launch {
            val result = if (isNowFollowed) {
                val currentUserProfile = authRepository.fetchUserProfile(currentUid)
                socialRepository.followUser(currentUid, djUid, currentUserProfile)
            } else {
                socialRepository.unfollowUser(currentUid, djUid)
            }

            result.onFailure {
                // Revert on failure
                followedDjs = if (isNowFollowed) followedDjs - djUid else followedDjs + djUid
                error = "Could not update relationship. Please try again."
            }
        }
    }

    private val inFlightLikes = mutableSetOf<String>()

    fun toggleLike(post: PostDto) {
        val postId = post.id
        if (postId.isEmpty() || !inFlightLikes.add(postId)) return
        val currentlyLiked = post.isLiked
        val newLiked = !currentlyLiked
        val newCount = (post.likesCount + if (newLiked) 1 else -1).coerceAtLeast(0)

        posts = posts.map {
            if (it.id == postId) {
                it.copy(likesCount = newCount).apply { isLiked = newLiked }
            } else it
        }
        postRepository.publishLikeState(postId, newLiked, newCount)

        viewModelScope.launch {
            val res = if (newLiked) postRepository.likePost(postId) else postRepository.unlikePost(postId)
            if (res.isFailure) {
                posts = posts.map {
                    if (it.id == postId) {
                        it.copy(likesCount = post.likesCount).apply { isLiked = currentlyLiked }
                    } else it
                }
                postRepository.publishLikeState(postId, currentlyLiked, post.likesCount)
                error = res.exceptionOrNull()?.message ?: "Could not update reaction"
            }
            inFlightLikes.remove(postId)
        }
    }

    fun toggleBookmark(post: PostDto) {
        val postId = post.id
        if (postId.isEmpty()) return
        val currentlyBookmarked = post.isBookmarked
        val newBookmarked = !currentlyBookmarked

        posts = posts.map {
            if (it.id == postId) {
                it.copy().apply { isBookmarked = newBookmarked; isLiked = it.isLiked }
            } else it
        }

        viewModelScope.launch {
            val res = postRepository.bookmarkPost(postId, newBookmarked)
            if (res.isFailure) {
                posts = posts.map {
                    if (it.id == postId) {
                        it.copy().apply { isBookmarked = currentlyBookmarked; isLiked = it.isLiked }
                    } else it
                }
                error = res.exceptionOrNull()?.message ?: "Could not update bookmark"
            }
        }
    }

    fun deletePost(postId: String) {
        viewModelScope.launch {
            postRepository.deletePost(postId).onSuccess {
                posts = posts.filterNot { it.id == postId }
            }.onFailure { err ->
                error = err.localizedMessage ?: "Could not delete post"
            }
        }
    }

    val currentUserId: String?
        get() = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid

    fun openComments(postId: String) {
        activeCommentPostId = postId
        newCommentText = ""
        newCommentGifUri = null
        viewModelScope.launch {
            isLoadingComments = true
            val res = postRepository.getComments(postId)
            res.onSuccess { comments = it }
            res.onFailure { error = it.message }
            isLoadingComments = false
        }
    }

    fun closeComments() {
        activeCommentPostId = null
        comments = emptyList()
        newCommentText = ""
        newCommentGifUri = null
    }

    fun addComment(postId: String, text: String, gifUri: Uri? = newCommentGifUri) {
        if ((text.trim().isEmpty() && gifUri == null) || isSubmittingComment) return
        viewModelScope.launch {
            isSubmittingComment = true
            val res = postRepository.addComment(postId, text, gifUri)
            res.onSuccess { newComment ->
                comments = comments + newComment
                newCommentText = ""
                newCommentGifUri = null
                posts = posts.map {
                    if (it.id == postId) it.copy(commentsCount = it.commentsCount + 1).apply { isLiked = it.isLiked; isBookmarked = it.isBookmarked } else it
                }
            }
            res.onFailure { error = it.message }
            isSubmittingComment = false
        }
    }

    fun submitPost() {
        if (newPostCaption.isBlank() && newPostMediaUri == null) return
        viewModelScope.launch {
            isPosting = true
            val result = postRepository.createPost(
                caption = newPostCaption,
                mediaUri = newPostMediaUri,
                mediaType = newPostMediaType,
                music = newPostMusic
            )
            result.onSuccess {
                showCreatePostDialog = false
                newPostCaption = ""
                newPostMediaUri = null
                newPostMusic = null
                loadFeed()
            }
            result.onFailure { error = it.message }
            isPosting = false
        }
    }
}
