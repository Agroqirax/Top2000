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

    private fun base(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFKD).replace(MARKS, "").lowercase()

    private fun words(s: String): String =
        s.replace(AND, " and ").replace(NON_WORD, " ").trim().replace(LEADING_THE, "")

    fun artist(s: String): String = words(base(s).replace(FEAT, "").replace(BRACKETS, ""))

    fun title(s: String): String =
        words(base(s).replace(VERSION_SUFFIX, "").replace(BRACKETS, "").replace(FEAT, ""))

    /** Exact-match key for a song: normalized "artist|title". */
    fun nameKey(artist: String, title: String): String = artist(artist) + "|" + title(title)

    fun tokens(s: String): Set<String> = s.split(' ').filter { it.isNotEmpty() }.toSet()
}
