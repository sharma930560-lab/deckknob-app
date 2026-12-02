package com.deckknob.app.notifications

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.deckknob.app.data.model.update.RemoteAppConfig
import com.deckknob.app.data.model.update.WhatsNewAnnouncement
import com.deckknob.app.data.repository.RemoteConfigRepository
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

private val Context.announcementDataStore by preferencesDataStore(name = "deckknob_announcements")

/**
 * Manages global "What's New" in-app announcements with strict per-UID dismissal
 * persistence so account switching never leaks read state across accounts.
 */
@Singleton
class AnnouncementManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val remoteConfigRepository: RemoteConfigRepository,
    private val firestore: FirebaseFirestore
) {
    private val _activeAnnouncement = MutableStateFlow<WhatsNewAnnouncement?>(null)
    val activeAnnouncement: StateFlow<WhatsNewAnnouncement?> = _activeAnnouncement.asStateFlow()

    private val _isVisible = MutableStateFlow(false)
    val isVisible: StateFlow<Boolean> = _isVisible.asStateFlow()

    private var lastEvaluatedUid: String? = null
    private var lastEvaluatedAnnouncementId: String? = null

    /**
     * Evaluates whether the active announcement should auto-open for [uid].
     * Safe to call repeatedly; prevents duplicate dialogs for the same (uid, announcementId).
     */
    suspend fun evaluateForUser(uid: String?) {
        if (uid.isNullOrBlank()) {
            clearActiveSession()
            return
        }

        val announcement = resolveAnnouncement(remoteConfigRepository.config.value)
        if (announcement == null || !announcement.enabled) {
            _activeAnnouncement.value = null
            _isVisible.value = false
            return
        }

        if (lastEvaluatedUid == uid && lastEvaluatedAnnouncementId == announcement.id && _isVisible.value) {
            return
        }

        lastEvaluatedUid = uid
        lastEvaluatedAnnouncementId = announcement.id
        _activeAnnouncement.value = announcement

        val dismissed = isDismissedLocally(uid, announcement.id)
        _isVisible.value = !dismissed
    }

    /**
     * Opens the current announcement manually (e.g., from Settings -> What's New)
     * regardless of prior dismissal.
     */
    fun openManually() {
        val announcement = resolveAnnouncement(remoteConfigRepository.config.value)
            ?: WhatsNewAnnouncement.officialDefault()
        _activeAnnouncement.value = announcement
        _isVisible.value = true
    }

    /**
     * Dismisses the announcement for [uid] and persists read state locally per UID
     * (with best-effort non-blocking Firestore user metadata sync).
     */
    suspend fun dismissForUser(uid: String?) {
        val current = _activeAnnouncement.value
        _isVisible.value = false
        if (uid.isNullOrBlank() || current == null) return

        val key = booleanPreferencesKey(dismissalKey(uid, current.id))
        runCatching {
            context.announcementDataStore.edit { prefs ->
                prefs[key] = true
            }
        }
        runCatching {
            firestore.collection("users")
                .document(uid)
                .update(
                    mapOf(
                        "lastSeenAnnouncementId" to current.id,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
        }
    }

    fun clearActiveSession() {
        lastEvaluatedUid = null
        lastEvaluatedAnnouncementId = null
        _isVisible.value = false
    }

    private suspend fun isDismissedLocally(uid: String, announcementId: String): Boolean {
        val key = booleanPreferencesKey(dismissalKey(uid, announcementId))
        return runCatching {
            context.announcementDataStore.data.first()[key] == true
        }.getOrDefault(false)
    }

    companion object {
        fun dismissalKey(uid: String, announcementId: String): String {
            return "dismissed_${uid.trim()}_${announcementId.trim()}"
        }

        fun resolveAnnouncement(remoteConfig: RemoteAppConfig): WhatsNewAnnouncement? {
            val remote = remoteConfig.whatsNew
            if (remote != null) {
                return if (remote.enabled) remote else null
            }
            return WhatsNewAnnouncement.officialDefault()
        }

        fun shouldAutoShow(announcement: WhatsNewAnnouncement?, isDismissed: Boolean): Boolean {
            return announcement != null && announcement.enabled && !isDismissed
        }
    }
}
