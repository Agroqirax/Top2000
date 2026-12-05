package nl.agroqirax.top2000.core.lyrics

import nl.agroqirax.top2000.core.npo.NpoJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun ttmlLinesFromWordSpans() {
        val xml = """<?xml version="1.0" encoding="utf-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
              <p begin="00:00:01.200" end="00:00:03.000"><span begin="00:00:01.200" end="00:00:01.800">Hello</span> <span begin="00:00:01.800" end="00:00:03.000">there</span></p>
              <p begin="00:00:04.000" end="00:00:06.500"><span begin="4s" end="5s">Second</span>
                <span begin="5s" end="6.5s">line</span></p>
            </div></body></tt>"""
        val lines = Ttml.parse(xml)
        assertEquals(listOf(LyricLine(1200, 3000, "Hello there"), LyricLine(4000, 6500, "Second line")), lines)
        assertEquals(3_723_400L, Ttml.time("01:02:03.4"))
        assertEquals(62_345L, Ttml.time("01:02.345"))
        assertEquals(1_500L, Ttml.time("1500ms"))
    }

    @Test
    fun ttmlRejectsEntities() {
        val evil = """<?xml version="1.0"?><!DOCTYPE tt [<!ENTITY x SYSTEM "file:///etc/passwd">]><tt><body><div><p begin="1s">&x;</p></div></body></tt>"""
        assertTrue(runCatching { Ttml.parse(evil) }.isFailure)
    }

    @Test
    fun lineAtPosition() {
        val lyrics = Lyrics(listOf(LyricLine(1000, null, "a"), LyricLine(4000, null, "b"), LyricLine(9000, null, "c")), true, LyricsSource.LRCLIB)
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
    fun unisonEnvelope() {
        val r = NpoJson.decodeFromString<UnisonResponse>(
            """{"success":true,"data":{"id":7,"videoId":"abcdefghijk","song":"Song","artist":"Band","format":"ttml","syncType":"richsync",
               "lyrics":"<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div><p begin=\"00:00:02.000\" end=\"00:00:03.000\">Hi</p></div></body></tt>",
               "submitter":{"keyId":"k1","displayName":"someone","tier":"elite"},"matchedBy":"song_artist"}}""",
        )
        val lyrics = LyricsPicker.fromUnison(r.data!!)!!
        assertEquals(LyricsSource.UNISON, lyrics.source)
        assertEquals("someone", lyrics.submitter)
        assertEquals(listOf(LyricLine(2000, 3000, "Hi")), lyrics.lines)
        assertEquals(false, NpoJson.decodeFromString<UnisonResponse>("""{"success":false,"error":"Lyrics not found","code":"NOT_FOUND"}""").success)
    }
}
