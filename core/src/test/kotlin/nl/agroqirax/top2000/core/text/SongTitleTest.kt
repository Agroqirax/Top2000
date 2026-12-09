package nl.agroqirax.top2000.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

class SongTitleTest {
    @Test
    fun versionTagsAreCut() {
        assertEquals("Spirit Of Radio", SongTitle.short("Spirit Of Radio (Albumversie)"))
        assertEquals("No Woman No Cry", SongTitle.short("No Woman No Cry (Live)"))
        assertEquals("Shake It Off", SongTitle.short("Shake It Off (Taylor's Version)"))
        assertEquals("Impossible", SongTitle.short("Impossible (Orchestral Version Live at Abbey Road)"))
        assertEquals("Zij Gelooft In Mij", SongTitle.short("Zij Gelooft In Mij (2004)"))
        assertEquals("After Midnight", SongTitle.short("After Midnight (re-record 1970)"))
        assertEquals("Hotel California", SongTitle.short("Hotel California - 2013 Remaster"))
    }

    @Test
    fun onlyTheTagsAreCut() {
        assertEquals(
            "You Took The Words Right Out Of My Mouth (Hot Summer Night)",
            SongTitle.short("You Took The Words Right Out Of My Mouth (Hot Summer Night) (Albumversie)"),
        )
        assertEquals("Live Is Life", SongTitle.short("Live Is Life"))
    }

    @Test
    fun partsOfTheTitleStay() {
        listOf(
            "Sweet Dreams (Are Made Of This)",
            "December, 1963 (Oh, What A Night)",
            "Sinds 1 Dag Of 2 (32 Jaar)",
            "Shine On You Crazy Diamond (Pts. 1-5)",
            "Bohemian Rhapsody",
        ).forEach { assertEquals(it, SongTitle.short(it)) }
    }

    @Test
    fun aTitleThatIsOnlyATagStays() {
        assertEquals("(Live)", SongTitle.short("(Live)"))
    }
}
