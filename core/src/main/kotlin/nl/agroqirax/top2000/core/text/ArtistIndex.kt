package nl.agroqirax.top2000.core.text

/**
 * The artists of a list of songs, to search by name: everyone in the songs' credits, also those
 * only ever credited with others ("Titanium" by "David Guetta & Sia" is a song of both).
 *
 * @param songs in order of importance: an artist's songs keep it, and its first gives the name's
 *   spelling (a song of their own before one with others).
 * @param split the artists in a credit: see [ArtistCredits.split].
 */
class ArtistIndex<S>(songs: List<S>, credit: (S) -> String, split: (String) -> List<CreditArtist>) {
    /** [key] is the normalized [name] (see [TextNormalizer.artist]). */
    class Artist<S>(val key: String, val name: String, val songs: List<S>)

    private class Found<S>(var name: String, var own: Boolean) {
        val songs = mutableListOf<S>()
    }

    private val artists: List<Artist<S>> = LinkedHashMap<String, Found<S>>().apply {
        for (song in songs) {
            val parts = split(credit(song))
            val own = parts.size == 1
            for ((key, part) in parts.associateBy { TextNormalizer.artist(it.name) }) {
                if (key.isEmpty()) continue
                val found = getOrPut(key) { Found(part.name, own) }
                if (own && !found.own) {
                    found.name = part.name
                    found.own = true
                }
                found.songs += song
            }
        }
    }.map { (key, found) -> Artist(key, found.name, found.songs) }

    /**
     * Artists with a word in their name starting with each word of [query]: "sia" finds Sia, not
     * Asia. The name itself first, then names starting with it, then those with the most songs.
     */
    fun find(query: String): List<Artist<S>> {
        val key = TextNormalizer.artist(query)
        val words = TextNormalizer.tokens(key)
        if (words.isEmpty()) return emptyList()
        return artists
            .filter { artist ->
                val name = artist.key.split(' ')
                words.all { word -> name.any { it.startsWith(word) } }
            }
            .sortedWith(
                compareByDescending<Artist<S>> { it.key == key }
                    .thenByDescending { it.key.startsWith(key) }
                    .thenByDescending { it.songs.size },
            )
    }
}
