package com.deckknob.app.data.repository

import android.net.Uri
import com.deckknob.app.data.model.PostDto
import com.deckknob.app.data.remote.FirestoreQuotaMonitor
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PostRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val storageRepository: StorageRepository,
    private val quotaMonitor: FirestoreQuotaMonitor
) {
    private val _postLikeState = MutableStateFlow<Map<String, Pair<Boolean, Int>>>(emptyMap())
    val postLikeState: StateFlow<Map<String, Pair<Boolean, Int>>> = _postLikeState.asStateFlow()

    fun publishLikeState(postId: String, isLiked: Boolean, likesCount: Int) {
        if (postId.isBlank()) return
        _postLikeState.update { it + (postId to (isLiked to likesCount.coerceAtLeast(0))) }
    }

    fun clearUserSessionState() {
        _postLikeState.value = emptyMap()
    }

    private suspend fun enrichPostsUserState(posts: List<PostDto>) {
        val currentUid = auth.currentUser?.uid ?: return
        val postIds = posts.map { it.id }.filter { it.isNotEmpty() }.distinct()
        if (postIds.isEmpty()) return

        val likedPostIds = mutableSetOf<String>()
        val savedPostIds = mutableSetOf<String>()

        // Batch-fetch likes & bookmarks in chunks of 10 using FieldPath.documentId()
        // instead of N*2 sequential single-document reads.
        for (chunk in postIds.chunked(10)) {
            val docIds = chunk.map { "${it}_$currentUid" }
            try {
                val likeSnap = firestore.collection("likes")
                    .whereIn(FieldPath.documentId(), docIds)
                    .get()
                    .await()
                quotaMonitor.recordRead(likeSnap.size().coerceAtLeast(1))
                likeSnap.documents.forEach { d ->
                    likedPostIds.add(d.id.removeSuffix("_$currentUid"))
                }
            } catch (e: Exception) {
                quotaMonitor.reportError(e)
            }
            try {
                val saveSnap = firestore.collection("savedPosts")
                    .whereIn(FieldPath.documentId(), docIds)
                    .get()
                    .await()
                quotaMonitor.recordRead(saveSnap.size().coerceAtLeast(1))
                saveSnap.documents.forEach { d ->
                    savedPostIds.add(d.id.removeSuffix("_$currentUid"))
                }
            } catch (e: Exception) {
                quotaMonitor.reportError(e)
            }
        }

        for (post in posts) {
            if (post.id.isNotEmpty()) {
                post.isLiked = likedPostIds.contains(post.id)
                post.isBookmarked = savedPostIds.contains(post.id)
            }
        }
    }

    suspend fun getFeedPosts(limit: Long = 20): Result<List<PostDto>> {
        return getFeedPostsPage(limit = limit, startAfter = null).map { it.first }
    }

    suspend fun getFeedPostsPage(
        limit: Long = 20,
        startAfter: DocumentSnapshot? = null
    ): Result<Pair<List<PostDto>, DocumentSnapshot?>> {
        return try {
            var query = firestore.collection("posts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit)
            if (startAfter != null) {
                query = query.startAfter(startAfter)
            }
            val snapshot = query.get().await()
            quotaMonitor.recordRead(snapshot.size().coerceAtLeast(1))
            val posts = snapshot.documents.mapNotNull { doc ->
                doc.toObject(PostDto::class.java)?.let { dto ->
                    if (dto.id.isBlank()) dto.copy(id = doc.id) else dto
                }
            }
            enrichPostsUserState(posts)
            val lastDoc = snapshot.documents.lastOrNull()
            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "getFeedPostsPage fetched ${posts.size} posts")
            Result.success(posts to lastDoc)
        } catch (e: Exception) {
            quotaMonitor.reportError(e)
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "getFeedPostsPage query failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun bookmarkPost(postId: String, isBookmarked: Boolean): Result<Unit> {
        return try {
            val currentUid = auth.currentUser?.uid ?: throw Exception("User not authenticated")
            if (postId.isEmpty()) throw Exception("Invalid post ID")

            val saveRef = firestore.collection("savedPosts").document("${postId}_${currentUid}")
            if (isBookmarked) {
                val saveData = hashMapOf(
                    "userId" to currentUid,
                    "postId" to postId,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                saveRef.set(saveData, SetOptions.merge()).await()
            } else {
                saveRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getComments(postId: String): Result<List<com.deckknob.app.data.model.ReelCommentDto>> {
        return try {
            if (postId.isEmpty()) return Result.success(emptyList())
            val snapshot = firestore.collection("posts")
                .document(postId)
                .collection("comments")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .await()
            val comments = snapshot.documents.mapNotNull { doc ->
                doc.toObject(com.deckknob.app.data.model.ReelCommentDto::class.java)?.copy(id = doc.id)
            }
            Result.success(comments)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addComment(postId: String, text: String, gifUri: Uri? = null): Result<com.deckknob.app.data.model.ReelCommentDto> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val uid = user.uid
            val trimmedText = text.trim()
            if (postId.isEmpty() || (trimmedText.isEmpty() && gifUri == null)) {
                throw Exception("Empty comment")
            }

            val userDoc = firestore.collection("users").document(uid).get().await()
            val username = userDoc.getString("username") ?: user.displayName ?: "User"
            val avatar = userDoc.getString("profile_pic") ?: ""

            val uploadedGifUrl = if (gifUri != null) {
                storageRepository.uploadFile(gifUri, "comments/$uid", "gif").getOrThrow()
            } else {
                ""
            }

            val commentDocRef = firestore.collection("posts")
                .document(postId)
                .collection("comments")
                .document()

            val commentData = hashMapOf<String, Any>(
                "authorId" to uid,
                "author_id" to uid,
                "authorUsername" to username,
                "author_username" to username,
                "authorAvatar" to avatar,
                "author_avatar" to avatar,
                "text" to trimmedText,
                "gifUrl" to uploadedGifUrl,
                "createdAt" to FieldValue.serverTimestamp()
            )

            commentDocRef.set(commentData).await()

            val postRef = firestore.collection("posts").document(postId)
            postRef.update("comments_count", FieldValue.increment(1)).await()

            // Emit Spark-compatible notification to post author
            try {
                val postSnap = postRef.get().await()
                val postAuthorId = postSnap.getString("authorId").orEmpty()
                if (postAuthorId.isNotBlank() && postAuthorId != uid) {
                    val preview = when {
                        uploadedGifUrl.isNotBlank() && trimmedText.isBlank() -> "sent a GIF on your signal"
                        trimmedText.isNotBlank() -> "commented: ${trimmedText.take(60)}"
                        else -> "commented on your signal"
                    }
                    val notifRef = firestore.collection("notifications").document()
                    notifRef.set(
                        mapOf(
                            "id" to notifRef.id,
                            "targetUid" to postAuthorId,
                            "recipientId" to postAuthorId,
                            "senderId" to uid,
                            "fromUid" to uid,
                            "fromUsername" to username,
                            "fromAvatar" to avatar,
                            "type" to "comment",
                            "referenceId" to postId,
                            "message" to "@$username $preview",
                            "read" to false,
                            "timestamp" to FieldValue.serverTimestamp(),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            } catch (_: Exception) {
            }

            val comment = com.deckknob.app.data.model.ReelCommentDto(
                id = commentDocRef.id,
                authorId = uid,
                authorUsername = username,
                authorAvatar = avatar,
                text = trimmedText,
                gifUrl = uploadedGifUrl
            )
            Result.success(comment)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun likePost(postId: String): Result<Unit> {
        return try {
            val currentUid = auth.currentUser?.uid ?: throw Exception("User not authenticated")
            if (postId.isEmpty()) throw Exception("Invalid post ID")

            val likeRef = firestore.collection("likes").document("${postId}_${currentUid}")
            val likeData = hashMapOf(
                "targetId" to postId,
                "targetType" to "post",
                "userId" to currentUid,
                "createdAt" to FieldValue.serverTimestamp()
            )
            likeRef.set(likeData, SetOptions.merge()).await()

            val postRef = firestore.collection("posts").document(postId)
            postRef.update("likes_count", FieldValue.increment(1)).await()

            // Emit Spark-compatible notification to post author
            try {
                val postSnap = postRef.get().await()
                val postAuthorId = postSnap.getString("authorId").orEmpty()
                if (postAuthorId.isNotBlank() && postAuthorId != currentUid) {
                    val userDoc = firestore.collection("users").document(currentUid).get().await()
                    val username = userDoc.getString("username") ?: auth.currentUser?.displayName ?: "User"
                    val avatar = userDoc.getString("profile_pic") ?: ""
                    val notifRef = firestore.collection("notifications").document()
                    notifRef.set(
                        mapOf(
                            "id" to notifRef.id,
                            "targetUid" to postAuthorId,
                            "recipientId" to postAuthorId,
                            "senderId" to currentUid,
                            "fromUid" to currentUid,
                            "fromUsername" to username,
                            "fromAvatar" to avatar,
                            "type" to "like",
                            "referenceId" to postId,
                            "message" to "@$username fired up your signal.",
                            "read" to false,
                            "timestamp" to FieldValue.serverTimestamp(),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            } catch (_: Exception) {
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun unlikePost(postId: String): Result<Unit> {
        return try {
            val currentUid = auth.currentUser?.uid ?: throw Exception("User not authenticated")
            if (postId.isEmpty()) throw Exception("Invalid post ID")

            firestore.collection("likes").document("${postId}_${currentUid}")
                .delete()
                .await()

            firestore.collection("posts").document(postId)
                .update("likes_count", FieldValue.increment(-1))
                .await()

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPostById(postId: String): Result<PostDto> {
        if (postId.isBlank()) return Result.failure(IllegalArgumentException("Invalid post ID"))
        return try {
            val doc = firestore.collection("posts").document(postId).get().await()
            if (!doc.exists()) {
                return Result.failure(NoSuchElementException("This post is no longer available."))
            }
            val post = doc.toObject(PostDto::class.java)?.copy(id = doc.id)
                ?: return Result.failure(IllegalStateException("Unable to load post."))
            enrichPostsUserState(listOf(post))
            Result.success(post)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getUserPosts(uid: String): Result<List<PostDto>> {
        return try {
            val snapshot = firestore.collection("posts")
                .whereEqualTo("authorId", uid)
                .get()
                .await()
            val posts = snapshot.toObjects(PostDto::class.java)
            enrichPostsUserState(posts)
            Result.success(posts)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createPost(
        caption: String,
        mediaUri: Uri?,
        mediaType: String = "image",
        music: com.deckknob.app.data.model.MusicDto? = null
    ): Result<PostDto> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val uid = user.uid

            val userDoc = firestore.collection("users").document(uid).get().await()
            val username = userDoc.getString("username") ?: user.displayName ?: "User"
            val avatar = userDoc.getString("profile_pic") ?: ""
            val role = userDoc.getString("role") ?: "dj"

            var downloadUrl = ""
            if (mediaUri != null) {
                val uploadResult = storageRepository.uploadFile(mediaUri, "posts/$uid", "post")
                downloadUrl = uploadResult.getOrThrow()
            }

            val docRef = firestore.collection("posts").document()
            val post = PostDto(
                id = docRef.id,
                authorId = uid,
                authorUsername = username,
                authorAvatar = avatar,
                authorRole = role,
                media_url = downloadUrl,
                mediaUrl = downloadUrl,
                media_type = mediaType,
                mediaType = mediaType,
                caption = caption,
                music = music
            )

            docRef.set(post).await()
            Result.success(post)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePost(postId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("User not authenticated"))
        return try {
            val ref = firestore.collection("posts").document(postId)
            val snap = ref.get().await()
            if (snap.exists() && snap.getString("authorId") != uid) {
                return Result.failure(SecurityException("Only the post author can delete this post"))
            }
            ref.delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
