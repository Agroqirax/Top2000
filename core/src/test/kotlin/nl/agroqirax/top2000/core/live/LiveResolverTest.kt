package nl.agroqirax.top2000.core.live

import nl.agroqirax.top2000.core.npo.MiniplayerResponse
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.npo.parseNpoLocalTime
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.core.seed.Seed
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveResolverTest {
    private fun fixture(name: String): MiniplayerResponse =
        NpoJson.decodeFromString(javaClass.getResource("/fixtures/$name")!!.readText())

    private val seed: Seed by lazy {
        NpoJson.decodeFromString(GZIPInputStream(File("../app/src/main/assets/seed/seed.json.gz").inputStream()).bufferedReader().readText())
    }
    private val schedule2025: Schedule by lazy {
        val e = seed.editions.first { it.year == 2025 }
        Schedule(LongArray(2000) { i -> e.plannedOffsets!![i].takeIf { it >= 0 }?.let { e.plannedStart!! + it } ?: 0L })
    }
    private val slug2025 = "npo-radio-2-top-2000-van-2025-12-25"
    private fun at(local: String) = parseNpoLocalTime(local)!!

    @Test
    fun `miniplayer plays parse newest first with chart positions`() {
        val plays = Play.from(fixture("miniplayer-top2000-2025-12-27T1355.json"))
        assertEquals(listOf(1214, 1215, 1216), plays.map { it.chartPosition })
        assertEquals(at("2025-12-27 13:51:01"), plays.first().start)
        assertEquals(slug2025, plays.first().chartSlug)
    }

    @Test
    fun `song confirmed by the miniplayer while it plays`() {
        val plays = Play.from(fixture("miniplayer-top2000-2025-12-27T1355.json"))
        val onAir = LiveResolver(schedule2025, slug2025, emptyMap()).resolve(plays, at("2025-12-27 13:52:30"))
        assertEquals(1214, onAir.position)
        assertTrue(onAir.confirmed)
        assertEquals(at("2025-12-27 13:51:01"), onAir.start)
        assertEquals(1214, onAir.anchor?.position)
    }

    @Test
    fun `the last song stays on a little while NPO may list the next one late`() {
        val plays = Play.from(fixture("miniplayer-top2000-2025-12-27T1355.json"))
        val resolver = LiveResolver(schedule2025, slug2025, emptyMap())
        // #1214 ended at 13:54:09.
        assertEquals(1214, resolver.resolve(plays, at("2025-12-27 13:54:20")).position)
        assertEquals(OnAir.Source.NPO, resolver.resolve(plays, at("2025-12-27 13:54:20")).source)
        assertFalse(resolver.resolve(plays, at("2025-12-27 13:54:09") + LiveResolver.HOLD_SECONDS).hasSong)
    }

    @Test
    fun `between songs no song is on and the next position is coming`() {
        val plays = Play.from(fixture("miniplayer-top2000-2025-12-27T1355.json"))
        // Snapshot time: #1214 ended at 13:54:09 and #1213 had not been registered yet.
        val onAir = LiveResolver(schedule2025, slug2025, emptyMap()).resolve(plays, at("2025-12-27 13:55:24"))
        assertNull(onAir.position)
        assertFalse(onAir.hasSong)
        assertEquals(1213, onAir.upcoming)
    }

    @Test
    fun `a song listed ahead of the listener takes over when they hear it start`() {
        fun play(title: String, from: String, until: String) = Play(null, "A", title, null, at(from), at(until), null, null)
        // As listed 2026-12-08: the new song started 8 s before the old one's listed end (a crossfade).
        val plays = listOf(
            play("Flower In A Hurricane", "2026-12-08 20:17:34", "2026-12-08 20:20:15"),
            play("Life In Technicolor II", "2026-12-08 20:14:09", "2026-12-08 20:17:42"),
        )
        val resolver = LiveResolver(Schedule(LongArray(0)), null, emptyMap())
        assertEquals("Life In Technicolor II", resolver.resolve(plays, at("2026-12-08 20:17:30")).play?.title)
        assertEquals("Flower In A Hurricane", resolver.resolve(plays, at("2026-12-08 20:17:34")).play?.title)

        // Talk between them: the old one ends at its end, no holding on with a new one listed.
        val talk = listOf(
            play("Next", "2026-12-08 20:19:00", "2026-12-08 20:22:00"),
            play("Life In Technicolor II", "2026-12-08 20:14:09", "2026-12-08 20:17:42"),
        )
        assertFalse(resolver.resolve(talk, at("2026-12-08 20:17:45")).hasSong)
        assertEquals("Next", resolver.resolve(talk, at("2026-12-08 20:19:00")).play?.title)
    }

    @Test
    fun `offline the plan decides`() {
        val onAir = LiveResolver(schedule2025, slug2025, emptyMap()).resolve(emptyList(), at("2025-12-27 13:52:30"), npoAvailable = false)
        assertFalse(onAir.confirmed)
        assertEquals(OnAir.Source.PLAN, onAir.source)
        val plannedNow = schedule2025.order.last { schedule2025.planned(it)!! <= at("2025-12-27 13:52:30") }
        assertEquals(plannedNow, onAir.position)
    }

    @Test
    fun `outside the broadcast the radio song is shown without a position`() {
        val plays = Play.from(fixture("miniplayer-regular-2026-12-05.json"))
        val onAir = LiveResolver(Schedule(LongArray(0)), null, mapOf(plays.first().npoId!! to 5)).resolve(plays, at("2026-12-05 02:22:00"))
        assertNull(onAir.position)
        assertEquals("Sebastian", onAir.play?.title)
        assertTrue(onAir.confirmed)
    }

    @Test
    fun `programmes come with the plays`() {
        val programmes = Programme.from(fixture("miniplayer-top2000-2025-12-27T1355.json"))
        val now = programmes.first { it.isOnAt(at("2025-12-27 13:55:00")) }
        assertEquals("NPO Radio 2 Top 2000", now.name)
        assertEquals(listOf("Annemieke Schollaardt"), now.presenters)
        assertTrue(now.imageUrl!!.endsWith("width=1200"))
        assertEquals(at("2025-12-27 14:00:00"), programmes[1].start)
    }

    @Test
    fun `a programme stays known until the listener has heard it end`() {
        fun programme(name: String, from: String, until: String) = Programme(name, emptyList(), null, at(from), at(until))
        val night = programme("Night", "2026-12-28 00:00:00", "2026-12-28 02:00:00")
        val early = programme("Early", "2026-12-28 02:00:00", "2026-12-28 04:00:00")
        val morning = programme("Morning", "2026-12-28 04:00:00", "2026-12-28 06:00:00")
        val known = listOf(night, early)

        // NPO is past the change, the listener isn't yet.
        assertEquals(listOf(night, early, morning), Programme.merge(known, listOf(early, morning), at("2026-12-28 01:59:35")))
        assertEquals(listOf(early, morning), Programme.merge(known, listOf(early, morning), at("2026-12-28 02:00:05")))
        // The one on now is missing from the answer.
        assertEquals(listOf(early, morning), Programme.merge(known, listOf(morning), at("2026-12-28 02:00:30")))
        // Changed times: the latest answer counts.
        val longer = programme("Night", "2026-12-28 00:00:00", "2026-12-28 03:00:00")
        assertEquals(listOf(longer), Programme.merge(known, listOf(longer), at("2026-12-28 01:00:00")))
    }
}
