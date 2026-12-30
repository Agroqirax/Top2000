package nl.agroqirax.top2000.core.lyrics

import nl.agroqirax.top2000.core.npo.NpoJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// Made-up lyrics in the real formats (no copyrighted text in the repo).
class LyricsTest {
    @Test
    fun lrcWithRepeatsOffsetAndBlankLines() {
        val lines = Lrc.parse(
            """
            [ar:Someone]
            [offset:+500]
            [00:01.00]First line
            [00:05.50][01:10.25]Chorus line
            [00:09.123]
            [00:12]Third
            """.trimIndent(),
        )
        assertEquals(listOf(500L, 5000L, 8623L, 11500L, 69750L), lines.map { it.startMs })
        assertEquals(listOf("First line", "Chorus line", "", "Third", "Chorus line"), lines.map { it.text })
        assertEquals(5000L, lines[0].endMs)
        assertNull(lines.last().endMs)
    }

    @Test
    fun shortPausesGo() {
        val lines = Lrc.parse(
            """
            [00:01.00]One
            [00:04.00]
            [00:04.50]Two
            [00:08.00]
            [00:10.00]
            [00:12.00]Three
            [00:15.00]
            """.trimIndent(),
        ).withoutShortPauses()
        // Half a second goes; two of two seconds in a row are one of four; the end stays.
        assertEquals(listOf("One", "Two", "", "Three", ""), lines.map { it.text })
        assertEquals(8000L, lines[2].startMs)
        assertEquals(12_000L, lines[2].endMs)
    }

    @Test
    fun lineAtPosition() {
        val lyrics = Lyrics(listOf(LyricLine(1000, null, "a"), LyricLine(4000, null, "b"), LyricLine(9000, null, "c")), true)
        assertEquals(-1, lyrics.lineAt(500))
        assertEquals(0, lyrics.lineAt(1000))
        assertEquals(1, lyrics.lineAt(8999))
        assertEquals(2, lyrics.lineAt(60_000))
    }

    @Test
    fun picksTheVersionThatMatchesTheRadioPlay() {
        val results = NpoJson.decodeFromString<List<LrclibTrack>>(
            """[
              {"id":1,"trackName":"Song","duration":412.0,"syncedLyrics":"[00:01.00]live"},
              {"id":2,"trackName":"Song","duration":233.0,"plainLyrics":"x"},
              {"id":3,"trackName":"Song","duration":236.0,"syncedLyrics":"[00:01.00]album"},
              {"id":4,"trackName":"Song","duration":214.0,"syncedLyrics":"[00:01.00]edit"}
            ]""",
        )
        assertEquals(3L, LyricsPicker.pickLrclib(results, 234.0)?.id)
        assertEquals(4L, LyricsPicker.pickLrclib(results, 215.0)?.id)
        assertNull(LyricsPicker.pickLrclib(results, 300.0))
        assertEquals(1L, LyricsPicker.pickLrclib(results, null)?.id)
    }

    @Test
    fun fallbackTitleDropsNpoVersionNotes() {
        assertEquals("Child In Time", LyricsPicker.fallbackTitle("Child In Time (Albumversie)"))
        assertEquals("Another Brick In The Wall", LyricsPicker.fallbackTitle("Another Brick In The Wall (Part 1 Albumversie)"))
        assertEquals("Satisfaction", LyricsPicker.fallbackTitle("(I Can't Get No) Satisfaction"))
        assertEquals("Wonderful Life", LyricsPicker.fallbackTitle("Wonderful Life [Live]"))
        assertNull(LyricsPicker.fallbackTitle("Bohemian Rhapsody"))
        assertNull(LyricsPicker.fallbackTitle("(Untitled)"))
    }
}
