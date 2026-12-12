package nl.agroqirax.top2000.core.importer

import nl.agroqirax.top2000.core.text.TextNormalizer

/** Finds an artist by name among the Top 2000's credits, spelled as loosely as [TextNormalizer] allows. */
class ArtistMatcher(credits: Collection<String>) {
    private val byKey = credits.groupBy(TextNormalizer::artist)
    private val parts = credits.flatMapTo(HashSet(), TextNormalizer::artistParts)

    /**
     * The credit for [name], spelled as most songs have it; [name] itself when the artist is only
     * in credits shared with others ("Queen & David Bowie" for David Bowie); null when neither.
     */
    fun find(name: String): String? {
        val key = TextNormalizer.artist(name).ifEmpty { return null }
        byKey[key]?.let { spellings -> return spellings.groupingBy { it }.eachCount().maxBy { it.value }.key }
        return name.takeIf { key in parts }
    }
}
