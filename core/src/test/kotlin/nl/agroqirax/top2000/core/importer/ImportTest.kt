package nl.agroqirax.top2000.core.importer

import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.seed.Seed
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CsvTest {
    @Test
    fun quotesSeparatorsAndLineBreaks() {
        val text = "\uFEFFTrack Name,Artist Name(s)\r\n\"Under Pressure - Remastered 2011\",\"Queen, David Bowie\"\r\n\"Say \"\"Hi\"\"\",\"A\nB\"\r\n\r\n"
        assertEquals(
            listOf(
                listOf("Track Name", "Artist Name(s)"),
                listOf("Under Pressure - Remastered 2011", "Queen, David Bowie"),
                listOf("Say \"Hi\"", "A\nB"),
            ),
            Csv.parse(text),
        )
    }

    @Test
    fun detectsSemicolonsAndTabs() {
        assertEquals(';', Csv.detectDelimiter("Titel;Artiest\n\"Zij, gelooft\";Hazes"))
        assertEquals('\t', Csv.detectDelimiter("Title\tArtist\nA\tB"))
        assertEquals(listOf(listOf("Zij gelooft in mij", "André Hazes")), Csv.parse("Zij gelooft in mij;André Hazes"))
    }
}

class PlaylistTableTest {
    private fun columns(header: String) = PlaylistTable(Csv.parse("$header\nx,y,z,w")).detected

    @Test
    fun knownExporters() {
        // Exportify
        assertEquals(PlaylistTable.Columns(1, 3, true), columns("Track URI,Track Name,Album Name,Artist Name(s)"))
        // TuneMyMusic
        assertEquals(PlaylistTable.Columns(0, 1, true), columns("Track name,Artist name,Album,Playlist name"))
        // Metrolist / generic
        assertEquals(PlaylistTable.Columns(0, 1, true), columns("Title,Artist,Album,Duration"))
        // Dutch spreadsheet
        assertEquals(PlaylistTable.Columns(1, 0, true), PlaylistTable(Csv.parse("Artiest;Titel\nQueen;Bohemian Rhapsody")).detected)
        // No header: the user has to pick
        assertNull(PlaylistTable(Csv.parse("Bohemian Rhapsody,Queen")).detected)
    }
}

class TrackMatcherTest {
    private val matcher by lazy {
        val seed = NpoJson.decodeFromString<Seed>(
            GZIPInputStream(File("../app/src/main/assets/seed/seed.json.gz").inputStream()).bufferedReader().readText(),
        )
        val best = HashMap<Int, Int>()
        seed.editions.forEach { ed -> ed.tracks.forEachIndexed { i, t -> best[t] = minOf(best[t] ?: Int.MAX_VALUE, i + 1) } }
        TrackMatcher(seed.tracks.mapIndexed { i, t -> MatchCandidate(t.id, t.artist, t.title, best[i]) })
    }

    private fun sure(artist: String, title: String, expectArtist: String, expectTitle: String) {
        val r = matcher.match(ImportedSong(artist, title))
        assertEquals(MatchQuality.SURE, r.quality, "$artist - $title → ${r.candidates}")
        assertEquals(expectArtist to expectTitle, r.best!!.artist to r.best!!.title)
    }

    @Test
    fun streamingServiceSpellings() {
        sure("Queen", "Bohemian Rhapsody - Remastered 2011", "Queen", "Bohemian Rhapsody")
        sure("Eagles", "Hotel California - 2013 Remaster", "Eagles", "Hotel California")
        sure("Queen, David Bowie", "Under Pressure - Remastered 2011", "Queen & David Bowie", "Under Pressure")
        sure("The Beatles", "Hey Jude - Remastered 2015", "The Beatles", "Hey Jude")
        sure("André Hazes", "Zij gelooft in mij", "André Hazes", "Zij Gelooft In Mij (2004)")
        sure("Billy Joel", "Piano Man", "Billy Joel", "Piano Man")
    }

    @Test
    fun swappedPastedLine() {
        val r = matcher.match(ImportedSong("Bohemian Rhapsody", "Queen"))
        assertEquals("Bohemian Rhapsody", r.best?.title)
    }

    @Test
    fun perturbedSeedSongsFindThemselves() {
        val seed = NpoJson.decodeFromString<Seed>(
            GZIPInputStream(File("../app/src/main/assets/seed/seed.json.gz").inputStream()).bufferedReader().readText(),
        )
        val variants = listOf<(String, String) -> ImportedSong>(
            { a, t -> ImportedSong(a.lowercase(), "$t - Remastered 2011") },
            { a, t -> ImportedSong(a.removePrefix("The "), t.uppercase()) },
            { a, t -> ImportedSong(a.replace(" & ", ", "), t.replace("'", "")) },
        )
        var sure = 0
        var wrong = 0
        val misses = ArrayList<String>()
        seed.tracks.forEachIndexed { i, t ->
            val r = matcher.match(variants[i % variants.size](t.artist, t.title))
            if (r.quality == MatchQuality.SURE) {
                // Same artist+title under another id (re-recordings) counts as right.
                if (r.best!!.artist.equals(t.artist, true) && r.best!!.title.equals(t.title, true)) {
                    sure++
                } else {
                    wrong++
                    misses += "WRONG ${t.artist} - ${t.title} → ${r.best!!.artist} - ${r.best!!.title}"
                }
            } else {
                misses += "${t.artist} - ${t.title} → ${r.quality} ${r.best?.let { it.artist + " - " + it.title }}"
            }
        }
        println("matched ${sure}/${seed.tracks.size}, wrong $wrong; e.g. misses:\n" + misses.joinToString("\n"))
        assertTrue(sure >= seed.tracks.size * 0.97, "only $sure sure matches")
        assertTrue(wrong <= seed.tracks.size * 0.01, "$wrong wrong sure matches")
    }

    @Test
    fun songsNeverInTheListDontMatch() {
        assertEquals(MatchQuality.NONE, matcher.match(ImportedSong("Kraftklub", "Songs für Liam")).quality)
    }

    private fun exact(artist: String, title: String) = matcher.exact(artist, title)?.let { it.artist to it.title }

    @Test
    fun radioPlaysMatchExactlyOnly() {
        // As NPO's miniplayer spelled them on 15 Dec 2026, with track ids the list never used.
        assertEquals("Clean Bandit ft. Jess Glynne" to "Rather Be", exact("Clean Bandit Ft. Jess Glynne", "Rather be"))
        assertEquals("Snow Patrol" to "Shut Your Eyes", exact("Snow Patrol", "Shut Your Eyes"))
        assertEquals("Beth Hart" to "L.A. Song (Albumversie)", exact("Beth Hart", "L.A. Song (Albumversie)"))
        assertEquals("The Smiths" to "Heaven Knows I'm Miserable Now", exact("Smiths", "Heaven Knows I'm Miserable Now"))
        // Near misses: a title that's a letter off (the import takes it), another version, another artist.
        assertEquals(MatchQuality.SURE, matcher.match(ImportedSong("Queen", "Bohemian Rhapsodie")).quality)
        assertNull(exact("Queen", "Bohemian Rhapsodie"))
        assertNull(exact("Queen", "Bohemian Rhapsody (Live)"))
        assertNull(exact("Kraftklub", "Hotel California"))
    }
}
