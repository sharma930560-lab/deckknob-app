package com.deckknob.app.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deckknob.app.data.model.update.RemoteAppConfig
import com.deckknob.app.data.model.update.WhatsNewAnnouncement
import com.deckknob.app.data.remote.FirestoreQuotaMonitor
import com.deckknob.app.data.remote.QuotaTelemetry
import com.deckknob.app.data.repository.AuthRepository
import com.deckknob.app.data.repository.PostRepository
import com.deckknob.app.data.repository.RemoteConfigRepository
import com.deckknob.app.data.repository.SocialRepository
import com.deckknob.app.notifications.ActiveScreenTracker
import com.deckknob.app.notifications.AnnouncementManager
import com.deckknob.app.notifications.NotificationDeepLinkHolder
import com.deckknob.app.notifications.NotificationDestination
import com.deckknob.app.notifications.NotificationPayload
import com.deckknob.app.notifications.NotificationRouter
import com.deckknob.app.notifications.SparkNotificationFallbackManager
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

data class AuthState(
    val isAuthenticated: Boolean = false,
    val userId: String? = null
)

@HiltViewModel
class NavigationViewModel @Inject constructor(
    private val repository: AuthRepository,
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val deepLinkHolder: NotificationDeepLinkHolder,
    val activeScreenTracker: ActiveScreenTracker,
    private val sparkFallbackManager: SparkNotificationFallbackManager,
    private val quotaMonitor: FirestoreQuotaMonitor,
    private val postRepository: PostRepository,
    private val socialRepository: SocialRepository,
    private val announcementManager: AnnouncementManager,
    private val remoteConfigRepository: RemoteConfigRepository
) : ViewModel() {

    val remoteConfig: StateFlow<RemoteAppConfig> = remoteConfigRepository.config

    fun refreshRemoteConfig() {
        viewModelScope.launch {
            remoteConfigRepository.refreshConfig()
        }
    }

    private val firebaseAuthFlow: Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { fbAuth ->
            trySend(fbAuth.currentUser?.uid)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    val authState: StateFlow<AuthState> = combine(
        repository.activeUserId,
        firebaseAuthFlow
    ) { localUid, firebaseUid ->
        val effectiveUid = firebaseUid ?: localUid
        val isAuth = !effectiveUid.isNullOrEmpty()
        DeckKnobLogger.d(DeckKnobLogger.Tag.AUTH, "Stage 9: Root authentication state changed: isAuthenticated=$isAuth, hasUserId=${!effectiveUid.isNullOrEmpty()}")
        AuthState(isAuthenticated = isAuth, userId = effectiveUid)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AuthState(
            isAuthenticated = auth.currentUser != null,
            userId = auth.currentUser?.uid
        )
    )

    val pendingNotification: StateFlow<NotificationPayload?> = deepLinkHolder.pendingPayload
    val inAppAlert: StateFlow<NotificationPayload?> = sparkFallbackManager.activeInAppAlert
    val quotaTelemetry: StateFlow<QuotaTelemetry> = quotaMonitor.telemetry
    val whatsNewAnnouncement: StateFlow<WhatsNewAnnouncement?> = announcementManager.activeAnnouncement
    val showWhatsNewDialog: StateFlow<Boolean> = announcementManager.isVisible

    fun evaluateWhatsNewForUser(uid: String?) {
        viewModelScope.launch {
            announcementManager.evaluateForUser(uid)
        }
    }

    fun dismissWhatsNew(uid: String?) {
        viewModelScope.launch {
            announcementManager.dismissForUser(uid)
        }
    }

    fun startForegroundObservers(uid: String?) {
        if (!uid.isNullOrBlank()) {
            sparkFallbackManager.startObserving(uid)
        } else {
            sparkFallbackManager.stopObserving()
        }
    }

    fun stopForegroundObservers() {
        sparkFallbackManager.stopObserving()
    }

    fun openInAppAlert(payload: NotificationPayload) {
        sparkFallbackManager.dismissInAppAlert()
        deepLinkHolder.enqueue(payload)
    }

    fun dismissInAppAlert() {
        sparkFallbackManager.dismissInAppAlert()
    }

    fun dismissQuotaWarning() {
        quotaMonitor.clearQuotaWarning()
    }

    suspend fun resolveValidatedDestination(
        payload: NotificationPayload,
        currentUid: String
    ): NotificationDestination {
        val baseDestination = NotificationRouter.resolveDestination(payload, currentUid)
        return try {
            when (baseDestination) {
                is NotificationDestination.GroupChat -> {
                    val doc = firestore.collection("chats").document(baseDestination.groupId).get().await()
                    val participants = (doc.get("participants") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                    if (doc.exists() && participants.contains(currentUid)) {
                        baseDestination
                    } else {
                        NotificationDestination.FallbackFeed
                    }
                }
                is NotificationDestination.EventDetails -> {
                    val doc = firestore.collection("events").document(baseDestination.eventId).get().await()
                    if (doc.exists() && doc.getString("status") != "trashed") {
                        baseDestination
                    } else {
                        NotificationDestination.FallbackFeed
                    }
                }
                is NotificationDestination.PostContext -> {
                    val doc = firestore.collection("posts").document(baseDestination.postId).get().await()
                    if (doc.exists()) {
                        baseDestination
                    } else {
                        NotificationDestination.FallbackFeed
                    }
                }
                is NotificationDestination.StoryDetails -> {
                    val doc = firestore.collection("stories").document(baseDestination.storyId).get().await()
                    val isArchived = doc.getBoolean("isArchived") ?: false
                    val exp = doc.getTimestamp("expiresAt")?.toDate()?.time ?: Long.MAX_VALUE
                    if (doc.exists() && !isArchived && exp > System.currentTimeMillis()) {
                        baseDestination
                    } else {
                        NotificationDestination.FallbackFeed
                    }
                }
                else -> baseDestination
            }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.NAV, "Deep-link validation failed, using safe fallback: ${e.message}")
            NotificationDestination.FallbackFeed
        }
    }

    fun consumeNotification(notificationId: String) {
        deepLinkHolder.markConsumed(notificationId)
    }

    fun logout() {
        viewModelScope.launch {
            sparkFallbackManager.stopObserving()
            announcementManager.clearActiveSession()
            postRepository.clearUserSessionState()
            socialRepository.clearUserSessionState()
            deepLinkHolder.clear()
            repository.logout()
        }
    }
}
