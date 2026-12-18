package com.deckknob.app

import com.deckknob.app.data.model.DemoTrackDto
import com.deckknob.app.data.model.MusicDto
import com.deckknob.app.data.model.PostDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedAndProfileFeaturesTest {

    private fun filterByGenreAndTag(
        posts: List<PostDto>,
        activeGenre: String,
        activeHashtag: String?
    ): List<PostDto> {
        val tagFilter = activeHashtag?.trim()?.lowercase()?.removePrefix("#")
        val byTag = if (!tagFilter.isNullOrBlank()) {
            posts.filter { p ->
                p.caption.lowercase().contains("#$tagFilter") ||
                    p.caption.lowercase().contains(tagFilter)
            }
        } else {
            posts
        }
        if (activeGenre == "All") return byTag
        val kw = activeGenre.lowercase().replace(" ", "")
        val kw2 = activeGenre.lowercase()
        val aliases = when (kw2) {
            "drum & bass" -> listOf("drum & bass", "drum&bass", "drum and bass", "dnb", "#dnb")
            "afro house" -> listOf("afro house", "afrohouse", "#afrohouse")
            else -> listOf(kw, kw2, "#$kw")
        }
        return byTag.filter { p ->
            val cap = p.caption.lowercase()
            val musicTitle = p.music?.title?.lowercase().orEmpty()
            aliases.any { alias -> cap.contains(alias) || musicTitle.contains(alias) }
        }
    }

    @Test
    fun `genre and hashtag filtering handles all genres and case insensitivity`() {
        val posts = listOf(
            PostDto(id = "1", caption = "Peak time #Techno in Berlin"),
            PostDto(id = "2", caption = "Sunset #AfroHouse grooving"),
            PostDto(id = "3", caption = "Liquid #DnB rollers", music = MusicDto(title = "Amen Break")),
            PostDto(id = "4", caption = "Deep #Ambient modular drone"),
            PostDto(id = "5", caption = "Classic Chicago House")
        )

        assertEquals(5, filterByGenreAndTag(posts, "All", null).size)
        assertEquals(listOf("1"), filterByGenreAndTag(posts, "Techno", null).map { it.id })
        assertEquals(listOf("2"), filterByGenreAndTag(posts, "Afro House", null).map { it.id })
        assertEquals(listOf("3"), filterByGenreAndTag(posts, "Drum & Bass", null).map { it.id })
        assertEquals(listOf("4"), filterByGenreAndTag(posts, "Ambient", null).map { it.id })
        assertEquals(listOf("2", "5"), filterByGenreAndTag(posts, "House", null).map { it.id })
        assertEquals(listOf("1"), filterByGenreAndTag(posts, "All", "TECHNO").map { it.id })
        assertTrue(filterByGenreAndTag(posts, "All", "nonexistent").isEmpty())
    }

    @Test
    fun `dj demo track defaults to stream-only until allowDownload enabled`() {
        val streamOnly = DemoTrackDto(
            id = "trk_1",
            title = "Unreleased Dub",
            audioUrl = "https://example.com/dub.mp3",
            bpm = 132,
            key = "A Minor"
        )
        assertFalse(streamOnly.allowDownload)

        val downloadable = streamOnly.copy(allowDownload = true)
        assertTrue(downloadable.allowDownload)
    }
}
