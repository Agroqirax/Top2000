package nl.agroqirax.top2000.core.seed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseYearsTest {
    // Shaped like the real page (2026-12-05), cut down to four editions and a few songs.
    private val wikitext = """
        De tabel hieronder bevat een samenvoeging van alle lijsten.

        {{Sticky header}}
        {| class="wikitable sortable sticky-header top2000-lijst"
        |-
        !Artiest||Titel||Jaar||{{Abbr|HP|Hoogste behaalde positie}}||99||00||24||25
        |-
        |[[Queen (hoofdbetekenis)|Queen]]||[[Bohemian Rhapsody (hoofdbetekenis)|Bohemian Rhapsody]]||1975||1||1||1||1||1
        |-
        |[[Coldplay]]||[[Fix You]]||2005||2||×||×||5||4
        |- style="background:#eee"
        |[[Pink Floyd]]
        |[[Arnold Layne]]<ref>Single uit 1967</ref>
        |1973
        |1073
        |—
        |style="font-weight:bold" | 1073
        |—
        |—
        |}

        [[Categorie:Lijsten van liederen]]
    """.trimIndent()

    private val table = ReleaseYears.parse(wikitext)

    @Test
    fun readsTheEditionColumnsAndRows() {
        assertEquals(listOf(1999, 2000, 2024, 2025), table.editions)
        assertEquals(3, table.rows)
    }

    @Test
    fun findsTheYearByPlacement() {
        assertEquals(1975, table.yearFor(listOf(1999 to 1, 2025 to 1)))
        assertEquals(2005, table.yearFor(listOf(2025 to 4)))
        // Cells one per line, with a footnote and a styled cell.
        assertEquals(1973, table.yearFor(listOf(2000 to 1073)))
    }

    @Test
    fun theMajorityWinsOverATypo() {
        val placements = listOf(1999 to 1, 2000 to 1, 2024 to 5)
        assertEquals(1975, table.yearFor(placements))
        assertTrue(table.isAmbiguous(placements))
        assertFalse(table.isAmbiguous(listOf(1999 to 1, 2000 to 1)))
    }

    @Test
    fun unknownPlacementsHaveNoYear() {
        assertNull(table.yearFor(listOf(2025 to 1999)))
        assertNull(table.yearFor(emptyList()))
    }

    @Test
    fun readsTheApiResponse() {
        val json = """{"parse":{"title":"Lijst van Radio 2-Top 2000's","pageid":1,"revid":72340721,"wikitext":${kotlinx.serialization.json.JsonPrimitive(wikitext)}}}"""
        val (parsed, revision) = ReleaseYears.fromApiResponse(json)
        assertEquals(72340721L, revision)
        assertEquals(1975, parsed.yearFor(listOf(2024 to 1)))
    }
}
