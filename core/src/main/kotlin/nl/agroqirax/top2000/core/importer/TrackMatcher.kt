package nl.agroqirax.top2000.core.importer

import nl.agroqirax.top2000.core.text.TextNormalizer

/** A Top 2000 song that imported songs can match; [best] (highest position) breaks ties. */
data class MatchCandidate(val id: String, val artist: String, val title: String, val best: Int?)

enum class MatchQuality { SURE, UNSURE, NONE }

data class MatchResult(
    val song: ImportedSong,
    val quality: MatchQuality,
    /** Best first; empty for [MatchQuality.NONE]. */
    val candidates: List<MatchCandidate>,
    val score: Double,
) {
    val best: MatchCandidate? get() = candidates.firstOrNull()
}

/**
 * Matches songs from other services to Top 2000 songs. Spellings differ a lot between services
 * ("Bohemian Rhapsody - Remastered 2011", "Queen, David Bowie", "Don't"/"Dont"), so after an
 * exact normalized match it scores title and artist with character-bigram similarity, which
 * forgives punctuation, accents and small typos.
 */
class TrackMatcher(candidates: List<MatchCandidate>) {
    private class Entry(
        val candidate: MatchCandidate,
        val title: String,
        /** "live", "acoustic", … from brackets in the title: tells versions apart. */
        val qualifier: String,
        val artist: String,
        val artistParts: Set<String>,
        val titleGrams: IntArray,
        val artistGrams: IntArray,
    )

    private val entries = candidates.map { c ->
        val title = compact(TextNormalizer.title(c.title))
        val artist = compact(TextNormalizer.artist(c.artist))
        Entry(c, title, qualifier(c.title), artist, TextNormalizer.artistParts(c.artist).map(::compact).toSet(), grams(title), grams(artist))
    }
    private val byTitle: Map<String, List<Entry>> = entries.groupBy { it.title }

    fun match(song: ImportedSong): MatchResult {
        val forward = matchOneWay(song.artist, song.title)
        // Pasted lines may be "Title - Artist"; try that order too when it isn't a sure match.
        if (forward.quality == MatchQuality.SURE || song.artist.isBlank()) return forward.copy(song = song)
        val swapped = matchOneWay(song.title, song.artist)
        return (if (swapped.score > forward.score) swapped else forward).copy(song = song)
    }

    /**
     * Only the very same song, for names spelled the way the list spells them (NPO's own radio
     * plays, whose ids often differ from the list's): the same title and version (what's in
     * brackets), by the same artist or one of them. No near misses: "Feels Pt. 2" isn't "Feels Pt. 1".
     */
    fun exact(artist: String, title: String): MatchCandidate? {
        val t = compact(TextNormalizer.title(title))
        if (t.isEmpty() || artist.isBlank()) return null
        val query = ArtistQuery(artist)
        val q = qualifier(title)
        return byTitle[t].orEmpty()
            .filter { it.qualifier == q }
            .map { it to query.score(it) }
            .filter { it.second >= SURE_ARTIST }
            .sortedWith(order(q))
            .firstOrNull()?.first?.candidate
    }

    /** The artist being looked for, normalized once, and how well an [Entry]'s matches it (0–1). */
    private class ArtistQuery(private val artist: String) {
        private val full = compact(TextNormalizer.artist(artist))
        private val credited = TextNormalizer.artistParts(artist).map(::compact).toSet()
        private val parts = credited + full
        private val grams = grams(full)

        fun score(e: Entry): Double = when {
            artist.isBlank() -> 0.5
            e.artist == full || e.artistParts == credited -> 1.0
            // "Queen, David Bowie" vs "Queen & David Bowie", or one artist of a duet.
            e.artistParts.any { it.isNotEmpty() && it in parts } -> 0.9
            else -> dice(grams, e.artistGrams)
        }
    }

    // Ties (same score): the version with the same qualifier, then the more popular one.
    private fun order(qualifier: String) = compareByDescending<Pair<Entry, Double>> { it.second }
        .thenByDescending { it.first.qualifier == qualifier }
        .thenBy { it.first.candidate.best ?: Int.MAX_VALUE }

    private fun matchOneWay(artist: String, title: String): MatchResult {
        val song = ImportedSong(artist, title)
        val t = compact(TextNormalizer.title(title))
        if (t.isEmpty()) return MatchResult(song, MatchQuality.NONE, emptyList(), 0.0)
        val query = ArtistQuery(artist)
        val tGrams = grams(t)
        val order = order(qualifier(title))
        fun artistScore(e: Entry): Double = query.score(e)

        // Same title: let the artist decide.
        byTitle[t]?.let { same ->
            val scored = same.map { it to artistScore(it) }.sortedWith(order)
            val top = scored.first()
            if (top.second >= SURE_ARTIST) return MatchResult(song, MatchQuality.SURE, scored.map { it.first.candidate }, 0.7 + 0.3 * top.second)
        }

        val scored = entries.asSequence()
            .map { e ->
                val ts = if (e.title == t) 1.0 else dice(tGrams, e.titleGrams)
                e to if (ts < MIN_TITLE) 0.0 else TITLE_WEIGHT * ts + (1 - TITLE_WEIGHT) * artistScore(e)
            }
            .filter { it.second >= MIN_SCORE }
            .sortedWith(order)
            .take(MAX_CANDIDATES)
            .toList()
        val top = scored.firstOrNull() ?: return MatchResult(song, MatchQuality.NONE, emptyList(), 0.0)
        val quality = if (top.second >= SURE_SCORE) MatchQuality.SURE else MatchQuality.UNSURE
        return MatchResult(song, quality, scored.map { it.first.candidate }, top.second)
    }

    companion object {
        private const val TITLE_WEIGHT = 0.6
        private const val SURE_ARTIST = 0.75
        private const val SURE_SCORE = 0.88
        private const val MIN_TITLE = 0.5
        private const val MIN_SCORE = 0.6
        private const val MAX_CANDIDATES = 4

        private fun compact(s: String) = s.replace(" ", "")

        private val BRACKETED = Regex("""[(\[]([^)\]]*)[)\]]""")

        private fun qualifier(title: String): String =
            BRACKETED.findAll(title).map { compact(TextNormalizer.title(it.groupValues[1])) }.filter { it.isNotEmpty() }.sorted().joinToString("|")

        /** Sorted distinct character bigrams, packed into ints. */
        private fun grams(s: String): IntArray {
            if (s.length < 2) return if (s.isEmpty()) IntArray(0) else intArrayOf(s[0].code)
            val out = IntArray(s.length - 1) { (s[it].code shl 16) or s[it + 1].code }
            out.sort()
            var n = 0
            for (i in out.indices) if (i == 0 || out[i] != out[i - 1]) out[n++] = out[i]
            return out.copyOf(n)
        }

        /** Sørensen–Dice similarity of two sorted bigram sets. */
        private fun dice(a: IntArray, b: IntArray): Double {
            if (a.isEmpty() || b.isEmpty()) return 0.0
            var i = 0
            var j = 0
            var common = 0
            while (i < a.size && j < b.size) {
                when {
                    a[i] == b[j] -> { common++; i++; j++ }
                    a[i] < b[j] -> i++
                    else -> j++
                }
            }
            return 2.0 * common / (a.size + b.size)
        }
    }
}
