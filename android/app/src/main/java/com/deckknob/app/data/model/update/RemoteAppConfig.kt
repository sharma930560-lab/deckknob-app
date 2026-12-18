package com.deckknob.app.data.model.update

import com.google.firebase.firestore.IgnoreExtraProperties

@IgnoreExtraProperties
data class AnnouncementBannerConfig(
    val enabled: Boolean = false,
    val text: String = "",
    val type: String = "info", // "info", "warning", "critical"
    val actionUrl: String? = null,
    val id: String = ""
)

@IgnoreExtraProperties
data class WhatsNewAnnouncement(
    val id: String = OFFICIAL_ID,
    val enabled: Boolean = true,
    val title: String = "DECKKNOB — What's New",
    val subtitle: String = "A better DJ community experience is taking shape.",
    val intro: String = "We're continuously improving DECKKNOB to make your DJ community experience smoother and more enjoyable.\n\nOur latest development update includes:",
    val highlights: List<String> = OFFICIAL_HIGHLIGHTS,
    val importantNotice: String = "Some improvements are part of the upcoming v1.0.5 update and may not yet be available in your installed app.\n\nBackground and terminated-app push notifications remain limited under the current Firebase Spark infrastructure.",
    val footer: String = "Thank you for being part of DECKKNOB. Keep connecting, sharing and growing together.",
    val versionLabel: String = "Update Preview • v1.0.5"
) {
    companion object {
        const val OFFICIAL_ID = "whats_new_v1_0_5_preview"

        val OFFICIAL_HIGHLIGHTS = listOf(
            "Improved Feed and Post navigation.",
            "Better Profile and Social connections.",
            "Enhanced Follow and Unfollow experience.",
            "Animated Fire Like interaction.",
            "Improved Direct Messaging and Group Chats.",
            "Better group message presentation and unread indicators.",
            "Improved notification preferences and foreground notifications.",
            "Feed performance improvements and smoother pagination.",
            "Better offline handling and app stability."
        )

        fun officialDefault(): WhatsNewAnnouncement = WhatsNewAnnouncement()
    }
}

@IgnoreExtraProperties
data class RemoteModuleConfig(
    val id: String = "",
    val name: String = "",
    val version: String = "1.0.0",
    val url: String = "",
    val enabled: Boolean = false, // Security default: disabled until explicitly authorized
    val minNativeVersionCode: Int = 1
)

@IgnoreExtraProperties
data class RemoteAppConfig(
    val minSupportedVersionCode: Int = 4,
    val latestVersionCode: Int = 5,
    val latestVersionName: String = "1.0.4",
    val mandatoryUpdate: Boolean = false,
    val updatePolicyEnabled: Boolean = true,
    val updateTitle: String = "A new DECKKNOB update is available",
    val updateMessage: String = "Update DECKKNOB to continue using the app.",
    val updateUrl: String = "",
    val updateSha256: String = "",
    val releaseNotes: List<String> = emptyList(),
    val updatedAt: Long = 0L,
    val featureFlags: Map<String, Boolean> = SAFE_DEFAULT_FEATURE_FLAGS,
    val emergencyKillSwitches: Map<String, Boolean> = mapOf(
        "disable_group_creation" to false,
        "disable_all_messaging" to false,
        "maintenance_mode" to false
    ),
    val announcementBanner: AnnouncementBannerConfig? = null,
    val whatsNew: WhatsNewAnnouncement? = null,
    val stagedRolloutPercentage: Int = 100,
    val remoteModules: Map<String, RemoteModuleConfig> = emptyMap()
) {
    companion object {
        val SAFE_DEFAULT_FEATURE_FLAGS = mapOf(
            "group_chat" to true,
            "direct_messaging" to true,
            "klyps_upload" to true,
            "music_picker" to true,
            "events_rsvp" to true,
            "dj_calendar" to true,
            "advanced_search" to true,
            "in_app_updates" to true
        )

        val MESSAGING_FEATURES = setOf(
            "group_chat",
            "direct_messaging",
            "group_creation",
            "messaging"
        )
    }

    /**
     * Checks whether a feature is permitted considering both its feature flag,
     * associated emergency kill-switches, and fail-closed security defaults.
     */
    fun isFeatureEnabled(featureKey: String): Boolean {
        // 1. App-wide Emergency Maintenance Mode -> Fail Closed
        if (emergencyKillSwitches["maintenance_mode"] == true) {
            return false
        }

        // 2. Messaging Kill-Switch -> Blocks all messaging & group interaction
        if (emergencyKillSwitches["disable_all_messaging"] == true) {
            if (featureKey in MESSAGING_FEATURES || featureKey == "all_messaging") {
                return false
            }
        }

        // 3. Group Creation Kill-Switch -> Blocks new group creation
        if (emergencyKillSwitches["disable_group_creation"] == true) {
            if (featureKey == "group_creation" || featureKey == "disable_group_creation") {
                return false
            }
        }

        // 4. Feature-Specific Emergency Kill-Switch
        val directKillKey = "disable_$featureKey"
        if (emergencyKillSwitches[directKillKey] == true) {
            return false
        }

        // 5. Fail-Closed Flag Resolution:
        // If explicitly set in remote featureFlags, respect the value.
        // If missing from remote config, fall back to safe default baseline.
        // Unknown/unvetted security-sensitive features default to FALSE (fail closed).
        return featureFlags[featureKey]
            ?: SAFE_DEFAULT_FEATURE_FLAGS[featureKey]
            ?: false
    }

    /**
     * Checks if current native app version meets minimum required version.
     */
    fun isVersionCompatible(installedVersionCode: Int): Boolean {
        return installedVersionCode >= minSupportedVersionCode
    }

    /**
     * Enforces global mandatory update when the policy is enabled, forceUpdate/mandatoryUpdate
     * is true, and the installed versionCode is strictly below minSupportedVersionCode.
     */
    fun isMandatoryUpdateRequired(installedVersionCode: Int): Boolean {
        if (!updatePolicyEnabled || !mandatoryUpdate) return false
        return installedVersionCode < minSupportedVersionCode
    }

    fun hasValidHttpsUpdateUrl(): Boolean {
        val trimmed = updateUrl.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > "https://".length
    }
}
