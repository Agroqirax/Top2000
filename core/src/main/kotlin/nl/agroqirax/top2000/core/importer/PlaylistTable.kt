package nl.agroqirax.top2000.core.importer

import java.text.Normalizer

/** A song as read from a file or a pasted line, before matching. */
data class ImportedSong(val artist: String, val title: String)

/**
 * Finds the title and artist columns of a playlist export by their header, so files from
 * Exportify ("Track Name", "Artist Name(s)"), TuneMyMusic ("Track name", "Artist name"),
 * Metrolist/YouTube Music ("Title", "Artist"), Excel sheets in Dutch ("Titel", "Artiest") and
 * the like all work without asking. When no header is recognised the caller lets the user pick.
 */
class PlaylistTable(val rows: List<List<String>>, dashed: Boolean = false) {
    val columnCount: Int = rows.maxOfOrNull { it.size } ?: 0

    /**
     * Column guesses from the first row, or null when it doesn't look like a header. A [dashed]
     * list is artist and title: the matcher also tries the other way round.
     */
    val detected: Columns? =
        if (dashed) Columns(title = 1, artist = 0, hasHeader = false) else rows.firstOrNull()?.let(::detect)

    data class Columns(val title: Int, val artist: Int, val hasHeader: Boolean)

    /** Songs using [columns]; rows without a title are skipped. */
    fun songs(columns: Columns): List<ImportedSong> =
        rows.drop(if (columns.hasHeader) 1 else 0).mapNotNull { row ->
            val title = row.getOrNull(columns.title)?.trim().orEmpty()
            val artist = row.getOrNull(columns.artist)?.trim().orEmpty()
            if (title.isEmpty()) null else ImportedSong(artist, title)
        }

    /** A few values of [column] to help the user recognise it. */
    fun sample(column: Int, hasHeader: Boolean, count: Int = 3): List<String> =
        rows.drop(if (hasHeader) 1 else 0).mapNotNull { it.getOrNull(column)?.trim()?.ifEmpty { null } }.take(count)

    private fun detect(header: List<String>): Columns? {
        val keys = header.map(::key)
        val title = keys.indexOfFirst { it in TITLE }.takeIf { it >= 0 }
            ?: keys.indexOfFirst { k -> TITLE_LOOSE.any { k.contains(it) } }.takeIf { it >= 0 }
            ?: return null
        val artist = keys.indexOfFirst { it in ARTIST }.takeIf { it >= 0 && it != title }
            ?: keys.withIndex().firstOrNull { (i, k) -> i != title && (k.contains("artist") || k.contains("artiest")) }?.index
            ?: return null
        return Columns(title, artist, hasHeader = true)
    }

    companion object {
        /**
         * A CSV file, or a plain list of "Artist - Title" lines (a .txt file, a note shared as
         * text), maybe numbered ("1. …"): split at the dash, as no CSV reader would.
         */
        fun read(text: String): PlaylistTable {
            val table = PlaylistTable(Csv.parse(text))
            if (table.detected != null) return table
            val lines = text.removePrefix("\uFEFF").lines().map { it.trim().replace(NUMBERING, "") }.filter { it.isNotEmpty() }
            val split = lines.map(::dashSplit)
            if (lines.isEmpty() || split.count { it != null } < lines.size * DASHED_SHARE) return table
            return PlaylistTable(lines.zip(split) { line, song -> listOf(song?.artist.orEmpty(), song?.title ?: line) }, dashed = true)
        }

        /** "Artist - Title", at the first dash: titles have more ("Hotel California - 2013 Remaster"). */
        fun dashSplit(s: String): ImportedSong? {
            val m = DASH.find(s) ?: return null
            val artist = s.substring(0, m.range.first).trim()
            val title = s.substring(m.range.last + 1).trim()
            return if (artist.isEmpty() || title.isEmpty()) null else ImportedSong(artist, title)
        }

        private val DASH = Regex("""\s+[-–—]\s+""")
        private val NUMBERING = Regex("""^\d{1,4}[.)]\s+""")

        /** Most lines must have a dash, or it's something else (a one-column file of titles). */
        private const val DASHED_SHARE = 0.8

        private val MARKS = Regex("\\p{Mn}+")
        private val NON_WORD = Regex("[^a-z0-9]+")

        private fun key(s: String) =
            Normalizer.normalize(s, Normalizer.Form.NFKD).replace(MARKS, "").lowercase().replace(NON_WORD, " ").trim()

        private val TITLE = setOf(
            "title", "track name", "track", "song", "song name", "name", "titel", "nummer", "track title", "song title",
        )
        private val TITLE_LOOSE = listOf("title", "titel", "track name", "song")
        private val ARTIST = setOf(
            "artist", "artist name s", "artist names", "artist name", "artists", "artist s", "artiest", "artiesten",
            "uitvoerende", "performer", "creator", "band",
        )
    }
}
