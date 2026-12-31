package nl.agroqirax.top2000.core.ads

import nl.agroqirax.top2000.core.ads.Jingle.Kind.CLOSE
import nl.agroqirax.top2000.core.ads.Jingle.Kind.OPEN
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** With the jingles of the broadcast of 2026-12-30. */
class AdBreaksTest {
    private fun at(time: String) = LocalDateTime.parse("2026-12-30T$time").atZone(ZoneId.of("Europe/Amsterdam")).toInstant().toEpochMilli()

    private val eleven = listOf(
        Jingle(OPEN, at("22:58:40.4")), Jingle(CLOSE, at("23:00:18.5")),
        Jingle(OPEN, at("23:02:17.6")), Jingle(CLOSE, at("23:04:36.5")),
    )

    private fun silent(time: String, jingles: List<Jingle> = eleven, songs: List<Long> = emptyList(), news: Boolean = false) =
        AdBreaks.mutedAt(at(time), jingles, songs, news) != null

    @Test
    fun `silent for the ads and the sponsors around them, not for the news`() {
        assertFalse(silent("22:58:31"))
        assertTrue(silent("22:58:33"))
        assertTrue(silent("23:00:19"))
        assertFalse(silent("23:00:21"))
        assertFalse(silent("23:02:17"))
        assertTrue(silent("23:02:18"))
        assertTrue(silent("23:04:42"))
        assertFalse(silent("23:04:44"))
    }

    @Test
    fun `silent for the news too`() {
        for (time in listOf("22:58:33", "23:00:19", "23:01:00", "23:02:17", "23:03:00", "23:04:42")) assertTrue(silent(time, news = true), time)
        assertFalse(silent("22:58:31", news = true))
        assertFalse(silent("23:04:44", news = true))
    }

    @Test
    fun `says what it's silent for`() {
        fun muted(time: String) = AdBreaks.mutedAt(at(time), eleven, emptyList(), news = true)
        assertEquals(listOf(Muted.ADS, Muted.NEWS, Muted.ADS, null), listOf("22:59:00", "23:01:00", "23:03:00", "23:05:00").map(::muted))
    }

    @Test
    fun `the news ends without ads after it`() {
        val midnight = listOf(Jingle(OPEN, at("22:57:12.8")), Jingle(CLOSE, at("23:00:01.9")))
        assertFalse(silent("23:01:00", midnight))
        assertTrue(silent("23:01:00", midnight, news = true))
        assertFalse(silent("23:02:46", midnight, news = true))
        assertFalse(silent("23:02:30", midnight, listOf(at("23:02:20")), news = true))
    }

    @Test
    fun `a song or enough time ends ads whose last jingle was missed`() {
        val missed = eleven.take(3)
        assertTrue(silent("23:05:00", missed))
        assertFalse(silent("23:05:00", missed, listOf(at("22:55:00"), at("23:04:55"))))
        assertTrue(silent("23:04:50", missed, listOf(at("23:04:55"))), "a song still to come")
        assertFalse(silent("23:08:18", missed))
    }

    @Test
    fun `songs don't matter while the last jingle is known`() {
        assertTrue(silent("23:04:30", songs = listOf(at("23:04:00"))))
    }

    @Test
    fun `tuning in during the ads`() {
        val later = listOf(Jingle(CLOSE, at("23:04:36.5")))
        assertTrue(silent("23:04:25", later))
        assertFalse(silent("23:04:44", later))
    }

    @Test
    fun `nothing heard, or not around the hour`() {
        assertFalse(silent("22:59:00", emptyList(), news = true))
        assertFalse(silent("22:30:00", listOf(Jingle(OPEN, at("22:29:00")))))
        assertFalse(silent("21:59:00"), "another hour's")
        assertEquals(listOf(false, true, true, true, false), listOf("22:51:59", "22:52:00", "23:00:00", "23:10:00", "23:10:01").map { AdBreaks.near(at(it)) })
    }
}
