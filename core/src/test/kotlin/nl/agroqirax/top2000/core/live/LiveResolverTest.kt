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

    private val schedule2025: Schedule by lazy {
        val seed: Seed = NpoJson.decodeFromString(
            GZIPInputStream(File("../app/src/main/assets/seed/seed.json.gz").inputStream()).bufferedReader().readText(),
        )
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
    fun `between songs the next position is pending`() {
        val plays = Play.from(fixture("miniplayer-top2000-2025-12-27T1355.json"))
        // Snapshot time: #1214 ended at 13:54:09 and #1213 had not been registered yet.
        val onAir = LiveResolver(schedule2025, slug2025, emptyMap()).resolve(plays, at("2025-12-27 13:55:24"))
        assertEquals(1213, onAir.position)
        assertFalse(onAir.confirmed)
    }

    @Test
    fun `offline the plan decides`() {
        val onAir = LiveResolver(schedule2025, slug2025, emptyMap()).resolve(emptyList(), at("2025-12-27 13:52:30"))
        assertFalse(onAir.confirmed)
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
}
