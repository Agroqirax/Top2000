package nl.agroqirax.top2000.core.identity

import nl.agroqirax.top2000.core.text.TextNormalizer

/**
 * Lookup tables for everything already imported, used to give a newly imported edition's
 * entries the same canonical track ids as earlier editions. The seed tool fills it from raw
 * NPO data; the app fills it from its database before importing a new edition.
 */
class TrackIndex {
    private val byNpoId = HashMap<String, String>()
    private val bySlug = HashMap<String, String>()
    private val byNameKey = HashMap<String, String>()
    private val slugs = HashMap<String, MutableSet<String>>()
    private val artistKeys = HashMap<String, MutableSet<String>>()
    private val titleKeys = HashMap<String, MutableSet<String>>()
    private val editions = java.util.TreeMap<Int, Array<String?>>() // year → canonical by position-1

    fun canonicalForNpoId(npoId: String): String? = byNpoId[npoId]
    fun canonicalForSlug(slug: String?): String? = slug?.let(bySlug::get)
    fun canonicalForNameKey(key: String): String? = byNameKey[key]
    fun canonicalAt(year: Int, position: Int): String? = editions[year]?.getOrNull(position - 1)
    fun previousYear(year: Int): Int? = editions.lowerKey(year)
    fun years(): Set<Int> = editions.keys

    /** All NPO ids per canonical track (each NPO id belongs to exactly one track). */
    fun npoIdsByCanonical(): Map<String, List<String>> =
        byNpoId.entries.groupBy({ it.value }, { it.key })

    /**
     * Registers a known track. Existing mappings are never overwritten: NPO occasionally
     * reuses a UUID for a different song (e.g. a cover version), and the first owner keeps it.
     */
    fun register(canonical: String, npoIds: Collection<String>, slug: String?, artist: String, title: String) {
        npoIds.forEach { byNpoId.putIfAbsent(it, canonical) }
        val artistKey = TextNormalizer.artist(artist)
        val titleKey = TextNormalizer.title(title)
        if (slug != null) {
            bySlug.putIfAbsent(slug, canonical)
            slugs.getOrPut(canonical) { HashSet() } += slug
        }
        byNameKey.putIfAbsent("$artistKey|$titleKey", canonical)
        artistKeys.getOrPut(canonical) { HashSet() } += artistKey
        titleKeys.getOrPut(canonical) { HashSet() } += titleKey
    }

    fun putEdition(year: Int, canonicalByPosition: Array<String?>) {
        editions[year] = canonicalByPosition
    }

    /**
     * How well an entry fits a known track: +3 for a known statistics slug, and per artist and
     * title +2 for an exact normalized match or +1 for a shared word. 0 means "nothing in common".
     */
    fun affinity(canonical: String, slug: String?, artist: String, title: String): Int {
        var score = 0
        if (slug != null && slugs[canonical]?.contains(slug) == true) score += 3
        score += keyScore(artistKeys[canonical], TextNormalizer.artist(artist))
        score += keyScore(titleKeys[canonical], TextNormalizer.title(title))
        return score
    }

    private fun keyScore(known: Set<String>?, key: String): Int {
        if (known.isNullOrEmpty()) return 0
        if (key in known) return 2
        val words = TextNormalizer.tokens(key)
        return if (known.any { k -> TextNormalizer.tokens(k).any(words::contains) }) 1 else 0
    }
}
