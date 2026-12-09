package nl.agroqirax.top2000.core.text

/**
 * Titles for where there's one line and little room: version tags at the end are cut, so
 * "Spirit Of Radio (Albumversie)" shows as "Spirit Of Radio". A part of the title that only
 * looks like a tag stays: "Sweet Dreams (Are Made Of This)", "December, 1963 (Oh, What A Night)".
 */
object SongTitle {
    private const val TAG_WORDS =
        """albumversie|versie|version|live|unplugged|acoustic|akoestisch|naked|remaster(?:ed)?|re-?record(?:ed|ing)?|edit|mix|remix|mono|stereo|single|demo|instrumental"""

    /** A tag in brackets at the end: one of [TAG_WORDS] in it, or only a year: "(2004)". */
    private val BRACKET_TAG = Regex("""\s*[(\[](?:[^)\]]*\b(?:$TAG_WORDS)\b[^)\]]*|\d{4})[)\]]\s*$""", RegexOption.IGNORE_CASE)

    /** A tag after a dash: "Hotel California - 2013 Remaster". */
    private val DASH_TAG = Regex("""\s+[-–—]\s+[^-–—]*\b(?:$TAG_WORDS|\d{4})\b[^-–—]*$""", RegexOption.IGNORE_CASE)

    /** [title] without the version tags at its end; the whole title if it's nothing but tags. */
    fun short(title: String): String {
        var t = title.trim()
        while (true) {
            val cut = t.replace(BRACKET_TAG, "").replace(DASH_TAG, "").trim()
            if (cut == t || cut.isEmpty()) return t
            t = cut
        }
    }
}
