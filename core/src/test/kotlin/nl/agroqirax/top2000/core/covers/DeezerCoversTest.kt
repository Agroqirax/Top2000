package nl.agroqirax.top2000.core.covers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeezerCoversTest {
    private fun track(title: String, artist: String, album: String, version: String = "") =
        """{"title": "$title $version", "title_short": "$title", "title_version": "$version", "artist": {"name": "$artist"}, "album": {"title": "$album", "cover_xl": "xl:$album"}}"""

    private fun answer(vararg tracks: String) = """{"data": [${tracks.joinToString()}], "total": ${tracks.size}}"""

    @Test
    fun searchLeavesOutBrackets() {
        val url = DeezerCovers.searchUrl("Toto", "Africa (Albumversie)")
        assertTrue(url.endsWith("q=Toto+Africa&limit=15"), url)
    }

    @Test
    fun picksTheOriginalOnARegularAlbum() {
        val body = answer(
            track("Zombie", "The Cranberries", "Gold"),
            track("Zombie", "The Cranberries", "No Need To Argue (2025)", "(2025 Remastered)"),
            track("Zombie", "The Cranberries", "No Need To Argue"),
        )
        assertEquals("xl:No Need To Argue", DeezerCovers.pick(body, "The Cranberries", "Zombie"))
    }

    @Test
    fun fallsBackToACompilation() {
        val body = answer(track("Africa", "Toto", "The Essential Toto"))
        assertEquals("xl:The Essential Toto", DeezerCovers.pick(body, "Toto", "Africa (Albumversie)"))
    }

    @Test
    fun matchesAPartNpoLeavesOut() {
        val body = answer(track("Another Brick in the Wall, Pt. 2", "Pink Floyd", "The Wall"))
        assertEquals("xl:The Wall", DeezerCovers.pick(body, "Pink Floyd", "Another Brick In The Wall"))
    }

    @Test
    fun ignoresOtherArtistsAndSongs() {
        val body = answer(
            track("Another Brick in the Wall", "KoЯn", "Greatest Hits"),
            track("Wonderwall", "Ryan Adams", "Love Is Hell"),
        )
        assertNull(DeezerCovers.pick(body, "Pink Floyd", "Another Brick In The Wall"))
        assertNull(DeezerCovers.pick(body, "Oasis", "Wonderwall"))
    }

    @Test
    fun acceptsABandNamedAfterTheArtist() {
        val body = answer(track("All Along the Watchtower", "The Jimi Hendrix Experience", "Electric Ladyland"))
        assertEquals("xl:Electric Ladyland", DeezerCovers.pick(body, "Jimi Hendrix", "All Along The Watchtower"))
    }

    @Test
    fun anErrorAnswerThrows() {
        assertFailsWith<IllegalStateException> {
            DeezerCovers.pick("""{"error": {"type": "Exception", "message": "Quota limit exceeded", "code": 4}}""", "Toto", "Africa")
        }
    }
}
