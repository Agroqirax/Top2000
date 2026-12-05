package nl.agroqirax.top2000.core

import nl.agroqirax.top2000.core.identity.MatchKind
import nl.agroqirax.top2000.core.identity.MergeInput
import nl.agroqirax.top2000.core.identity.TrackIndex
import nl.agroqirax.top2000.core.identity.TrackMerger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class TrackMergerTest {
    private fun e(pos: Int, prev: Int?, id: String?, artist: String, title: String, slug: String? = null) =
        MergeInput(pos, prev, id, artist, title, slug)

    @Test
    fun `changed UUID is linked through the previous position`() {
        val index = TrackIndex()
        TrackMerger.merge(index, 2024, listOf(e(1, 0, "a", "Queen", "Bohemian Rhapsody")))
        val r = TrackMerger.merge(index, 2025, listOf(e(1, 1, "b", "Queen", "Bohemian Rhapsody")))
        assertEquals("a", r.entries.single().canonicalId)
        assertEquals(MatchKind.PREVIOUS_POSITION, r.entries.single().matchedBy)
        assertEquals("a", index.canonicalForNpoId("b"))
    }

    @Test
    fun `reused UUID goes to the best matching song (Papaoutai 2025)`() {
        val index = TrackIndex()
        TrackMerger.merge(index, 2024, listOf(
            e(494, 0, "papa", "Stromae", "Papaoutai", "stromae/papaoutai"),
            e(685, 0, "alors", "Stromae", "Alors On Danse", "stromae/alors-on-danse"),
        ))
        val r = TrackMerger.merge(index, 2025, listOf(
            e(685, 494, "alors", "Stromae", "Papaoutai", "stromae/papaoutai"),
            e(971, 685, "alors-new", "Stromae", "Alors On Danse", "stromae/alors-on-danse"),
        ))
        assertEquals("papa", r.entries.first { it.position == 685 }.canonicalId)
        assertEquals("alors", r.entries.first { it.position == 971 }.canonicalId)
        // The original owner keeps the reused UUID.
        assertEquals("alors", index.canonicalForNpoId("alors"))
    }

    @Test
    fun `cover sharing the original's UUID stays separate (Clocks 2022)`() {
        val index = TrackIndex()
        TrackMerger.merge(index, 2021, listOf(
            e(116, 0, "clocks", "Coldplay", "Clocks", "coldplay/clocks"),
            e(1577, 0, "rdm", "Coldplay & Buena Vista Social Club", "Clocks", "coldplay-buena-vista-social-club/clocks-rhythms-del-mundo"),
        ))
        val r = TrackMerger.merge(index, 2022, listOf(
            e(89, 116, "clocks", "Coldplay", "Clocks", "coldplay/clocks"),
            e(1777, 1577, "clocks", "Coldplay & Buena Vista Social Club", "Clocks (Rhythms Del Mundo)", "coldplay-buena-vista-social-club/clocks-rhythms-del-mundo"),
        ))
        assertEquals("clocks", r.entries.first { it.position == 89 }.canonicalId)
        assertEquals("rdm", r.entries.first { it.position == 1777 }.canonicalId)
    }

    @Test
    fun `nonsense previous link is rejected and the name decides`() {
        val index = TrackIndex()
        TrackMerger.merge(index, 2023, listOf(
            e(1979, 0, "missen", "Thomas Acda, Kraantje Pappie & Rolf Sanchez", "Missen Zou"),
            e(1990, 0, "rlh", "Pink Floyd", "Run Like Hell"),
        ))
        val r = TrackMerger.merge(index, 2024, listOf(e(1985, 1979, "rlh-new", "Pink Floyd", "Run Like Hell (Albumversie)")))
        assertEquals("rlh", r.entries.single().canonicalId)
        assertEquals(1, r.rejected.size)
    }

    @Test
    fun `re-entry is found through the history slug`() {
        val index = TrackIndex()
        TrackMerger.merge(index, 2020, listOf(e(5, 0, "x", "A-ha", "Take On Me", "a-ha/take-on-me")))
        TrackMerger.merge(index, 2021, listOf(e(5, 0, "y", "Someone", "Else", "someone/else")))
        val r = TrackMerger.merge(index, 2022, listOf(e(7, 0, "z", "a-ha", "Take on me", "a-ha/take-on-me")))
        assertEquals("x", r.entries.single().canonicalId)
        assertEquals(MatchKind.HISTORY_SLUG, r.entries.single().matchedBy)
    }

    @Test
    fun `missing UUID still gets a unique id`() {
        val index = TrackIndex()
        val r = TrackMerger.merge(index, 2021, listOf(e(1, 0, null, "A", "B"), e(2, 0, null, "C", "D")))
        assertNotEquals(r.entries[0].canonicalId, r.entries[1].canonicalId)
    }
}
