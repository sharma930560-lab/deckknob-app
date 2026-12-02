package com.deckknob.app

import com.deckknob.app.ui.navigation.Screen
import com.deckknob.app.ui.navigation.bottomNavItems
import com.deckknob.app.util.UrlLauncher
import org.junit.Assert.*
import org.junit.Test

class UrlLauncherAndProfileNavTest {

    @Test
    fun testWebsiteUrlWithAndWithoutScheme() {
        assertEquals(
            "https://deckknob.com/sets",
            UrlLauncher.normalizeUrl("https://deckknob.com/sets", UrlLauncher.Platform.GENERIC)
        )
        assertEquals(
            "https://deckknob.com",
            UrlLauncher.normalizeUrl("  deckknob.com  ", UrlLauncher.Platform.GENERIC)
        )
        assertEquals(
            "http://localhost.example.com",
            UrlLauncher.normalizeUrl("http://localhost.example.com", UrlLauncher.Platform.GENERIC)
        )
    }

    @Test
    fun testInstagramHandleAndFullUrlNormalization() {
        assertEquals(
            "https://instagram.com/rahul_dj",
            UrlLauncher.normalizeUrl("@rahul_dj", UrlLauncher.Platform.INSTAGRAM)
        )
        assertEquals(
            "https://instagram.com/rahul_dj",
            UrlLauncher.normalizeUrl("rahul_dj", UrlLauncher.Platform.INSTAGRAM)
        )
        assertEquals(
            "https://www.instagram.com/rahul_dj/",
            UrlLauncher.normalizeUrl("https://www.instagram.com/rahul_dj/", UrlLauncher.Platform.INSTAGRAM)
        )
    }

    @Test
    fun testYoutubeSoundcloudAndOtherPlatforms() {
        assertEquals(
            "https://youtube.com/@deckknob",
            UrlLauncher.normalizeUrl("@deckknob", UrlLauncher.Platform.YOUTUBE)
        )
        assertEquals(
            "https://youtube.com/c/deckknob",
            UrlLauncher.normalizeUrl("https://youtube.com/c/deckknob", UrlLauncher.Platform.YOUTUBE)
        )
        assertEquals(
            "https://soundcloud.com/dj_kraft",
            UrlLauncher.normalizeUrl("dj_kraft", UrlLauncher.Platform.SOUNDCLOUD)
        )
        assertEquals(
            "https://soundcloud.com/dj_kraft/live-set",
            UrlLauncher.normalizeUrl("https://soundcloud.com/dj_kraft/live-set", UrlLauncher.Platform.SOUNDCLOUD)
        )
    }

    @Test
    fun testEmptyMalformedAndUnsafeUrlsRejected() {
        assertNull(UrlLauncher.normalizeUrl("", UrlLauncher.Platform.GENERIC))
        assertNull(UrlLauncher.normalizeUrl("   ", UrlLauncher.Platform.INSTAGRAM))
        assertNull(UrlLauncher.normalizeUrl("not a valid url", UrlLauncher.Platform.GENERIC))
        assertNull(UrlLauncher.normalizeUrl("javascript:alert(1)", UrlLauncher.Platform.GENERIC))
        assertNull(UrlLauncher.normalizeUrl("file:///etc/passwd", UrlLauncher.Platform.GENERIC))
        assertNull(UrlLauncher.normalizeUrl("intent://scan/#Intent;end", UrlLauncher.Platform.GENERIC))
        assertNull(UrlLauncher.normalizeUrl("data:text/html,<script>", UrlLauncher.Platform.GENERIC))
    }

    @Test
    fun testPostDetailRouteAndBottomNavDestinations() {
        assertEquals("post_detail/{postId}", Screen.PostDetail.route)
        assertEquals("post_detail/post_abc_123", Screen.PostDetail.createRoute("post_abc_123"))
        assertEquals("feed", Screen.PostDetail.createRoute(""))

        val titles = bottomNavItems.map { it.title }
        assertEquals(listOf("Feed", "Klyps", "Events", "Profile"), titles)
    }
}
