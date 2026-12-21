package com.deckknob.app.data.repository

import com.deckknob.app.BuildConfig
import com.deckknob.app.data.model.BatchAddMembersResult
import com.deckknob.app.data.model.ChatDto
import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.GroupMediaDto
import com.deckknob.app.data.model.GroupMemberDto
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.ui.chat.ExpiryOption
import com.deckknob.app.ui.chat.MediaExpiryHelper
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val authRepository: AuthRepository
) {
    companion object {
        const val MAX_GROUP_MEMBERS = 500
    }

    val currentUserId: String?
        get() = auth.currentUser?.uid

    private val userProfileCache = ConcurrentHashMap<String, UserDto>()
    private val _profileCacheFlow = MutableStateFlow<Map<String, UserDto>>(emptyMap())
    val profileCache: StateFlow<Map<String, UserDto>> = _profileCacheFlow.asStateFlow()

    fun getChatId(uid1: String, uid2: String): String {
        require(uid1.isNotBlank() && uid2.isNotBlank()) { "User IDs must not be blank" }
        require(uid1 != uid2) { "Cannot chat with yourself" }
        return if (uid1 < uid2) "${uid1}_${uid2}" else "${uid2}_${uid1}"
    }

    suspend fun getOrCreateChat(targetUid: String): Result<String> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (targetUid.isBlank()) return Result.failure(IllegalArgumentException("Target user ID cannot be blank"))
        if (targetUid == myUid) return Result.failure(IllegalArgumentException("Cannot chat with yourself"))

        return try {
            val chatId = getChatId(myUid, targetUid)
            val chatRef = firestore.collection("chats").document(chatId)

            // Canonicalize participants array deterministically (minUid, maxUid)
            // Ensures strict index-insensitive match and eliminates order mismatch 403s
            val sortedParticipants = if (myUid < targetUid) listOf(myUid, targetUid) else listOf(targetUid, myUid)

            val data = hashMapOf(
                "type" to "direct",
                "participants" to sortedParticipants,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            chatRef.set(data, SetOptions.merge()).await()
            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "getOrCreateChat ready: chatId=$chatId")
            Result.success(chatId)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "getOrCreateChat failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun createGroup(
        name: String,
        description: String? = null,
        imageUrl: String? = null,
        initialMembers: List<String>
    ): Result<String> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return Result.failure(IllegalArgumentException("Group name cannot be empty"))
        if (trimmedName.length > 100) return Result.failure(IllegalArgumentException("Group name too long (max 100 chars)"))

        val participants = (initialMembers + myUid).filter { it.isNotBlank() }.distinct()
        if (participants.size < 2) {
            return Result.failure(IllegalArgumentException("Please select at least 1 other member to create a group"))
        }
        if (participants.size > MAX_GROUP_MEMBERS) {
            return Result.failure(IllegalArgumentException("Groups currently support up to $MAX_GROUP_MEMBERS members"))
        }

        return try {
            val groupId = "group_${UUID.randomUUID()}"
            val groupRef = firestore.collection("chats").document(groupId)

            val data = hashMapOf(
                "type" to "group",
                "name" to trimmedName,
                "description" to (description?.trim()?.ifBlank { null }),
                "imageUrl" to (imageUrl?.trim()?.ifBlank { null }),
                "ownerId" to myUid,
                "adminIds" to listOf(myUid),
                "participants" to participants,
                "memberCount" to participants.size,
                "lastMessage" to "Group created",
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "lastSenderId" to myUid,
                "readBy" to listOf(myUid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            groupRef.set(data).await()
            writeGroupMemberDocsBatch(
                groupId = groupId,
                uids = participants,
                ownerUid = myUid,
                adminUids = setOf(myUid),
                addedByUid = myUid
            )
            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "createGroup created: groupId=$groupId, name=$trimmedName, members=${participants.size}")
            Result.success(groupId)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "createGroup failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun getChatDetails(chatId: String): Result<ChatDto> {
        if (chatId.isBlank()) return Result.failure(IllegalArgumentException("Chat ID cannot be blank"))
        return try {
            val doc = firestore.collection("chats").document(chatId).get().await()
            if (!doc.exists()) return Result.failure(NoSuchElementException("Conversation not found"))

            @Suppress("UNCHECKED_CAST")
            val participants = (doc.get("participants") as? List<String>) ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val adminIds = (doc.get("adminIds") as? List<String>) ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val readBy = (doc.get("readBy") as? List<String>) ?: emptyList()

            val chat = ChatDto(
                id = doc.id,
                type = doc.getString("type") ?: "direct",
                name = doc.getString("name"),
                description = doc.getString("description"),
                imageUrl = doc.getString("imageUrl"),
                ownerId = doc.getString("ownerId"),
                adminIds = adminIds,
                memberCount = doc.getLong("memberCount")?.toInt() ?: participants.size,
                participants = participants,
                lastMessage = doc.getString("lastMessage"),
                lastMessageAt = doc.getTimestamp("lastMessageAt"),
                lastSenderId = doc.getString("lastSenderId"),
                readBy = readBy
            )
            Result.success(chat)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeChat(chatId: String): Flow<ChatDto?> = callbackFlow {
        if (chatId.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val listener = firestore.collection("chats")
            .document(chatId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "observeChat error for $chatId: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val participants = (snapshot.get("participants") as? List<String>) ?: emptyList()
                    @Suppress("UNCHECKED_CAST")
                    val adminIds = (snapshot.get("adminIds") as? List<String>) ?: emptyList()
                    @Suppress("UNCHECKED_CAST")
                    val readBy = (snapshot.get("readBy") as? List<String>) ?: emptyList()

                    val chat = ChatDto(
                        id = snapshot.id,
                        type = snapshot.getString("type") ?: "direct",
                        name = snapshot.getString("name"),
                        description = snapshot.getString("description"),
                        imageUrl = snapshot.getString("imageUrl"),
                        ownerId = snapshot.getString("ownerId"),
                        adminIds = adminIds,
                        memberCount = snapshot.getLong("memberCount")?.toInt() ?: participants.size,
                        participants = participants,
                        lastMessage = snapshot.getString("lastMessage"),
                        lastMessageAt = snapshot.getTimestamp("lastMessageAt"),
                        lastSenderId = snapshot.getString("lastSenderId"),
                        readBy = readBy
                    )
                    trySend(chat)
                } else {
                    trySend(null)
                }
            }
        awaitClose { listener.remove() }
    }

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

    private suspend fun writeGroupMemberDocsBatch(
        groupId: String,
        uids: List<String>,
        ownerUid: String?,
        adminUids: Set<String>,
        addedByUid: String
    ) {
        val membersColl = firestore.collection("chats").document(groupId).collection("members")
        for (chunk in uids.distinct().chunked(450)) {
            val profiles = resolveParticipantProfiles(chunk)
            val batch = firestore.batch()
            for (uid in chunk) {
                val profile = profiles[uid]
                val role = when {
                    uid == ownerUid -> "owner"
                    adminUids.contains(uid) -> "admin"
                    else -> "member"
                }
                val memberData = hashMapOf<String, Any?>(
                    "uid" to uid,
                    "role" to role,
                    "addedByUid" to addedByUid,
                    "joinedAt" to FieldValue.serverTimestamp(),
                    "displayName" to (profile?.name?.ifBlank { profile.username } ?: profile?.username ?: ""),
                    "username" to (profile?.username ?: ""),
                    "profilePic" to (profile?.profilePic ?: "")
                )
                batch.set(membersColl.document(uid), memberData, SetOptions.merge())
            }
            batch.commit().await()
        }
    }

    /**
     * Idempotently backfills `chats/{groupId}/members/{uid}` for legacy groups
     * without removing legacy `participants` / `adminIds` fields.
     */
    suspend fun migrateLegacyGroupMembersIfNeeded(groupId: String): Result<Int> {
        if (groupId.isBlank()) return Result.success(0)
        return try {
            val groupRef = firestore.collection("chats").document(groupId)
            val existingSnap = groupRef.collection("members").limit(1).get().await()
            if (!existingSnap.isEmpty) {
                return Result.success(0)
            }
            val groupDoc = groupRef.get().await()
            if (!groupDoc.exists() || groupDoc.getString("type") != "group") {
                return Result.success(0)
            }
            @Suppress("UNCHECKED_CAST")
            val participants = (groupDoc.get("participants") as? List<String>) ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val adminIds = (groupDoc.get("adminIds") as? List<String>)?.toSet() ?: emptySet()
            val ownerId = groupDoc.getString("ownerId")
            if (participants.isEmpty()) return Result.success(0)

            writeGroupMemberDocsBatch(
                groupId = groupId,
                uids = participants,
                ownerUid = ownerId,
                adminUids = adminIds,
                addedByUid = ownerId ?: (currentUserId ?: "")
            )
            Result.success(participants.distinct().size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addGroupMembers(groupId: String, newMemberUids: List<String>): Result<Unit> {
        return addGroupMembersBatch(groupId, newMemberUids).map { Unit }
    }

    suspend fun addGroupMembersBatch(groupId: String, newMemberUids: List<String>): Result<BatchAddMembersResult> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (groupId.isBlank() || newMemberUids.isEmpty()) {
            return Result.success(BatchAddMembersResult())
        }

        return try {
            val groupRef = firestore.collection("chats").document(groupId)
            val doc = groupRef.get().await()
            if (!doc.exists()) return Result.failure(NoSuchElementException("Group not found"))

            @Suppress("UNCHECKED_CAST")
            val adminIds = (doc.get("adminIds") as? List<String>) ?: emptyList()
            val ownerId = doc.getString("ownerId")
            if (!adminIds.contains(myUid) && ownerId != myUid) {
                return Result.failure(IllegalStateException("Only group admins can add members"))
            }

            @Suppress("UNCHECKED_CAST")
            val currentParticipants = (doc.get("participants") as? List<String>) ?: emptyList()
            val existingSet = currentParticipants.toSet()
            val distinctCandidates = newMemberUids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            val skippedExisting = distinctCandidates.count { existingSet.contains(it) }
            val nonExisting = distinctCandidates.filterNot { existingSet.contains(it) }

            val allowedToAdd = mutableListOf<String>()
            var blockedCount = 0
            for (candidateUid in nonExisting) {
                if (isBlockedEitherWay(myUid, candidateUid)) {
                    blockedCount++
                } else {
                    allowedToAdd.add(candidateUid)
                }
            }

            if (allowedToAdd.isEmpty()) {
                return Result.success(
                    BatchAddMembersResult(
                        addedCount = 0,
                        skippedExistingCount = skippedExisting,
                        blockedCount = blockedCount
                    )
                )
            }

            val currentCount = (doc.getLong("memberCount")?.toInt() ?: currentParticipants.size)
            if (currentCount + allowedToAdd.size > MAX_GROUP_MEMBERS) {
                return Result.failure(
                    IllegalStateException("Group limit reached: max $MAX_GROUP_MEMBERS members supported")
                )
            }

            val failedUids = mutableListOf<String>()
            val succeededUids = mutableListOf<String>()
            for (chunk in allowedToAdd.chunked(450)) {
                try {
                    writeGroupMemberDocsBatch(
                        groupId = groupId,
                        uids = chunk,
                        ownerUid = ownerId,
                        adminUids = adminIds.toSet(),
                        addedByUid = myUid
                    )
                    succeededUids.addAll(chunk)
                } catch (_: Exception) {
                    failedUids.addAll(chunk)
                }
            }

            if (succeededUids.isNotEmpty()) {
                groupRef.update(
                    mapOf(
                        "participants" to FieldValue.arrayUnion(*succeededUids.toTypedArray()),
                        "memberCount" to FieldValue.increment(succeededUids.size.toLong()),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Added ${succeededUids.size} members to group $groupId (skipped=$skippedExisting, blocked=$blockedCount)")
            Result.success(
                BatchAddMembersResult(
                    addedCount = succeededUids.size,
                    skippedExistingCount = skippedExisting,
                    blockedCount = blockedCount,
                    failedUids = failedUids
                )
            )
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "addGroupMembersBatch failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun getGroupMembersPage(
        groupId: String,
        limit: Long = 25,
        startAfter: DocumentSnapshot? = null
    ): Result<Pair<List<GroupMemberDto>, DocumentSnapshot?>> {
        if (groupId.isBlank()) return Result.success(emptyList<GroupMemberDto>() to null)
        return try {
            var query = firestore.collection("chats")
                .document(groupId)
                .collection("members")
                .orderBy("joinedAt", Query.Direction.ASCENDING)
                .limit(limit)
            if (startAfter != null) {
                query = query.startAfter(startAfter)
            }
            val snap = query.get().await()
            val subcollectionMembers = snap.documents.mapNotNull { doc ->
                doc.toObject(GroupMemberDto::class.java)?.let { m ->
                    if (m.uid.isBlank()) m.copy(uid = doc.id) else m
                }
            }
            if (subcollectionMembers.isNotEmpty() || startAfter != null) {
                Result.success(subcollectionMembers to snap.documents.lastOrNull())
            } else {
                // Backward-compatible hydration for legacy groups without /members subcollection
                val groupDoc = firestore.collection("chats").document(groupId).get().await()
                @Suppress("UNCHECKED_CAST")
                val participants = (groupDoc.get("participants") as? List<String>) ?: emptyList()
                @Suppress("UNCHECKED_CAST")
                val adminIds = (groupDoc.get("adminIds") as? List<String>)?.toSet() ?: emptySet()
                val ownerId = groupDoc.getString("ownerId")
                val legacyMembers = participants.take(limit.toInt()).map { uid ->
                    val profile = getOtherUser(uid)
                    GroupMemberDto(
                        uid = uid,
                        role = when {
                            uid == ownerId -> "owner"
                            adminIds.contains(uid) -> "admin"
                            else -> "member"
                        },
                        displayName = profile?.name?.ifBlank { profile.username } ?: profile?.username ?: "Member",
                        username = profile?.username ?: "",
                        profilePic = profile?.profilePic ?: ""
                    )
                }
                Result.success(legacyMembers to null)
            }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "getGroupMembersPage failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun removeGroupMember(groupId: String, targetUid: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (groupId.isBlank() || targetUid.isBlank()) return Result.failure(IllegalArgumentException("Invalid IDs"))

        return try {
            val groupRef = firestore.collection("chats").document(groupId)
            val doc = groupRef.get().await()
            if (!doc.exists()) return Result.failure(NoSuchElementException("Group not found"))

            val ownerId = doc.getString("ownerId")
            if (targetUid == ownerId) {
                return Result.failure(IllegalStateException("The group owner cannot be removed"))
            }

            @Suppress("UNCHECKED_CAST")
            val adminIds = (doc.get("adminIds") as? List<String>) ?: emptyList()
            if (!adminIds.contains(myUid)) {
                return Result.failure(IllegalStateException("Only group admins can remove members"))
            }

            groupRef.update(
                mapOf(
                    "participants" to FieldValue.arrayRemove(targetUid),
                    "adminIds" to FieldValue.arrayRemove(targetUid),
                    "memberCount" to FieldValue.increment(-1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching { groupRef.collection("members").document(targetUid).delete().await() }
            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Removed member $targetUid from group $groupId")
            Result.success(Unit)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "removeGroupMember failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun leaveGroup(groupId: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (groupId.isBlank()) return Result.failure(IllegalArgumentException("Invalid group ID"))

        return try {
            val groupRef = firestore.collection("chats").document(groupId)
            val doc = groupRef.get().await()
            if (!doc.exists()) return Result.failure(NoSuchElementException("Group not found"))

            val ownerId = doc.getString("ownerId")
            if (myUid == ownerId) {
                return Result.failure(IllegalStateException("Group owner must transfer ownership before leaving the group"))
            }

            groupRef.update(
                mapOf(
                    "participants" to FieldValue.arrayRemove(myUid),
                    "memberCount" to FieldValue.increment(-1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching { groupRef.collection("members").document(myUid).delete().await() }
            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "User $myUid left group $groupId")
            Result.success(Unit)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "leaveGroup failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun updateGroupInfo(groupId: String, name: String, description: String?): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return Result.failure(IllegalArgumentException("Group name cannot be empty"))

        return try {
            val groupRef = firestore.collection("chats").document(groupId)
            val doc = groupRef.get().await()
            if (!doc.exists()) return Result.failure(NoSuchElementException("Group not found"))

            @Suppress("UNCHECKED_CAST")
            val adminIds = (doc.get("adminIds") as? List<String>) ?: emptyList()
            if (!adminIds.contains(myUid)) {
                return Result.failure(IllegalStateException("Only group admins can update group information"))
            }

            groupRef.update(
                mapOf(
                    "name" to trimmedName,
                    "description" to (description?.trim()?.ifBlank { null }),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Updated group info for $groupId: name=$trimmedName")
            Result.success(Unit)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "updateGroupInfo failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun transferOwnership(groupId: String, newOwnerUid: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (groupId.isBlank() || newOwnerUid.isBlank()) return Result.failure(IllegalArgumentException("Invalid IDs"))

        return try {
            val groupRef = firestore.collection("chats").document(groupId)
            val doc = groupRef.get().await()
            if (!doc.exists()) return Result.failure(NoSuchElementException("Group not found"))

            val ownerId = doc.getString("ownerId")
            if (myUid != ownerId) {
                return Result.failure(IllegalStateException("Only the current owner can transfer ownership"))
            }

            @Suppress("UNCHECKED_CAST")
            val adminIds = (doc.get("adminIds") as? List<String>) ?: emptyList()
            val updatedAdminIds = (adminIds + newOwnerUid).distinct()

            groupRef.update(
                mapOf(
                    "ownerId" to newOwnerUid,
                    "adminIds" to updatedAdminIds,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Transferred ownership of $groupId to $newOwnerUid")
            Result.success(Unit)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "transferOwnership failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    fun observeMessages(chatId: String): Flow<List<ChatMessageDto>> = callbackFlow {
        if (chatId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val listener = firestore.collection("chats")
            .document(chatId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "observeMessages error for $chatId: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val messages = snapshot.documents.mapNotNull { doc ->
                        @Suppress("UNCHECKED_CAST")
                        val openedList = (doc.get("openedByUids") as? List<String>) ?: emptyList()
                        ChatMessageDto(
                            id = doc.id,
                            senderId = doc.getString("senderId") ?: "",
                            senderName = doc.getString("senderName"),
                            senderAvatar = doc.getString("senderAvatar"),
                            text = doc.getString("text") ?: "",
                            createdAt = doc.getTimestamp("createdAt"),
                            messageType = doc.getString("messageType") ?: "text",
                            mediaId = doc.getString("mediaId") ?: "",
                            mediaUrl = doc.getString("mediaUrl") ?: "",
                            thumbnailUrl = doc.getString("thumbnailUrl") ?: "",
                            caption = doc.getString("caption") ?: "",
                            mimeType = doc.getString("mimeType") ?: "",
                            fileSizeBytes = doc.getLong("fileSizeBytes") ?: 0L,
                            width = doc.getLong("width")?.toInt() ?: 0,
                            height = doc.getLong("height")?.toInt() ?: 0,
                            durationMs = doc.getLong("durationMs") ?: 0L,
                            expiryMode = doc.getString("expiryMode") ?: "none",
                            expiresAt = doc.getTimestamp("expiresAt"),
                            expiryDurationSeconds = doc.getLong("expiryDurationSeconds") ?: 0L,
                            firstOpenedAt = doc.getTimestamp("firstOpenedAt"),
                            consumed = doc.getBoolean("consumed") ?: false,
                            openedByUids = openedList
                        )
                    }
                    trySend(messages)
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendMessage(chatId: String, text: String): Result<String> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty"))
        if (chatId.isBlank()) return Result.failure(IllegalArgumentException("Chat ID cannot be blank"))

        return try {
            // Include sender profile metadata for groups and rich previews
            val myProfile = authRepository.fetchUserProfile(myUid)
            val senderName = myProfile?.name?.ifBlank { myProfile.username } ?: myProfile?.username

            val messageData = hashMapOf(
                "senderId" to myUid,
                "senderName" to senderName,
                "senderAvatar" to myProfile?.profilePic,
                "text" to trimmed,
                "createdAt" to FieldValue.serverTimestamp()
            )
            val msgRef = firestore.collection("chats")
                .document(chatId)
                .collection("messages")
                .add(messageData)
                .await()

            val chatRef = firestore.collection("chats").document(chatId)
            chatRef.update(
                mapOf(
                    "lastMessage" to trimmed,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "lastSenderId" to myUid,
                    "readBy" to listOf(myUid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Message dispatched in chat $chatId: msgId=${msgRef.id}")
            Result.success(msgRef.id)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "sendMessage failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Sends an image, video, or GIF message to a group chat, storing full media
     * metadata in `chats/{groupId}/media/{mediaId}` and withholding raw URLs from
     * `messages/{messageId}` when `view_once` or `after_open` is selected.
     */
    suspend fun sendGroupMediaMessage(
        groupId: String,
        messageType: String,
        mediaUrl: String,
        thumbnailUrl: String = "",
        storagePath: String = "",
        mimeType: String = "",
        fileSizeBytes: Long = 0L,
        width: Int = 0,
        height: Int = 0,
        durationMs: Long = 0L,
        caption: String = "",
        expiryOption: ExpiryOption = ExpiryOption.NONE,
        includeMediaDoc: Boolean = true
    ): Result<String> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (expiryOption.requiresTrustedBackend && !BuildConfig.ENABLE_PRIVATE_DISAPPEARING_MEDIA) {
            return Result.failure(
                IllegalStateException("View Once and After Open media are disabled until the trusted Blaze private-media backend is active.")
            )
        }
        if (groupId.isBlank() || mediaUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid groupId or mediaUrl"))
        }

        return try {
            val myProfile = authRepository.fetchUserProfile(myUid)
            val senderName = myProfile?.name?.ifBlank { myProfile.username } ?: myProfile?.username
            val cleanCaption = caption.trim().take(500)
            val previewText = MediaExpiryHelper.previewTextForMessageType(
                messageType = messageType,
                expiryMode = expiryOption.wireMode,
                caption = cleanCaption
            )

            val chatRef = firestore.collection("chats").document(groupId)
            val msgRef = chatRef.collection("messages").document()
            val mediaRef = chatRef.collection("media").document()

            val expiresAt: Timestamp? = if (expiryOption.wireMode == "after_send" && expiryOption.durationSeconds > 0L) {
                Timestamp(Date(System.currentTimeMillis() + expiryOption.durationSeconds * 1000L))
            } else {
                null
            }

            // Do not expose raw URL on the message document for view_once / after_open media
            val hideUrlInMessageDoc = expiryOption.wireMode == "view_once" || expiryOption.wireMode == "after_open"

            val mediaData = hashMapOf<String, Any?>(
                "id" to mediaRef.id,
                "messageId" to msgRef.id,
                "groupId" to groupId,
                "senderUid" to myUid,
                "mediaType" to messageType,
                "mediaUrl" to mediaUrl,
                "thumbnailUrl" to thumbnailUrl.ifBlank { if (messageType != "video") mediaUrl else "" },
                "storagePath" to storagePath,
                "mimeType" to mimeType,
                "fileSizeBytes" to fileSizeBytes,
                "width" to width,
                "height" to height,
                "durationMs" to durationMs,
                "caption" to cleanCaption,
                "expiryMode" to expiryOption.wireMode,
                "expiresAt" to expiresAt,
                "expiryDurationSeconds" to expiryOption.durationSeconds,
                "consumed" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )

            val msgData = hashMapOf<String, Any?>(
                "senderId" to myUid,
                "senderName" to senderName,
                "senderAvatar" to myProfile?.profilePic,
                "text" to previewText,
                "messageType" to messageType,
                "mediaId" to if (includeMediaDoc) mediaRef.id else "",
                "mediaUrl" to if (hideUrlInMessageDoc) "" else mediaUrl,
                "thumbnailUrl" to if (hideUrlInMessageDoc) "" else thumbnailUrl.ifBlank { if (messageType != "video") mediaUrl else "" },
                "caption" to cleanCaption,
                "mimeType" to mimeType,
                "fileSizeBytes" to fileSizeBytes,
                "width" to width,
                "height" to height,
                "durationMs" to durationMs,
                "expiryMode" to expiryOption.wireMode,
                "expiresAt" to expiresAt,
                "expiryDurationSeconds" to expiryOption.durationSeconds,
                "consumed" to false,
                "openedByUids" to emptyList<String>(),
                "createdAt" to FieldValue.serverTimestamp()
            )

            val batch = firestore.batch()
            if (includeMediaDoc) {
                batch.set(mediaRef, mediaData)
            }
            batch.set(msgRef, msgData)
            batch.update(
                chatRef,
                mapOf(
                    "lastMessage" to previewText,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "lastSenderId" to myUid,
                    "readBy" to listOf(myUid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Media message dispatched in $groupId: type=$messageType, expiry=${expiryOption.wireMode}")
            Result.success(msgRef.id)
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.FIRESTORE, "sendGroupMediaMessage failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Atomically opens a disappearing (`view_once`, `after_open`, or `after_send`) media message
     * inside a Firestore transaction so concurrent view-once opens are race-safe.
     */
    suspend fun openDisappearingMedia(
        groupId: String,
        messageId: String,
        mediaId: String
    ): Result<String> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (groupId.isBlank() || messageId.isBlank() || mediaId.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid media reference"))
        }

        return try {
            val chatRef = firestore.collection("chats").document(groupId)
            val msgRef = chatRef.collection("messages").document(messageId)
            val mediaRef = chatRef.collection("media").document(mediaId)

            val preCheck = msgRef.get().await()
            val mode = preCheck.getString("expiryMode") ?: "none"
            if ((mode == "view_once" || mode == "after_open") && !BuildConfig.ENABLE_PRIVATE_DISAPPEARING_MEDIA) {
                return Result.failure(
                    IllegalStateException("View Once and After Open media require the trusted Blaze backend and are disabled on Spark Free.")
                )
            }

            val resolvedUrl = firestore.runTransaction { tx ->
                val msgSnap = tx.get(msgRef)
                if (!msgSnap.exists()) {
                    throw NoSuchElementException("Message no longer exists")
                }

                val mediaSnap = tx.get(mediaRef)
                if (!mediaSnap.exists()) {
                    throw NoSuchElementException("Media record no longer exists")
                }

                val expiryMode = msgSnap.getString("expiryMode") ?: "none"
                val consumed = (msgSnap.getBoolean("consumed") ?: false) ||
                    (mediaSnap.getBoolean("consumed") ?: false)
                val durationSec = msgSnap.getLong("expiryDurationSeconds") ?: 0L
                val existingExpiry = msgSnap.getTimestamp("expiresAt") ?: mediaSnap.getTimestamp("expiresAt")
                val firstOpenedAt = msgSnap.getTimestamp("firstOpenedAt")
                val nowMs = System.currentTimeMillis()

                if (expiryMode == "view_once" && consumed) {
                    throw IllegalStateException("This view-once media has already been opened")
                }
                if ((expiryMode == "after_open" || expiryMode == "after_send") &&
                    existingExpiry != null && nowMs >= existingExpiry.toDate().time
                ) {
                    throw IllegalStateException("This disappearing media has expired")
                }

                val url = mediaSnap.getString("mediaUrl").orEmpty()
                if (url.isBlank()) {
                    throw NoSuchElementException("Media URL unavailable")
                }

                @Suppress("UNCHECKED_CAST")
                val openedBy = ((msgSnap.get("openedByUids") as? List<String>) ?: emptyList())
                    .toMutableList()
                if (!openedBy.contains(myUid)) {
                    openedBy.add(myUid)
                }

                val updates = hashMapOf<String, Any>(
                    "openedByUids" to openedBy
                )
                if (firstOpenedAt == null) {
                    updates["firstOpenedAt"] = FieldValue.serverTimestamp()
                }
                if (expiryMode == "view_once") {
                    updates["consumed"] = true
                    tx.update(mediaRef, mapOf("consumed" to true, "firstOpenedAt" to FieldValue.serverTimestamp()))
                } else if (expiryMode == "after_open" && existingExpiry == null && durationSec > 0L) {
                    val computedExpiry = Timestamp(Date(nowMs + durationSec * 1000L))
                    updates["expiresAt"] = computedExpiry
                    tx.update(
                        mediaRef,
                        mapOf(
                            "firstOpenedAt" to FieldValue.serverTimestamp(),
                            "expiresAt" to computedExpiry
                        )
                    )
                }
                tx.update(msgRef, updates)
                url
            }.await()

            if (resolvedUrl.isBlank()) {
                Result.failure(NoSuchElementException("Media URL unavailable"))
            } else {
                Result.success(resolvedUrl)
            }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "openDisappearingMedia blocked/failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun getGroupMediaPage(
        groupId: String,
        filterType: String? = null,
        limit: Long = 24,
        startAfter: DocumentSnapshot? = null
    ): Result<Pair<List<GroupMediaDto>, DocumentSnapshot?>> {
        if (groupId.isBlank()) return Result.success(emptyList<GroupMediaDto>() to null)
        return try {
            var query: Query = firestore.collection("chats")
                .document(groupId)
                .collection("media")
            if (!filterType.isNullOrBlank() && filterType != "all") {
                query = if (filterType == "expiring") {
                    query.whereIn("expiryMode", listOf("view_once", "after_open", "after_send"))
                } else {
                    query.whereEqualTo("mediaType", filterType)
                }
            }
            query = query.orderBy("createdAt", Query.Direction.DESCENDING).limit(limit)
            if (startAfter != null) {
                query = query.startAfter(startAfter)
            }

            val snap = query.get().await()
            val items = snap.documents.mapNotNull { doc ->
                doc.toObject(GroupMediaDto::class.java)?.let { m ->
                    if (m.id.isBlank()) m.copy(id = doc.id) else m
                }
            }.filterNot { MediaExpiryHelper.isMediaDocExpired(it) }

            Result.success(items to snap.documents.lastOrNull())
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "getGroupMediaPage failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun observeUserChats(): Flow<List<ChatDto>> = callbackFlow {
        val myUid = currentUserId
        if (myUid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val listener = firestore.collection("chats")
            .whereArrayContains("participants", myUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "observeUserChats error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val chats = snapshot.documents.mapNotNull { doc ->
                        @Suppress("UNCHECKED_CAST")
                        val participants = (doc.get("participants") as? List<String>) ?: emptyList()
                        @Suppress("UNCHECKED_CAST")
                        val adminIds = (doc.get("adminIds") as? List<String>) ?: emptyList()
                        @Suppress("UNCHECKED_CAST")
                        val readBy = (doc.get("readBy") as? List<String>) ?: emptyList()

                        ChatDto(
                            id = doc.id,
                            type = doc.getString("type") ?: "direct",
                            name = doc.getString("name"),
                            description = doc.getString("description"),
                            imageUrl = doc.getString("imageUrl"),
                            ownerId = doc.getString("ownerId"),
                            adminIds = adminIds,
                            memberCount = doc.getLong("memberCount")?.toInt() ?: participants.size,
                            participants = participants,
                            lastMessage = doc.getString("lastMessage"),
                            lastMessageAt = doc.getTimestamp("lastMessageAt"),
                            lastSenderId = doc.getString("lastSenderId"),
                            readBy = readBy
                        )
                    }.sortedByDescending { it.lastMessageAt?.toDate()?.time ?: 0L }
                    trySend(chats)
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun getOtherUser(targetUid: String): UserDto? {
        if (targetUid.isBlank()) return null
        userProfileCache[targetUid]?.let { return it }
        val profile = authRepository.fetchUserProfile(targetUid)
        if (profile != null) {
            userProfileCache[targetUid] = profile
            _profileCacheFlow.value = userProfileCache.toMap()
        }
        return profile
    }

    /**
     * Batch-resolves missing participant or sender profiles concurrently,
     * reusing the in-memory cache so we never issue one Firestore request per message.
     */
    suspend fun resolveParticipantProfiles(uids: Collection<String>): Map<String, UserDto> {
        val missingUids = uids
            .filter { it.isNotBlank() && !userProfileCache.containsKey(it) }
            .distinct()

        if (missingUids.isNotEmpty()) {
            coroutineScope {
                missingUids.map { uid ->
                    async {
                        val profile = authRepository.fetchUserProfile(uid)
                        if (profile != null) {
                            userProfileCache[uid] = profile
                        }
                    }
                }.awaitAll()
            }
            _profileCacheFlow.value = userProfileCache.toMap()
        }
        return userProfileCache.toMap()
    }

    /**
     * Marks a chat as read by adding the current user's UID to the chat's readBy array.
     * Matches Firestore rules for both direct and group chats.
     */
    suspend fun markChatAsRead(chatId: String): Result<Unit> {
        val myUid = currentUserId ?: return Result.failure(IllegalStateException("User not authenticated"))
        if (chatId.isBlank()) return Result.failure(IllegalArgumentException("Chat ID cannot be blank"))

        return try {
            firestore.collection("chats").document(chatId).update(
                mapOf(
                    "readBy" to FieldValue.arrayUnion(myUid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "markChatAsRead failed for $chatId: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Preparatory migration helper for `users/{uid}/chatRefs/{chatId}` inbox indexing
     * so large groups can eventually drop `participants` array queries on `chats/{groupId}`.
     */
    suspend fun syncUserChatRefsForGroup(groupId: String, uids: List<String>): Result<Unit> {
        if (groupId.isBlank() || uids.isEmpty()) return Result.success(Unit)
        return try {
            for (chunk in uids.distinct().chunked(450)) {
                val batch = firestore.batch()
                for (uid in chunk) {
                    val ref = firestore.collection("users").document(uid)
                        .collection("chatRefs").document(groupId)
                    batch.set(
                        ref,
                        mapOf(
                            "chatId" to groupId,
                            "type" to "group",
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
