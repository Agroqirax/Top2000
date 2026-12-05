package nl.agroqirax.top2000.core.text

import java.text.Normalizer

/**
 * Normalizes artist/title strings so different spellings of the same song compare equal:
 * "Simon & Garfunkel" ≈ "Simon and Garfunkel", "Hotel California - 2013 Remaster" ≈
 * "Hotel California", "Beyoncé" ≈ "Beyonce", "The Beatles" ≈ "Beatles".
 */
object TextNormalizer {
    private val MARKS = Regex("\\p{Mn}+")
    private val BRACKETS = Regex("""\s*[(\[{][^)\]}]*[)\]}]""")
    private val FEAT = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val VERSION_SUFFIX = Regex(
        """\s+[-–—]\s+.*\b(?:remaster(?:ed)?|live|version|edit|mix|mono|stereo|single|radio|demo|acoustic|bonus|deluxe|anniversary|\d{4})\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val AND = Regex("""\s*(?:&|\+|\ben\b|\band\b)\s*""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val LEADING_THE = Regex("""^(?:the|de)\s+""")

    /** Between artists in a credit. Not "/" (AC/DC) and not "and"/"en" (Simon and Garfunkel). */
    private val ARTIST_SEPARATORS = Regex(
        """\s*(?:[,;&+]|\s(?:feat\.?|ft\.?|featuring|with|met|x|vs\.?)\s)\s*""",
        RegexOption.IGNORE_CASE,
    )

    private fun base(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFKD).replace(MARKS, "").lowercase()

    private fun words(s: String): String =
        s.replace(AND, " and ").replace(NON_WORD, " ").trim().replace(LEADING_THE, "")

    fun artist(s: String): String = words(base(s).replace(FEAT, "").replace(BRACKETS, ""))

    fun title(s: String): String =
        words(base(s).replace(VERSION_SUFFIX, "").replace(BRACKETS, "").replace(FEAT, ""))

    /** Exact-match key for a song: normalized "artist|title". */
    fun nameKey(artist: String, title: String): String = artist(artist) + "|" + title(title)

    /**
     * The individual artists of a credit, normalized: "Queen & David Bowie" → [queen, david bowie],
     * "Ed Sheeran feat. Andrea Bocelli" → [ed sheeran, andrea bocelli].
     */
    fun artistParts(s: String): List<String> =
        base(s).replace(BRACKETS, "").split(ARTIST_SEPARATORS).map(::words).filter { it.isNotEmpty() }.distinct()

    fun tokens(s: String): Set<String> = s.split(' ').filter { it.isNotEmpty() }.toSet()
}
