package nl.agroqirax.top2000.core.seed

import kotlinx.serialization.Serializable
import nl.agroqirax.top2000.core.npo.NpoJson

/**
 * Release years from the Dutch Wikipedia page "Lijst van Radio 2-Top 2000's" (CC BY-SA 4.0): one
 * table of every song ever in the list, with its year and its position in every edition.
 *
 * NPO's chart data has no years. Rows are matched to our songs by placement ("#1375 in 1999"),
 * not by name, so differences in spelling or "(Albumversie)" suffixes don't matter.
 */
class ReleaseYears private constructor(
    private val years: IntArray,
    private val rowAt: Map<Long, Int>,
    val editions: List<Int>,
) {
    val rows: Int get() = years.size

    /**
     * The year of the row that most of [placements] (edition year to position) point at, or null
     * when none do. A song is in one row, so a majority outvotes the odd typo in the table.
     */
    fun yearFor(placements: Collection<Pair<Int, Int>>): Int? {
        val votes = placements.mapNotNull { (edition, position) -> rowAt[key(edition, position)] }
            .groupingBy { it }.eachCount()
        val row = votes.maxByOrNull { it.value }?.key ?: return null
        return years[row].takeIf { it > 0 }
    }

    /** True when [placements] point at more than one row: worth a look in the build report. */
    fun isAmbiguous(placements: Collection<Pair<Int, Int>>): Boolean =
        placements.mapNotNullTo(HashSet()) { (edition, position) -> rowAt[key(edition, position)] }.size > 1

    @Serializable
    private class ParseResponse(val parse: Parse)

    @Serializable
    private class Parse(val title: String = "", val revid: Long? = null, val wikitext: String)

    companion object {
        const val PAGE = "Lijst van Radio 2-Top 2000's"

        /** The MediaWiki API request for the page's wikitext (one request, ~250 KB gzipped). */
        const val API_URL = "https://nl.wikipedia.org/w/api.php?action=parse&format=json&formatversion=2" +
            "&prop=wikitext%7Crevid&page=Lijst_van_Radio_2-Top_2000%27s"

        /** Parses an [API_URL] response; returns the table and the page revision it came from. */
        fun fromApiResponse(json: String): Pair<ReleaseYears, Long?> {
            val parse = NpoJson.decodeFromString<ParseResponse>(json).parse
            return parse(parse.wikitext) to parse.revid
        }

        /**
         * Parses the page's wikitext. The header row names the columns: "Jaar" is the release
         * year and two-digit headers ("99", "00" … "25") are editions.
         */
        fun parse(wikitext: String): ReleaseYears {
            val start = wikitext.indexOf("{|")
            require(start >= 0) { "No table on the page" }
            val table = wikitext.substring(start).substringBefore("\n|}")
            var yearColumn = -1
            var editionColumns: List<Pair<Int, Int>> = emptyList()
            val years = ArrayList<Int>()
            val rowAt = HashMap<Long, Int>()
            // Rows start at "|-" (its line may carry attributes); the first chunk is the "{|" line.
            for (raw in table.split("\n|-")) {
                val row = raw.substringAfter('\n', "").trim()
                when {
                    row.startsWith("|+") -> Unit // caption
                    row.startsWith("!") -> {
                        val header = cells(row.removePrefix("!"), "!")
                        yearColumn = header.indexOfFirst { it.equals("Jaar", ignoreCase = true) }
                        editionColumns = header.mapIndexedNotNull { i, h -> editionYear(h)?.let { i to it } }
                    }
                    row.startsWith("|") && yearColumn >= 0 -> {
                        val cells = cells(row.removePrefix("|"), "|")
                        val index = years.size
                        years += YEAR.find(cells.getOrElse(yearColumn) { "" })?.value?.toInt() ?: 0
                        for ((column, edition) in editionColumns) {
                            val position = cells.getOrNull(column)?.toIntOrNull() ?: continue
                            rowAt.putIfAbsent(key(edition, position), index)
                        }
                    }
                }
            }
            require(yearColumn >= 0 && editionColumns.isNotEmpty()) { "Table header not found (no Jaar / edition columns)" }
            return ReleaseYears(years.toIntArray(), rowAt, editionColumns.map { it.second })
        }

        /**
         * Cells of one row, written inline ("a || b") or one per line ("\n| b"). Header rows
         * ([marker] "!") may separate cells with "!!" as well as "||".
         */
        private fun cells(row: String, marker: String): List<String> =
            row.replace("\n$marker", "||").replace("$marker$marker", "||").split("||").map(::cellValue)

        /** The visible value: without footnotes and a "style=… |" prefix, and with links unwrapped. */
        private fun cellValue(cell: String): String {
            var c = cell.replace(REF, "")
            if (!c.contains("[[")) c = c.substringAfterLast('|')
            return c.replace(LINK) { it.groupValues[1] }.trim()
        }

        /** "99" → 1999, "00" → 2000, "25" → 2025: the list started in 1999. */
        private fun editionYear(header: String): Int? {
            val yy = header.trim().takeIf { it.length == 2 }?.toIntOrNull() ?: return null
            return if (yy == 99) 1999 else 2000 + yy
        }

        private fun key(edition: Int, position: Int): Long = edition.toLong() * 10_000 + position

        private val YEAR = Regex("""\b(1[89]|20)\d{2}\b""")
        private val REF = Regex("""<ref[^>]*/>|<ref[^>]*>.*?</ref>""", RegexOption.DOT_MATCHES_ALL)
        private val LINK = Regex("""\[\[(?:[^|\]]*\|)?([^\]]*)]]""")
    }
}
