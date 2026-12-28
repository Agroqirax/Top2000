package nl.agroqirax.top2000.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistIndexTest {
    private val songs = listOf(
        "David Guetta & Sia" to "Titanium", "Sia" to "Chandelier", "Asia" to "Heat Of The Moment",
        "Queens Of The Stone Age" to "No One Knows", "Queens Of The Stone Age" to "Go With The Flow",
        "Queen" to "Bohemian Rhapsody", "Beyoncé" to "Halo", "The Beatles" to "Yesterday",
        "Elton John" to "Rocket Man", "Elton John" to "Your Song", "John Legend" to "All Of Me",
    )
    private val credits = ArtistCredits(songs.map { it.first })
    private val index = ArtistIndex(songs, { it.first }, credits::split)

    private fun names(query: String) = index.find(query).map { it.name }

    @Test fun `finds artists by the start of a word, not inside one`() {
        assertEquals(listOf("Sia"), names("sia"))
        assertEquals(listOf("Queens Of The Stone Age"), names("stone age"))
        assertEquals(emptyList(), names("chandelier"))
        assertEquals(emptyList(), names(" "))
    }

    @Test fun `an artist has the songs with others too`() {
        assertEquals(listOf("Titanium", "Chandelier"), index.find("sia").single().songs.map { it.second })
        assertEquals(listOf("Titanium"), index.find("guetta").single().songs.map { it.second })
    }

    @Test fun `the name itself comes first, then names starting with it`() {
        assertEquals(listOf("Queen", "Queens Of The Stone Age"), names("queen"))
        assertEquals(listOf("John Legend", "Elton John"), names("john"))
    }

    @Test fun `accents and The don't matter`() {
        assertEquals(listOf("Beyoncé"), names("beyonce"))
        assertEquals(listOf("The Beatles"), names("the beatles"))
        assertEquals(listOf("The Beatles"), names("beat"))
    }
}
