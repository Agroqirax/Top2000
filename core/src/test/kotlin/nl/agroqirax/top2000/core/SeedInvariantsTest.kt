package nl.agroqirax.top2000.core

import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.seed.Seed
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Checks the committed seed asset (regenerate with `./gradlew :seedtool:run`). */
class SeedInvariantsTest {
    private val seed: Seed by lazy {
        val file = File("../app/src/main/assets/seed/seed.json.gz")
        NpoJson.decodeFromString(GZIPInputStream(file.inputStream()).bufferedReader().readText())
    }

    private fun historyOf(slug: String): Map<Int, Int> {
        val idx = seed.tracks.indexOfFirst { it.slug == slug }
        return seed.editions.mapNotNull { ed -> ed.tracks.indexOf(idx).takeIf { it >= 0 }?.let { ed.year to it + 1 } }.toMap()
    }

    @Test
    fun `every edition has 2000 distinct tracks`() {
        assertTrue(seed.editions.size >= 27)
        seed.editions.forEach {
            assertEquals(2000, it.tracks.size, "edition ${it.year}")
            assertEquals(2000, it.tracks.toSet().size, "duplicates in ${it.year}")
        }
    }

    @Test
    fun `NPO ids are unique across tracks`() {
        val all = seed.tracks.flatMap { it.npoIds }
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `known histories are complete`() {
        val bohemian = historyOf("queen/bohemian-rhapsody")
        assertEquals(seed.editions.size, bohemian.size)
        assertEquals(1, bohemian[1999])
        assertEquals(1, bohemian[2025])
        val papaoutai = historyOf("stromae/papaoutai")
        assertEquals(494, papaoutai[2024])
        assertEquals(685, papaoutai[2025])
        val clocks = historyOf("coldplay/clocks")
        assertEquals(10, clocks[2004])
        assertEquals(91, clocks[2025])
    }
}
