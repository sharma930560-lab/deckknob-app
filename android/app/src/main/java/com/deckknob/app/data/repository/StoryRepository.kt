package com.deckknob.app.data.repository

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.deckknob.app.data.model.MusicDto
import com.deckknob.app.data.model.StoryAudienceType
import com.deckknob.app.data.model.StoryDto
import com.deckknob.app.data.model.StoryHighlightDto
import com.deckknob.app.data.model.StoryInsightsSummary
import com.deckknob.app.data.model.StoryMentionRecord
import com.deckknob.app.data.model.StorySlideDraft
import com.deckknob.app.data.model.StorySticker
import com.deckknob.app.data.model.StoryStickerResponse
import com.deckknob.app.data.model.StoryStickerType
import com.deckknob.app.data.model.StoryUserGroup
import com.deckknob.app.data.model.StoryViewerRecord
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StoryRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val storageRepository: StorageRepository,
    private val chatRepository: ChatRepository
) {
    val currentUserId: String?
        get() = auth.currentUser?.uid

    private suspend fun isBlockedEitherWay(uid1: String, uid2: String): Boolean {
        if (uid1.isBlank() || uid2.isBlank() || uid1 == uid2) return false
        return try {
            val b1 = firestore.collection("blocked").document(uid1).collection("blockedUsers").document(uid2).get().await()
            if (b1.exists()) return true
            val b2 = firestore.collection("blocked").document(uid2).collection("blockedUsers").document(uid1).get().await()
            b2.exists()
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun getFollowingSet(uid: String): Set<String> {
        return try {
            val snap = firestore.collection("following").document(uid).collection("userFollowing").get().await()
            snap.documents.map { it.id }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private suspend fun isAuthorPrivate(authorUid: String): Boolean {
        return try {
            val doc = firestore.collection("users").document(authorUid).get().await()
            doc.getBoolean("is_private") == true || doc.getBoolean("isPrivate") == true
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun isCloseFriendOf(ownerUid: String, viewerUid: String): Boolean {
        return try {
            firestore.collection("users").document(ownerUid)
                .collection("closeFriends").document(viewerUid).get().await().exists()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun getActiveStoriesForUser(authorUid: String): List<StoryDto> {
        if (authorUid.isBlank()) return emptyList()
        return try {
            val now = Date()
            firestore.collection("stories")
                .whereEqualTo("authorId", authorUid)
                .whereGreaterThan("expiresAt", now)
                .limit(20)
                .get()
                .await()
                .toObjects(StoryDto::class.java)
                .filter { !it.isArchived && it.displayMediaUrl.isNotBlank() }
                .sortedWith(compareBy<StoryDto> { it.createdAt?.time ?: 0L }.thenBy { it.slideIndex })
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun getActiveStoryGroups(): Result<List<StoryUserGroup>> {
        return try {
            val myUid = currentUserId
            val now = Date()
            val nowMs = System.currentTimeMillis()
            val cutoffMillis = nowMs - 24 * 60 * 60 * 1000L

            val storyMap = linkedMapOf<String, StoryDto>()

            // 1. Always fetch own active stories first (always permitted by firestore.rules)
            if (!myUid.isNullOrBlank()) {
                try {
                    firestore.collection("stories")
                        .whereEqualTo("authorId", myUid)
                        .limit(20)
                        .get()
                        .await()
                        .toObjects(StoryDto::class.java)
                        .forEach { if (it.id.isNotBlank()) storyMap[it.id] = it }
                } catch (_: Exception) {
                }
            }

            // 2. Fetch non-expired stories (matches firestore.rules: expiresAt > request.time)
            try {
                firestore.collection("stories")
                    .whereGreaterThan("expiresAt", now)
                    .orderBy("expiresAt", Query.Direction.DESCENDING)
                    .limit(100)
                    .get()
                    .await()
                    .toObjects(StoryDto::class.java)
                    .forEach { if (it.id.isNotBlank()) storyMap[it.id] = it }
            } catch (_: Exception) {
                // If a single private/followers story rejects the broad query, fetch active public stories safely
                try {
                    firestore.collection("stories")
                        .whereEqualTo("audience", StoryAudienceType.EVERYONE.wireValue)
                        .whereGreaterThan("expiresAt", now)
                        .limit(80)
                        .get()
                        .await()
                        .toObjects(StoryDto::class.java)
                        .forEach { if (it.id.isNotBlank()) storyMap[it.id] = it }
                } catch (_: Exception) {
                }
            }

            val followingSet = if (myUid != null) getFollowingSet(myUid) else emptySet()

            // 3. Always include followed users' active stories per chunk so one restricted author never hides others
            if (followingSet.isNotEmpty()) {
                followingSet.chunked(10).forEach { chunk ->
                    try {
                        firestore.collection("stories")
                            .whereIn("authorId", chunk)
                            .whereGreaterThan("expiresAt", now)
                            .get()
                            .await()
                            .toObjects(StoryDto::class.java)
                            .forEach { if (it.id.isNotBlank()) storyMap[it.id] = it }
                    } catch (_: Exception) {
                    }
                }
            }

            val rawStories = storyMap.values.toList()
            val closeFriendCache = mutableMapOf<String, Boolean>()
            val blockedCache = mutableMapOf<String, Boolean>()
            val privateCache = mutableMapOf<String, Boolean>()

            val visible = rawStories.filter { story ->
                if (story.isArchived) return@filter false
                val exp = story.expiresAt?.time ?: Long.MAX_VALUE
                if (exp <= nowMs) return@filter false
                if (myUid == null) {
                    val isPriv = privateCache.getOrPut(story.authorId) { isAuthorPrivate(story.authorId) }
                    return@filter story.audience == StoryAudienceType.EVERYONE.wireValue && !isPriv
                }
                if (story.authorId == myUid) return@filter true
                if (story.hiddenFrom.contains(myUid)) return@filter false

                val blocked = blockedCache.getOrPut(story.authorId) { isBlockedEitherWay(myUid, story.authorId) }
                if (blocked) return@filter false

                val isPriv = privateCache.getOrPut(story.authorId) { isAuthorPrivate(story.authorId) }
                when (story.audience) {
                    StoryAudienceType.FOLLOWERS.wireValue -> followingSet.contains(story.authorId)
                    StoryAudienceType.CLOSE_FRIENDS.wireValue -> closeFriendCache.getOrPut(story.authorId) {
                        isCloseFriendOf(story.authorId, myUid)
                    }
                    else -> !isPriv || followingSet.contains(story.authorId)
                }
            }

            val grouped = visible.groupBy { it.authorId }.map { (authorId, list) ->
                val sortedSlides = list.sortedWith(
                    compareBy<StoryDto> { it.createdAt?.time ?: 0L }.thenBy { it.slideIndex }
                )
                val first = sortedSlides.last()
                val hasUnseen = myUid != null && sortedSlides.any { !it.viewers.contains(myUid) }
                val hasCf = sortedSlides.any { it.audience == StoryAudienceType.CLOSE_FRIENDS.wireValue }
                StoryUserGroup(
                    authorId = authorId,
                    authorUsername = first.authorUsername.ifBlank { "DJ" },
                    authorAvatar = first.authorAvatar,
                    stories = sortedSlides,
                    hasUnseen = hasUnseen,
                    hasCloseFriends = hasCf,
                    latestTimestampMs = sortedSlides.maxOfOrNull { it.createdAt?.time ?: 0L } ?: 0L
                )
            }.sortedWith(
                compareByDescending<StoryUserGroup> { it.authorId == myUid }
                    .thenByDescending { it.hasUnseen }
                    .thenByDescending { it.latestTimestampMs }
            )

            Result.success(grouped)
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "getActiveStoryGroups failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun getActiveStories(): Result<List<StoryDto>> {
        return getActiveStoryGroups().map { groups -> groups.flatMap { it.stories } }
    }

    suspend fun getStoryById(storyId: String): Result<StoryDto> {
        if (storyId.isBlank()) return Result.failure(IllegalArgumentException("Invalid story ID"))
        return try {
            val myUid = currentUserId
            val snap = firestore.collection("stories").document(storyId).get().await()
            if (!snap.exists()) return Result.failure(NoSuchElementException("This story is no longer available"))
            val story = snap.toObject(StoryDto::class.java)
                ?: return Result.failure(NoSuchElementException("Story unavailable"))
            val nowMs = System.currentTimeMillis()
            val exp = story.expiresAt?.time ?: Long.MAX_VALUE
            if (story.authorId != myUid && (story.isArchived || exp <= nowMs)) {
                return Result.failure(IllegalStateException("This story has expired or been deleted"))
            }
            if (myUid != null && story.authorId != myUid) {
                if (story.hiddenFrom.contains(myUid) || isBlockedEitherWay(myUid, story.authorId)) {
                    return Result.failure(SecurityException("You do not have permission to view this story"))
                }
                if (story.audience == StoryAudienceType.CLOSE_FRIENDS.wireValue && !isCloseFriendOf(story.authorId, myUid)) {
                    return Result.failure(SecurityException("This story is restricted to Close Friends"))
                }
                val isFollower = getFollowingSet(myUid).contains(story.authorId)
                if ((story.audience == StoryAudienceType.FOLLOWERS.wireValue || isAuthorPrivate(story.authorId)) && !isFollower) {
                    return Result.failure(SecurityException("This story is restricted to followers"))
                }
            }
            Result.success(story)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchMentionCandidates(query: String): Result<List<UserDto>> {
        val myUid = currentUserId ?: return Result.success(emptyList())
        return try {
            val clean = query.trim().lowercase().removePrefix("@")
            val following = getFollowingSet(myUid)
            val snap = firestore.collection("users").limit(60).get().await()
            val users = snap.documents.mapNotNull { doc ->
                doc.toObject(UserDto::class.java)?.let { u ->
                    if (u.uid.isBlank()) u.copy(uid = doc.id) else u
                }
            }.filter { u ->
                u.uid != myUid && (
                    clean.isEmpty() ||
                        u.username.lowercase().contains(clean) ||
                        u.name.lowercase().contains(clean)
                )
            }.sortedWith(
                compareByDescending<UserDto> { following.contains(it.uid) }
                    .thenBy { it.username.lowercase() }
            ).take(20)
            Result.success(users)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun validateMentionPermission(targetUid: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (targetUid.isBlank() || targetUid == myUid) {
            return Result.failure(IllegalArgumentException("Invalid mention user"))
        }
        return try {
            if (isBlockedEitherWay(myUid, targetUid)) {
                return Result.failure(IllegalStateException("Cannot mention a blocked user"))
            }
            val userDoc = firestore.collection("users").document(targetUid).get().await()
            if (!userDoc.exists()) {
                return Result.failure(NoSuchElementException("Mentioned account no longer exists"))
            }
            val perm = userDoc.getString("storyMentionPermission") ?: "everyone"
            when (perm) {
                "nobody" -> Result.failure(IllegalStateException("This user does not allow Story mentions"))
                "following" -> {
                    val followsMe = firestore.collection("following").document(targetUid)
                        .collection("userFollowing").document(myUid).get().await().exists()
                    if (!followsMe) {
                        Result.failure(IllegalStateException("Only people this user follows can mention them"))
                    } else Result.success(Unit)
                }
                else -> Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun publishStorySlides(
        slides: List<StorySlideDraft>,
        audience: StoryAudienceType = StoryAudienceType.EVERYONE,
        hiddenFrom: List<String> = emptyList(),
        replyPermission: String = "everyone",
        allowSharing: Boolean = true
    ): Result<List<StoryDto>> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("User not authenticated"))
        val uid = user.uid
        if (slides.isEmpty()) return Result.failure(IllegalArgumentException("Add at least one slide to publish"))

        return try {
            val userDoc = firestore.collection("users").document(uid).get().await()
            val username = userDoc.getString("username") ?: user.displayName ?: "User"
            val avatar = userDoc.getString("profile_pic") ?: userDoc.getString("profilePic") ?: ""

            // Validate all @mentions before publishing
            val mentionUids = slides.flatMap { slide ->
                slide.stickers.filter { it.type == StoryStickerType.MENTION.wireValue }
                    .mapNotNull { it.mentionedUserId.takeIf { id -> id.isNotBlank() } }
            }.distinct()
            for (targetUid in mentionUids) {
                validateMentionPermission(targetUid).getOrThrow()
            }

            val slideGroupId = "sg_${UUID.randomUUID()}"
            val published = mutableListOf<StoryDto>()

            slides.forEachIndexed { index, draft ->
                val uri = draft.mediaUri ?: throw IllegalArgumentException("Slide ${index + 1} has no media")
                val downloadUrl = storageRepository.uploadFile(uri, "stories/$uid", "story").getOrThrow()

                // Upload any custom image stickers that are local URIs
                val resolvedStickers = draft.stickers.map { sticker ->
                    if (sticker.type == StoryStickerType.CUSTOM_IMAGE.wireValue &&
                        sticker.customImageUrl.startsWith("content://")
                    ) {
                        val uploadedSticker = storageRepository.uploadFile(
                            Uri.parse(sticker.customImageUrl),
                            "stories/$uid/stickers",
                            "stk"
                        ).getOrDefault(sticker.customImageUrl)
                        sticker.copy(customImageUrl = uploadedSticker)
                    } else sticker
                }

                val now = Date()
                val expiresAt = Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
                val docRef = firestore.collection("stories").document()
                val slideMentions = resolvedStickers
                    .filter { it.type == StoryStickerType.MENTION.wireValue && it.mentionedUserId.isNotBlank() }

                val story = StoryDto(
                    id = docRef.id,
                    authorId = uid,
                    authorUsername = username,
                    authorAvatar = avatar,
                    media_url = downloadUrl,
                    mediaUrl = downloadUrl,
                    media_type = draft.mediaType,
                    mediaType = draft.mediaType,
                    caption = draft.caption,
                    music = draft.music,
                    filterName = draft.filterName,
                    textOverlay = draft.textLayers.firstOrNull()?.text.orEmpty(),
                    createdAt = now,
                    expiresAt = expiresAt,
                    audience = audience.wireValue,
                    hiddenFrom = hiddenFrom.distinct(),
                    replyPermission = replyPermission,
                    allowSharing = allowSharing,
                    brightness = draft.brightness,
                    contrast = draft.contrast,
                    saturation = draft.saturation,
                    cropZoom = draft.cropZoom,
                    cropOffsetX = draft.cropOffsetX,
                    cropOffsetY = draft.cropOffsetY,
                    rotationDeg = draft.rotationDeg,
                    fitMode = draft.fitMode,
                    trimStartMs = draft.trimStartMs,
                    trimEndMs = draft.trimEndMs,
                    backgroundHex = draft.backgroundHex,
                    textLayers = draft.textLayers,
                    drawingPaths = draft.drawingPaths,
                    stickers = resolvedStickers,
                    mentionedUserIds = slideMentions.map { it.mentionedUserId }.distinct(),
                    isBoomerang = draft.isBoomerang,
                    musicStartMs = draft.musicStartMs,
                    musicEndMs = draft.musicEndMs,
                    musicVolume = draft.musicVolume,
                    originalAudioVolume = draft.originalAudioVolume,
                    slideGroupId = slideGroupId,
                    slideIndex = index
                )

                val batch = firestore.batch()
                batch.set(docRef, story)
                for (mSticker in slideMentions) {
                    val mRef = docRef.collection("mentions").document(mSticker.id)
                    val record = StoryMentionRecord(
                        mentionId = mSticker.id,
                        storyId = docRef.id,
                        authorId = uid,
                        mentionedUserId = mSticker.mentionedUserId,
                        usernameSnapshot = mSticker.mentionedUsername,
                        displayNameSnapshot = mSticker.mentionedDisplayName,
                        stickerId = mSticker.id,
                        offsetX = mSticker.offsetX,
                        offsetY = mSticker.offsetY,
                        scale = mSticker.scale,
                        rotationDeg = mSticker.rotationDeg,
                        createdAt = now
                    )
                    batch.set(mRef, record)
                }
                batch.commit().await()
                published.add(story)

                // Notify mentioned users in Inbox DM cleanly
                for (mSticker in slideMentions.distinctBy { it.mentionedUserId }) {
                    runCatching {
                        val chatId = chatRepository.getOrCreateChat(mSticker.mentionedUserId).getOrNull()
                        if (!chatId.isNullOrBlank()) {
                            chatRepository.sendMessage(
                                chatId,
                                "@$username mentioned you in their story • Tap to view (story:${docRef.id})"
                            )
                        }
                    }
                }
            }

            Result.success(published)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "publishStorySlides failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun createStory(
        mediaUri: Uri,
        mediaType: String = "image",
        caption: String = "",
        music: MusicDto? = null,
        filterName: String = "normal",
        textOverlay: String = ""
    ): Result<StoryDto> {
        val draft = StorySlideDraft(
            mediaUri = mediaUri,
            mediaType = mediaType,
            caption = caption,
            music = music,
            filterName = filterName
        )
        return publishStorySlides(listOf(draft)).map { it.first() }
    }

    suspend fun recordStoryView(storyId: String) {
        val myUid = currentUserId ?: return
        if (storyId.isBlank()) return
        runCatching {
            val storyRef = firestore.collection("stories").document(storyId)
            val storyDoc = storyRef.get().await()
            if (storyDoc.getString("authorId") == myUid) return

            val userDoc = firestore.collection("users").document(myUid).get().await()
            val username = userDoc.getString("username") ?: "dj"
            val name = userDoc.getString("name") ?: username
            val avatar = userDoc.getString("profile_pic") ?: userDoc.getString("profilePic") ?: ""

            storyRef.collection("views").document(myUid).set(
                mapOf(
                    "uid" to myUid,
                    "username" to username,
                    "displayName" to name,
                    "avatar" to avatar,
                    "viewedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
            storyRef.update(
                mapOf(
                    "viewers" to FieldValue.arrayUnion(myUid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun toggleStoryLike(storyId: String, currentlyLiked: Boolean): Result<Boolean> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        return try {
            val storyRef = firestore.collection("stories").document(storyId)
            storyRef.update(
                mapOf(
                    "likedBy" to if (currentlyLiked) FieldValue.arrayRemove(myUid) else FieldValue.arrayUnion(myUid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            storyRef.collection("views").document(myUid).set(
                mapOf("uid" to myUid, "liked" to !currentlyLiked),
                SetOptions.merge()
            ).await()
            Result.success(!currentlyLiked)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendStoryReaction(storyId: String, emoji: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        return try {
            val storyRef = firestore.collection("stories").document(storyId)
            storyRef.collection("views").document(myUid).set(
                mapOf("uid" to myUid, "reactionEmoji" to emoji),
                SetOptions.merge()
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendStoryReply(story: StoryDto, replyText: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        val trimmed = replyText.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Reply cannot be empty"))
        if (story.replyPermission == "off") {
            return Result.failure(IllegalStateException("Replies are turned off for this story"))
        }
        return try {
            if (isBlockedEitherWay(myUid, story.authorId)) {
                return Result.failure(IllegalStateException("Cannot reply to this user"))
            }
            val chatId = chatRepository.getOrCreateChat(story.authorId).getOrThrow()
            chatRepository.sendMessage(chatId, "Replied to your story: $trimmed").getOrThrow()
            firestore.collection("storyReplies").add(
                mapOf(
                    "storyId" to story.id,
                    "storyAuthorId" to story.authorId,
                    "authorId" to myUid,
                    "text" to trimmed,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitStickerResponse(
        storyId: String,
        sticker: StorySticker,
        selectedOptionIndex: Int = -1,
        textResponse: String = "",
        sliderValue: Float = 0f
    ): Result<StoryStickerResponse> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        return try {
            val userDoc = firestore.collection("users").document(myUid).get().await()
            val username = userDoc.getString("username") ?: "dj"
            val avatar = userDoc.getString("profile_pic") ?: userDoc.getString("profilePic") ?: ""

            val isSinglePerUser = sticker.type in setOf(
                StoryStickerType.POLL.wireValue,
                StoryStickerType.QUIZ.wireValue,
                StoryStickerType.EMOJI_SLIDER.wireValue
            )
            val docId = if (isSinglePerUser) "${sticker.id}_$myUid" else UUID.randomUUID().toString()
            val respRef = firestore.collection("stories").document(storyId)
                .collection("responses").document(docId)

            if (isSinglePerUser && respRef.get().await().exists()) {
                return Result.failure(IllegalStateException("You have already responded to this sticker"))
            }

            val payload = StoryStickerResponse(
                id = docId,
                storyId = storyId,
                stickerId = sticker.id,
                stickerType = sticker.type,
                responderUid = myUid,
                responderUsername = username,
                responderAvatar = avatar,
                selectedOptionIndex = selectedOptionIndex,
                textResponse = textResponse.trim(),
                sliderValue = sliderValue,
                createdAt = Date()
            )
            respRef.set(payload).await()
            Result.success(payload)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getStickerResponses(storyId: String): Result<List<StoryStickerResponse>> {
        return try {
            val snap = firestore.collection("stories").document(storyId)
                .collection("responses").get().await()
            Result.success(snap.toObjects(StoryStickerResponse::class.java))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getStoryInsights(storyId: String): Result<StoryInsightsSummary> {
        return try {
            val storySnap = firestore.collection("stories").document(storyId).get().await()
            val story = storySnap.toObject(StoryDto::class.java)
            val viewsSnap = firestore.collection("stories").document(storyId).collection("views").get().await()
            val subViewers = viewsSnap.toObjects(StoryViewerRecord::class.java)
            val byUid = linkedMapOf<String, StoryViewerRecord>()
            subViewers.forEach { if (it.uid.isNotBlank()) byUid[it.uid] = it }

            // Resolve any viewer UIDs from story.viewers that lack a views subcollection doc
            val missingUids = story?.viewers.orEmpty().filter { it.isNotBlank() && !byUid.containsKey(it) && it != story?.authorId }
            for (uid in missingUids.take(30)) {
                val uDoc = runCatching { firestore.collection("users").document(uid).get().await() }.getOrNull()
                val uname = uDoc?.getString("username")?.ifBlank { uid.take(8) } ?: uid.take(8)
                val avatar = uDoc?.getString("profile_pic") ?: uDoc?.getString("profilePic") ?: ""
                byUid[uid] = StoryViewerRecord(
                    uid = uid,
                    username = uname,
                    avatar = avatar,
                    liked = story?.likedBy?.contains(uid) == true
                )
            }
            val viewers = byUid.values.filter { it.uid != story?.authorId }
            val responses = getStickerResponses(storyId).getOrDefault(emptyList())
            val repliesCount = runCatching {
                firestore.collection("storyReplies").whereEqualTo("storyId", storyId).get().await().size()
            }.getOrDefault(0)

            Result.success(
                StoryInsightsSummary(
                    totalViews = maxOf(viewers.size, story?.viewers?.count { it != story.authorId } ?: 0),
                    uniqueViewers = viewers.map { it.uid }.distinct().size,
                    likesCount = story?.likedBy?.size ?: viewers.count { it.liked },
                    reactionsCount = viewers.count { it.reactionEmoji.isNotBlank() },
                    repliesCount = repliesCount,
                    stickerResponseCount = responses.size,
                    viewers = viewers.sortedByDescending { it.viewedAt?.time ?: 0L },
                    responsesBySticker = responses.groupBy { it.stickerId }
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteStory(storyId: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        return try {
            val ref = firestore.collection("stories").document(storyId)
            val snap = ref.get().await()
            if (snap.exists() && snap.getString("authorId") != myUid) {
                return Result.failure(SecurityException("Only the story owner can delete this story"))
            }
            ref.delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getArchivedStories(): Result<List<StoryDto>> {
        val myUid = currentUserId ?: return Result.success(emptyList())
        return try {
            val snap = firestore.collection("stories")
                .whereEqualTo("authorId", myUid)
                .limit(100)
                .get()
                .await()
            val list = snap.toObjects(StoryDto::class.java)
                .sortedByDescending { it.createdAt?.time ?: 0L }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getCloseFriends(): Result<List<UserDto>> {
        val myUid = currentUserId ?: return Result.success(emptyList())
        return try {
            val snap = firestore.collection("users").document(myUid).collection("closeFriends").get().await()
            val users = snap.documents.mapNotNull { doc ->
                UserDto(
                    uid = doc.id,
                    username = doc.getString("username") ?: "",
                    name = doc.getString("displayName") ?: "",
                    profilePic = doc.getString("avatar") ?: ""
                )
            }
            Result.success(users)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addCloseFriend(user: UserDto): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("Not authenticated"))
        return try {
            firestore.collection("users").document(myUid)
                .collection("closeFriends").document(user.uid)
                .set(
                    mapOf(
                        "uid" to user.uid,
                        "username" to user.username,
                        "displayName" to user.name,
                        "avatar" to (user.profilePic ?: ""),
                        "addedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeCloseFriend(targetUid: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("Not authenticated"))
        return try {
            firestore.collection("users").document(myUid)
                .collection("closeFriends").document(targetUid).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getHighlights(ownerUid: String): Result<List<StoryHighlightDto>> {
        if (ownerUid.isBlank()) return Result.success(emptyList())
        return try {
            val snap = firestore.collection("storyHighlights")
                .whereEqualTo("ownerId", ownerUid)
                .get()
                .await()
            val list = snap.toObjects(StoryHighlightDto::class.java).sortedBy { it.orderIndex }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createHighlight(title: String, coverUrl: String, storyIds: List<String>): Result<StoryHighlightDto> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("Not authenticated"))
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Highlight title required"))
        return try {
            val ref = firestore.collection("storyHighlights").document()
            val dto = StoryHighlightDto(
                id = ref.id,
                ownerId = myUid,
                title = cleanTitle,
                coverUrl = coverUrl,
                storyIds = storyIds.distinct(),
                orderIndex = 0,
                createdAt = Date(),
                updatedAt = Date()
            )
            ref.set(dto).await()
            Result.success(dto)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateHighlight(highlightId: String, title: String, storyIds: List<String>, orderIndex: Int): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("Not authenticated"))
        return try {
            val ref = firestore.collection("storyHighlights").document(highlightId)
            val snap = ref.get().await()
            if (snap.exists() && snap.getString("ownerId") != myUid) {
                return Result.failure(SecurityException("Only owner can edit highlight"))
            }
            ref.update(
                mapOf(
                    "title" to title.trim(),
                    "storyIds" to storyIds.distinct(),
                    "orderIndex" to orderIndex,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteHighlight(highlightId: String): Result<Unit> {
        return try {
            firestore.collection("storyHighlights").document(highlightId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveStoryToGallery(context: Context, mediaUrl: String, isVideo: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = URL(mediaUrl).openStream().use { it.readBytes() }
                val mime = if (isVideo) "video/mp4" else "image/jpeg"
                val ext = if (isVideo) "mp4" else "jpg"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "deckknob_story_${System.currentTimeMillis()}.$ext")
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES)
                    }
                }
                val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val uri = context.contentResolver.insert(collection, values)
                    ?: throw IllegalStateException("Cannot allocate MediaStore item")
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
