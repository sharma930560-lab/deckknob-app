package com.deckknob.app

import com.deckknob.app.data.model.update.RemoteAppConfig
import com.deckknob.app.data.model.update.WhatsNewAnnouncement
import com.deckknob.app.notifications.AnnouncementManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewAnnouncementTest {

    @Test
    fun officialDefault_containsExactTitleSubtitleNoticeAndNineHighlights() {
        val announcement = WhatsNewAnnouncement.officialDefault()
        assertEquals("DECKKNOB — What's New", announcement.title)
        assertEquals("A better DJ community experience is taking shape.", announcement.subtitle)
        assertEquals(9, announcement.highlights.size)
        assertTrue(announcement.highlights.contains("Animated Fire Like interaction."))
        assertTrue(announcement.importantNotice.contains("v1.0.5"))
        assertTrue(announcement.importantNotice.contains("Firebase Spark"))
        assertEquals(
            "Thank you for being part of DECKKNOB. Keep connecting, sharing and growing together.",
            announcement.footer
        )
    }

    @Test
    fun dismissalKey_isolatesAcrossAccountsAndAnnouncementVersions() {
        val keyUserA = AnnouncementManager.dismissalKey("uid_A", "whats_new_v1_0_5_preview")
        val keyUserB = AnnouncementManager.dismissalKey("uid_B", "whats_new_v1_0_5_preview")
        val keyUserANextVersion = AnnouncementManager.dismissalKey("uid_A", "whats_new_v1_0_6")

        assertNotEquals(keyUserA, keyUserB)
        assertNotEquals(keyUserA, keyUserANextVersion)
    }

    @Test
    fun resolveAnnouncement_usesRemoteConfigWhenPresentAndFallsBackOffline() {
        val defaultConfig = RemoteAppConfig()
        val fallback = AnnouncementManager.resolveAnnouncement(defaultConfig)
        assertNotNull(fallback)
        assertEquals(WhatsNewAnnouncement.OFFICIAL_ID, fallback?.id)

        val disabledRemote = RemoteAppConfig(
            whatsNew = WhatsNewAnnouncement(id = "whats_new_v1_0_6", enabled = false)
        )
        assertNull(AnnouncementManager.resolveAnnouncement(disabledRemote))

        val updatedRemote = RemoteAppConfig(
            whatsNew = WhatsNewAnnouncement(
                id = "whats_new_v1_0_6",
                enabled = true,
                title = "DECKKNOB v1.0.6"
            )
        )
        val resolved = AnnouncementManager.resolveAnnouncement(updatedRemote)
        assertEquals("whats_new_v1_0_6", resolved?.id)
        assertEquals("DECKKNOB v1.0.6", resolved?.title)
    }

    @Test
    fun shouldAutoShow_respectsEnabledAndDismissedFlags() {
        val active = WhatsNewAnnouncement.officialDefault()
        assertTrue(AnnouncementManager.shouldAutoShow(active, isDismissed = false))
        assertFalse(AnnouncementManager.shouldAutoShow(active, isDismissed = true))
        assertFalse(AnnouncementManager.shouldAutoShow(null, isDismissed = false))
    }
}
