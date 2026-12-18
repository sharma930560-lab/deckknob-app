package com.deckknob.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.deckknob.app.data.model.update.AnnouncementBannerConfig
import com.deckknob.app.data.model.update.RemoteAppConfig
import com.deckknob.app.data.model.update.WhatsNewAnnouncement
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

private val Context.remoteConfigDataStore by preferencesDataStore(name = "deckknob_remote_config")

@Singleton
class RemoteConfigRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val firestore: FirebaseFirestore,
    private val gson: Gson
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val CONFIG_CACHE_KEY = stringPreferencesKey("remote_app_config_json")

    private val _config = MutableStateFlow(RemoteAppConfig())
    val config: StateFlow<RemoteAppConfig> = _config.asStateFlow()

    private var listenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null

    init {
        loadCachedConfig()
        observeRemoteConfig()
    }

    private fun loadCachedConfig() {
        scope.launch {
            try {
                val json = context.remoteConfigDataStore.data.first()[CONFIG_CACHE_KEY]
                if (!json.isNullOrBlank()) {
                    val cached = gson.fromJson(json, RemoteAppConfig::class.java)
                    if (cached != null) {
                        _config.value = cached
                    }
                }
            } catch (e: Exception) {
                DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "Failed to load cached remote config: ${e.message}")
            }
        }
    }

    fun observeRemoteConfig() {
        try {
            cleanupListener()
            listenerRegistration = firestore.collection("app_config")
                .document("android")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "Remote config listen error: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshot != null && snapshot.exists()) {
                        try {
                            val parsed = parseSnapshot(snapshot)
                            val merged = preserveMandatoryOnMalformed(current = _config.value, incoming = parsed, snapshot = snapshot)
                            _config.value = merged
                            persistConfig(merged)
                        } catch (e: Exception) {
                            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "Failed to parse remote config: ${e.message}")
                        }
                    }
                }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "Failed to register config listener: ${e.message}")
        }
    }

    fun cleanupListener() {
        listenerRegistration?.remove()
        listenerRegistration = null
    }

    fun reconnectListener() {
        observeRemoteConfig()
    }

    suspend fun refreshConfig(): Result<RemoteAppConfig> {
        return try {
            val snapshot = firestore.collection("app_config").document("android").get().await()
            if (snapshot.exists()) {
                val parsed = parseSnapshot(snapshot)
                val merged = preserveMandatoryOnMalformed(current = _config.value, incoming = parsed, snapshot = snapshot)
                _config.value = merged
                persistConfig(merged)
                Result.success(merged)
            } else {
                Result.success(_config.value)
            }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.FIRESTORE, "refreshConfig failed: ${e.message}")
            Result.failure(e)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseSnapshot(snapshot: com.google.firebase.firestore.DocumentSnapshot): RemoteAppConfig {
        val minVer = (snapshot.getLong("minimumSupportedVersionCode")
            ?: snapshot.getLong("minSupportedVersionCode"))?.toInt()?.coerceAtLeast(1) ?: 4
        val latestVer = snapshot.getLong("latestVersionCode")?.toInt()?.coerceAtLeast(1) ?: 5
        val latestName = snapshot.getString("latestVersionName")?.takeIf { it.isNotBlank() } ?: "1.0.4"
        val mandatory = snapshot.getBoolean("forceUpdate")
            ?: snapshot.getBoolean("mandatoryUpdate")
            ?: false
        val policyEnabled = snapshot.getBoolean("enabled") ?: true
        val updateTitle = snapshot.getString("updateTitle")?.takeIf { it.isNotBlank() }
            ?: "A new DECKKNOB update is available"
        val updateMessage = snapshot.getString("updateMessage")?.takeIf { it.isNotBlank() }
            ?: "Update DECKKNOB to continue using the app."
        val updateUrl = snapshot.getString("updateUrl")?.trim().orEmpty()
        val updateSha256 = snapshot.getString("updateSha256")?.trim().orEmpty()
        val releaseNotes = (snapshot.get("releaseNotes") as? List<*>)
            ?.mapNotNull { it as? String }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val updatedAtMs = when (val raw = snapshot.get("updatedAt")) {
            is com.google.firebase.Timestamp -> raw.toDate().time
            is Number -> raw.toLong()
            else -> 0L
        }

        val flagsMap = (snapshot.get("featureFlags") as? Map<String, Boolean>) ?: _config.value.featureFlags
        val killMap = (snapshot.get("emergencyKillSwitches") as? Map<String, Boolean>) ?: _config.value.emergencyKillSwitches
        val rollout = snapshot.getLong("stagedRolloutPercentage")?.toInt() ?: 100

        val bannerMap = snapshot.get("announcementBanner") as? Map<String, Any?>
        val banner = if (bannerMap != null && bannerMap["enabled"] == true) {
            AnnouncementBannerConfig(
                enabled = true,
                text = bannerMap["text"] as? String ?: "",
                type = bannerMap["type"] as? String ?: "info",
                actionUrl = bannerMap["actionUrl"] as? String,
                id = bannerMap["id"] as? String ?: ""
            )
        } else {
            null
        }

        val whatsNewMap = snapshot.get("whatsNew") as? Map<String, Any?>
        val whatsNew = if (whatsNewMap != null) {
            val highlightsRaw = (whatsNewMap["highlights"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val defaults = WhatsNewAnnouncement.officialDefault()
            WhatsNewAnnouncement(
                id = (whatsNewMap["id"] as? String)?.takeIf { it.isNotBlank() } ?: defaults.id,
                enabled = whatsNewMap["enabled"] as? Boolean ?: true,
                title = (whatsNewMap["title"] as? String)?.takeIf { it.isNotBlank() } ?: defaults.title,
                subtitle = (whatsNewMap["subtitle"] as? String)?.takeIf { it.isNotBlank() } ?: defaults.subtitle,
                intro = (whatsNewMap["intro"] as? String)?.takeIf { it.isNotBlank() } ?: defaults.intro,
                highlights = highlightsRaw.ifEmpty { defaults.highlights },
                importantNotice = (whatsNewMap["importantNotice"] as? String)?.takeIf { it.isNotBlank() }
                    ?: defaults.importantNotice,
                footer = (whatsNewMap["footer"] as? String)?.takeIf { it.isNotBlank() } ?: defaults.footer,
                versionLabel = (whatsNewMap["versionLabel"] as? String)?.takeIf { it.isNotBlank() }
                    ?: defaults.versionLabel
            )
        } else {
            null
        }

        return RemoteAppConfig(
            minSupportedVersionCode = minVer,
            latestVersionCode = latestVer,
            latestVersionName = latestName,
            mandatoryUpdate = mandatory,
            updatePolicyEnabled = policyEnabled,
            updateTitle = updateTitle,
            updateMessage = updateMessage,
            updateUrl = updateUrl,
            updateSha256 = updateSha256,
            releaseNotes = releaseNotes,
            updatedAt = updatedAtMs,
            featureFlags = flagsMap,
            emergencyKillSwitches = killMap,
            announcementBanner = banner,
            whatsNew = whatsNew,
            stagedRolloutPercentage = rollout
        )
    }

    /**
     * Prevents a malformed or incomplete snapshot (or stale local cache without an explicit server
     * disable) from silently downgrading an active mandatory update requirement.
     */
    private fun preserveMandatoryOnMalformed(
        current: RemoteAppConfig,
        incoming: RemoteAppConfig,
        snapshot: com.google.firebase.firestore.DocumentSnapshot
    ): RemoteAppConfig {
        val hasExplicitMandatoryFlag =
            snapshot.contains("forceUpdate") || snapshot.contains("mandatoryUpdate")
        val hasExplicitMinVersion =
            snapshot.contains("minimumSupportedVersionCode") || snapshot.contains("minSupportedVersionCode")
        val rawMinVer = snapshot.getLong("minimumSupportedVersionCode")
            ?: snapshot.getLong("minSupportedVersionCode")

        if (current.mandatoryUpdate && current.updatePolicyEnabled) {
            if (!hasExplicitMandatoryFlag || (hasExplicitMinVersion && (rawMinVer == null || rawMinVer < 1))) {
                return incoming.copy(
                    mandatoryUpdate = current.mandatoryUpdate,
                    minSupportedVersionCode = maxOf(current.minSupportedVersionCode, incoming.minSupportedVersionCode)
                )
            }
        }
        return incoming
    }

    private fun persistConfig(config: RemoteAppConfig) {
        scope.launch {
            try {
                val json = gson.toJson(config)
                context.remoteConfigDataStore.edit { prefs ->
                    prefs[CONFIG_CACHE_KEY] = json
                }
            } catch (e: Exception) {
                // non-fatal
            }
        }
    }

    fun isFeatureEnabled(featureKey: String): Boolean {
        return _config.value.isFeatureEnabled(featureKey)
    }

    fun isVersionSupported(versionCode: Int): Boolean {
        return _config.value.isVersionCompatible(versionCode)
    }
}
