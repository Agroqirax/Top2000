package nl.agroqirax.top2000.core.npo

/**
 * NPO chart slugs. 1999–2023 use `top-2000-van-YYYY-12-25`, 2024+ use
 * `npo-radio-2-top-2000-van-YYYY-12-25`. The `/top2000` page lists every edition in a
 * `<select>`, which we parse as a fallback in case the scheme changes again.
 */
object EditionSlugs {
    private val SLUG = Regex("""(?:npo-radio-2-)?top-2000-van-(\d{4})-\d{2}-\d{2}""")
    private val OPTION = Regex("""<option[^>]*\svalue="((?:npo-radio-2-)?top-2000-van-\d{4}-\d{2}-\d{2})"""")
    private const val HISTORY_PREFIX = "/top2000/statistieken/door-de-jaren-heen/"

    fun yearOf(slug: String): Int? = SLUG.matchEntire(slug)?.groupValues?.get(1)?.toIntOrNull()

    /** The single cheap guess we try before falling back to scraping the `/top2000` page. */
    fun guess(year: Int): String = "npo-radio-2-top-2000-van-$year-12-25"

    /** Edition slugs found in the `/top2000` page HTML, newest first as NPO lists them. */
    fun parseDropdown(html: String): List<String> =
        OPTION.findAll(html).map { it.groupValues[1] }.distinct().toList()

    /** "/top2000/statistieken/door-de-jaren-heen/queen/bohemian-rhapsody" → "queen/bohemian-rhapsody". */
    fun historySlug(historyUrl: String?): String? {
        if (historyUrl.isNullOrBlank()) return null
        val idx = historyUrl.indexOf(HISTORY_PREFIX)
        if (idx < 0) return null
        return historyUrl.substring(idx + HISTORY_PREFIX.length).trim('/').ifBlank { null }
    }
}
