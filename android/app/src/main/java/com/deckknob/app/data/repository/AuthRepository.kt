package com.deckknob.app.data.repository

import com.deckknob.app.data.model.RegisterRequest
import com.deckknob.app.data.model.UserDto
import com.deckknob.app.data.model.DemoPlaylistDto
import com.deckknob.app.data.model.UsernameCheckResponse
import com.deckknob.app.data.model.UsernameMapping
import com.deckknob.app.data.remote.FirestoreQuotaMonitor
import com.deckknob.app.data.session.SessionManager
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val sessionManager: SessionManager,
    private val storageRepository: StorageRepository,
    private val quotaMonitor: FirestoreQuotaMonitor
) {
    private val profileCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, UserDto>>()
    private val profileCacheTtlMs = 5 * 60 * 1000L

    fun invalidateProfileCache(uid: String? = null) {
        if (uid.isNullOrBlank()) profileCache.clear() else profileCache.remove(uid)
    }
    val allSessions = sessionManager.sessions
    val activeUserId = sessionManager.activeUserId
    val firebaseAuth: FirebaseAuth get() = auth
    val currentFirebaseUser: FirebaseUser? get() = auth.currentUser

    suspend fun login(usernameOrEmail: String, password: String): Result<UserDto> {
        return try {
            DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "Stage 1: Login attempt started for identifier: $usernameOrEmail")
            var email = usernameOrEmail.trim()
            
            // Resolve email if username is provided
            if (!email.contains("@")) {
                DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Resolving username to email: $email")
                val usernameDoc = firestore.collection("usernames").document(email.lowercase()).get().await()
                if (usernameDoc.exists()) {
                    val uid = usernameDoc.toObject(UsernameMapping::class.java)?.uid ?: throw Exception("Username lookup failed")
                    val userDoc = firestore.collection("users").document(uid).get().await()
                    email = userDoc.getString("email") ?: throw Exception("Email not found for user")
                } else {
                    throw Exception("Username not found")
                }
            }

            val result = auth.signInWithEmailAndPassword(email, password).await()
            val user = result.user ?: throw Exception("Login failed: User null")
            DeckKnobLogger.d(DeckKnobLogger.Tag.AUTH, "Stage 2: Firebase signInWithEmailAndPassword succeeded for UID: ${user.uid}")
            val profile = fetchUserProfile(user.uid) ?: throw Exception("Profile not found")
            
            sessionManager.saveSession(profile)
            syncFcmToken(user.uid)
            DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "Stage 3: Session saved for user ${profile.username} (UID: ${user.uid})")
            Result.success(profile)
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.AUTH, "Login failed: ${e::class.java.simpleName}: ${e.message}")
            Result.failure(mapFirebaseException(e))
        }
    }

    suspend fun signInWithGoogle(idToken: String): Result<UserDto> {
        return try {
            DeckKnobLogger.d(DeckKnobLogger.Tag.AUTH, "Stage 4: Firebase signInWithCredential() started")
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val result = auth.signInWithCredential(credential).await()
            val user = result.user
            val hasUser = user != null
            DeckKnobLogger.d(DeckKnobLogger.Tag.AUTH, "Stage 4: Firebase signInWithCredential() completed. User present: $hasUser")
            if (user == null) throw Exception("Google sign in failed: user is null")

            val hasUid = !user.uid.isNullOrBlank()
            DeckKnobLogger.d(DeckKnobLogger.Tag.AUTH, "Stage 5: Firebase authenticated user UID presence: hasUid=$hasUid")

            val profile = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                var prof: UserDto
                try {
                    DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Stage 6: Firestore profile lookup started")
                    val userDoc = firestore.collection("users").document(user.uid).get().await()
                    val profileExists = userDoc.exists()
                    DeckKnobLogger.d(DeckKnobLogger.Tag.FIRESTORE, "Stage 6: Firestore profile lookup completed. Exists: $profileExists")

                    if (!profileExists) {
                        DeckKnobLogger.d(DeckKnobLogger.Tag.AUTH, "Stage 7: Profile creation started")
                        var username = (user.email?.split("@")?.getOrNull(0) ?: "dj")
                            .lowercase()
                            .replace(Regex("[^a-z0-9_]"), "")
                        if (username.length < 3) username = "user_${user.uid.take(5)}"

                        var uniqueUsername = username
                        var count = 1
                        try {
                            while (firestore.collection("usernames").document(uniqueUsername).get().await().exists() && count < 10) {
                                uniqueUsername = "${username}_$count"
                                count++
                            }
                        } catch (e: Exception) {
                            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "Username check non-fatal exception: ${e.message}")
                        }

                        prof = UserDto(
                            uid = user.uid,
                            username = uniqueUsername,
                            email = user.email ?: "",
                            profilePic = user.photoUrl?.toString() ?: "",
                            role = "fan"
                        )
                        firestore.collection("users").document(user.uid).set(prof).await()
                        try {
                            firestore.collection("usernames").document(uniqueUsername).set(UsernameMapping(user.uid)).await()
                        } catch (e: Exception) {
                            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "Username mapping write non-fatal exception: ${e.message}")
                        }
                        DeckKnobLogger.d(DeckKnobLogger.Tag.AUTH, "Stage 7: Profile creation completed")
                    } else {
                        val parsed = userDoc.toObject(UserDto::class.java)
                        val followers = userDoc.getLong("followersCount")?.toInt() ?: userDoc.getLong("followers_count")?.toInt() ?: parsed?.followersCount ?: 0
                        val following = userDoc.getLong("followingCount")?.toInt() ?: userDoc.getLong("following_count")?.toInt() ?: parsed?.followingCount ?: 0
                        val posts = userDoc.getLong("postsCount")?.toInt() ?: userDoc.getLong("posts_count")?.toInt() ?: parsed?.postsCount ?: 0
                        prof = parsed?.copy(
                            profilePic = userDoc.getString("profilePic") ?: userDoc.getString("profile_pic") ?: parsed.profilePic,
                            coverPhoto = userDoc.getString("coverPhoto") ?: userDoc.getString("cover_photo") ?: parsed.coverPhoto,
                            name = userDoc.getString("name") ?: userDoc.getString("displayName") ?: parsed.name,
                            followersCount = followers,
                            followingCount = following,
                            postsCount = posts
                        ) ?: UserDto(
                            uid = user.uid,
                            username = userDoc.getString("username") ?: "user",
                            email = user.email ?: "",
                            profilePic = userDoc.getString("profile_pic") ?: userDoc.getString("profilePic") ?: user.photoUrl?.toString() ?: "",
                            followersCount = followers,
                            followingCount = following,
                            postsCount = posts
                        )
                    }
                } catch (e: Exception) {
                    DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "Stage 6/7: Firestore profile recovery fallback triggered: ${e.message}")
                    val fallbackUsername = (user.email?.split("@")?.getOrNull(0) ?: "dj")
                        .lowercase()
                        .replace(Regex("[^a-z0-9_]"), "")
                    prof = UserDto(
                        uid = user.uid,
                        username = if (fallbackUsername.isNotBlank()) fallbackUsername else "user_${user.uid.take(5)}",
                        email = user.email ?: "",
                        profilePic = user.photoUrl?.toString() ?: "",
                        role = "fan"
                    )
                }

                sessionManager.saveSession(prof)
                DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "Stage 8: Session persistence completed for UID: ${user.uid}")
                prof
            }
            Result.success(profile)
        } catch (e: Exception) {
            if (e is kotlin.coroutines.cancellation.CancellationException) throw e
            DeckKnobLogger.e(DeckKnobLogger.Tag.AUTH, "Stage 11: AuthRepository caught exception in signInWithGoogle: ${e::class.java.simpleName}, message=${e.message}", e)
            Result.failure(mapFirebaseException(e))
        }
    }

    suspend fun register(request: RegisterRequest): Result<UserDto> {
        return register(request.username, request.email, request.password, request.role)
    }

    suspend fun register(username: String, email: String, password: String, role: String): Result<UserDto> {
        return try {
            // 1. Check username availability
            val usernameRef = firestore.collection("usernames").document(username.lowercase().trim()).get().await()
            if (usernameRef.exists()) throw Exception("Username already taken")

            // 2. Create Auth User
            val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
            val user = result.user ?: throw Exception("Registration failed: User null")

            // 3. Create Firestore Profile
            val profile = UserDto(
                uid = user.uid,
                username = username.trim(),
                email = email.trim(),
                role = role
            )
            firestore.collection("users").document(user.uid).set(profile).await()
            firestore.collection("usernames").document(username.lowercase().trim()).set(UsernameMapping(user.uid)).await()

            sessionManager.saveSession(profile)
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(mapFirebaseException(e))
        }
    }

    suspend fun checkUsername(username: String): Result<UsernameCheckResponse> {
        if (username.length < 3) return Result.success(UsernameCheckResponse(available = false))
        return try {
            val doc = firestore.collection("usernames").document(username.lowercase().trim()).get().await()
            val available = !doc.exists()
            val suggestions = if (!available) {
                listOf("${username}1", "${username}_dj", "${username}official")
            } else {
                emptyList()
            }
            Result.success(UsernameCheckResponse(available = available, suggestions = suggestions))
        } catch (e: Exception) {
            Result.failure(mapFirebaseException(e))
        }
    }

    suspend fun fetchUserProfile(uid: String, forceRefresh: Boolean = false): UserDto? {
        if (uid.isBlank()) return null
        if (!forceRefresh) {
            val cached = profileCache[uid]
            if (cached != null && System.currentTimeMillis() - cached.first < profileCacheTtlMs) {
                return cached.second
            }
        }
        return try {
            val doc = firestore.collection("users").document(uid).get().await()
            quotaMonitor.recordRead(1)
            if (!doc.exists()) return null
            val user = doc.toObject(UserDto::class.java)
            if (user != null) {
                val profilePic = doc.getString("profilePic") ?: doc.getString("profile_pic") ?: user.profilePic
                val coverPhoto = doc.getString("coverPhoto") ?: doc.getString("cover_photo") ?: user.coverPhoto
                val name = doc.getString("name") ?: doc.getString("displayName") ?: user.name
                val followers = doc.getLong("followersCount")?.toInt() ?: doc.getLong("followers_count")?.toInt() ?: user.followersCount
                val following = doc.getLong("followingCount")?.toInt() ?: doc.getLong("following_count")?.toInt() ?: user.followingCount
                val posts = doc.getLong("postsCount")?.toInt() ?: doc.getLong("posts_count")?.toInt() ?: user.postsCount
                val hydrated = user.copy(
                    profilePic = profilePic,
                    coverPhoto = coverPhoto,
                    name = name,
                    followersCount = followers,
                    followingCount = following,
                    postsCount = posts
                )
                profileCache[uid] = System.currentTimeMillis() to hydrated
                hydrated
            } else {
                null
            }
        } catch (e: Exception) {
            quotaMonitor.reportError(e)
            profileCache[uid]?.second
        }
    }

    suspend fun syncFcmToken(uid: String) {
        if (uid.isBlank()) return
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            if (!token.isNullOrBlank()) {
                firestore.collection("users")
                    .document(uid)
                    .update(
                        mapOf(
                            "fcmToken" to token,
                            "fcm_token" to token,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .await()
                DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "FCM token synced for authenticated user")
            }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.PUSH, "FCM token sync failed: ${e.message}")
        }
    }

    suspend fun detachFcmToken(uid: String) {
        if (uid.isBlank()) return
        try {
            firestore.collection("users")
                .document(uid)
                .update(
                    mapOf(
                        "fcmToken" to FieldValue.delete(),
                        "fcm_token" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            DeckKnobLogger.d(DeckKnobLogger.Tag.PUSH, "Detached FCM token for logged-out user")
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.PUSH, "FCM token detach failed: ${e.message}")
        }
    }

    suspend fun logout() {
        val activeId = sessionManager.activeUserId.first()
        DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "Logout requested")
        invalidateProfileCache()
        if (activeId != null) {
            detachFcmToken(activeId)
            sessionManager.logout(activeId)
        }
        auth.signOut()
        DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "Logout completed: FirebaseAuth and session cleared")
    }

    suspend fun switchAccount(uid: String) {
        val previousId = sessionManager.activeUserId.first()
        invalidateProfileCache()
        if (previousId != null && previousId != uid) {
            detachFcmToken(previousId)
        }
        sessionManager.switchAccount(uid)
        syncFcmToken(uid)
    }

    /**
     * Persists notification preferences exclusively to the authenticated user's own
     * Firestore document without touching any admin or privilege fields.
     */
    suspend fun updateNotificationPreferences(
        notifyPush: Boolean,
        notifyDMs: Boolean,
        notifyEvents: Boolean,
        notifyActivity: Boolean
    ): Result<UserDto> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("User not authenticated"))
        return try {
            val updates = mapOf(
                "notifyPush" to notifyPush,
                "notifyDMs" to notifyDMs,
                "notifyEvents" to notifyEvents,
                "notifyActivity" to notifyActivity,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            firestore.collection("users").document(uid).update(updates).await()
            quotaMonitor.recordWrite(1)
            val refreshed = fetchUserProfile(uid, forceRefresh = true)
                ?: UserDto(
                    uid = uid,
                    notifyPush = notifyPush,
                    notifyDMs = notifyDMs,
                    notifyEvents = notifyEvents,
                    notifyActivity = notifyActivity
                )
            sessionManager.saveSession(refreshed)
            Result.success(refreshed)
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "updateNotificationPreferences failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(
        city: String = "",
        genre: String = "",
        bio: String = "",
        profilePicUri: android.net.Uri? = null,
        name: String? = null,
        coverPhotoUri: android.net.Uri? = null,
        website: String? = null,
        instagram: String? = null,
        soundcloud: String? = null,
        youtube: String? = null,
        role: String? = null,
        isPrivate: Boolean? = null,
        hideLikes: Boolean? = null
    ): Result<UserDto> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val uid = user.uid

            val updates = mutableMapOf<String, Any>()
            if (city.isNotEmpty()) updates["city"] = city
            if (genre.isNotEmpty()) updates["genre"] = genre
            if (bio.isNotEmpty()) updates["bio"] = bio
            if (name != null) {
                updates["name"] = name
                updates["displayName"] = name
            }
            if (website != null) updates["website"] = website
            if (instagram != null) updates["instagram"] = instagram
            if (soundcloud != null) updates["soundcloud"] = soundcloud
            if (youtube != null) updates["youtube"] = youtube
            if (role != null) updates["role"] = role
            if (isPrivate != null) {
                updates["is_private"] = isPrivate
                updates["isPrivate"] = isPrivate
            }
            if (hideLikes != null) {
                updates["hide_likes"] = hideLikes
                updates["hideLikes"] = hideLikes
            }

            if (profilePicUri != null) {
                try {
                    val avatarUrl = storageRepository.uploadFile(profilePicUri, "users/$uid", "avatar").getOrThrow()
                    updates["profile_pic"] = avatarUrl
                    updates["profilePic"] = avatarUrl
                } catch (e: Exception) {
                    DeckKnobLogger.w(DeckKnobLogger.Tag.AUTH, "Avatar upload skipped or failed: ${e.message}")
                }
            }
            if (coverPhotoUri != null) {
                try {
                    val coverUrl = storageRepository.uploadFile(coverPhotoUri, "users/$uid", "cover").getOrThrow()
                    updates["cover_photo"] = coverUrl
                    updates["coverPhoto"] = coverUrl
                } catch (e: Exception) {
                    DeckKnobLogger.w(DeckKnobLogger.Tag.AUTH, "Cover photo upload skipped or failed: ${e.message}")
                }
            }

            if (updates.isNotEmpty()) {
                firestore.collection("users").document(uid).set(updates, SetOptions.merge()).await()
            }
            val updatedUser = fetchUserProfile(uid) ?: throw Exception("Failed to fetch updated profile")
            sessionManager.saveSession(updatedUser)
            DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "User profile updated successfully for UID: $uid")
            Result.success(updatedUser)
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.AUTH, "updateUserProfile failed: ${e.message}")
            Result.failure(mapFirebaseException(e))
        }
    }

    suspend fun submitProblemReport(
        category: String,
        description: String,
        contactEmail: String
    ): Result<Boolean> {
        return try {
            val uid = auth.currentUser?.uid ?: "anonymous"
            val reportData = mapOf(
                "userId" to uid,
                "category" to category,
                "description" to description,
                "contactEmail" to contactEmail,
                "platform" to "Android",
                "timestamp" to com.google.firebase.Timestamp.now()
            )
            firestore.collection("reports").add(reportData).await()
            Result.success(true)
        } catch (e: Exception) {
            Result.failure(mapFirebaseException(e))
        }
    }

    suspend fun updateDemoPlaylists(playlists: List<DemoPlaylistDto>): Result<Unit> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val uid = user.uid
            firestore.collection("users").document(uid)
                .update("demoPlaylists", playlists)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(mapFirebaseException(e))
        }
    }

    suspend fun sendPasswordResetEmail(emailOrUsername: String): Result<Unit> {
        return try {
            DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "Password reset requested for identifier: $emailOrUsername")
            var email = emailOrUsername.trim()
            if (email.isBlank()) {
                return Result.failure(Exception("Please enter your email address."))
            }

            // Resolve email if username was provided
            if (!email.contains("@")) {
                val usernameDoc = firestore.collection("usernames").document(email.lowercase()).get().await()
                if (usernameDoc.exists()) {
                    val uid = usernameDoc.toObject(UsernameMapping::class.java)?.uid
                        ?: throw Exception("Username lookup failed")
                    val userDoc = firestore.collection("users").document(uid).get().await()
                    email = userDoc.getString("email") ?: throw Exception("Email not found for user")
                } else {
                    throw Exception("No account found with this username.")
                }
            }

            val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
            if (!emailRegex.matches(email)) {
                return Result.failure(Exception("Enter a valid email address."))
            }

            auth.sendPasswordResetEmail(email).await()
            DeckKnobLogger.i(DeckKnobLogger.Tag.AUTH, "Password reset email dispatched successfully to: $email")
            Result.success(Unit)
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.AUTH, "Password reset email failure: ${e.message}")
            Result.failure(mapFirebaseException(e))
        }
    }

    private fun mapFirebaseException(e: Throwable): Exception {
        val message = e.message ?: ""
        return when {
            e is com.google.firebase.FirebaseNetworkException ||
            message.contains("client is offline", ignoreCase = true) ||
            message.contains("UNAVAILABLE", ignoreCase = true) ||
            message.contains("Unable to resolve host", ignoreCase = true) ||
            message.contains("network_error", ignoreCase = true) ->
                Exception("Unable to connect. Check your internet and try again.")

            e is com.google.firebase.FirebaseTooManyRequestsException ||
            message.contains("TOO_MANY_ATTEMPTS", ignoreCase = true) ->
                Exception("Too many attempts. Please try again later.")

            e is com.google.firebase.auth.FirebaseAuthInvalidUserException -> {
                if (message.contains("USER_DISABLED", ignoreCase = true)) {
                    Exception("This account has been disabled. Please contact support.")
                } else {
                    Exception("Email or password is incorrect.")
                }
            }

            e is com.google.firebase.auth.FirebaseAuthInvalidCredentialsException -> {
                val errorCode = (e as? com.google.firebase.auth.FirebaseAuthException)?.errorCode ?: ""
                if (errorCode == "ERROR_INVALID_EMAIL" || message.contains("badly formatted", ignoreCase = true)) {
                    Exception("Enter a valid email address.")
                } else {
                    Exception("Email or password is incorrect.")
                }
            }

            e is com.google.firebase.auth.FirebaseAuthUserCollisionException ->
                Exception("An account with this email already exists.")

            e is com.google.firebase.auth.FirebaseAuthWeakPasswordException ->
                Exception("Password is too weak. Please use at least 6 characters.")

            message.contains("Username not found", ignoreCase = true) ||
            message.contains("No account found with this username", ignoreCase = true) ->
                Exception("Username not found. Please check your spelling or use your email.")

            message.contains("PERMISSION_DENIED", ignoreCase = true) ->
                Exception("Access denied. Please check your account permissions.")

            message.contains("Object does not exist", ignoreCase = true) || message.contains("-13010", ignoreCase = true) ->
                Exception("Selected media file could not be uploaded. Please try picking a different photo.")

            else -> Exception(e.localizedMessage ?: "An unexpected error occurred. Please try again.")
        }
    }
}
