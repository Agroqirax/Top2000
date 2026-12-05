package nl.agroqirax.top2000.core.seed

import kotlinx.serialization.Serializable

/**
 * Bundled historical data (`app/src/main/assets/seed/seed.json.gz`), produced by `:seedtool`.
 * Normalized so ~54k chart entries fit in about a megabyte.
 */
@Serializable
data class Seed(
    val schema: Int = SCHEMA,
    /** Bumped whenever the content changes; the app re-imports seed editions when it increases. */
    val version: Int,
    val generatedAt: String,
    val editions: List<SeedEdition>,
    val tracks: List<SeedTrack>,
) {
    companion object {
        const val SCHEMA = 1
    }
}

@Serializable
data class SeedEdition(
    val year: Int,
    val slug: String,
    val chartDate: String? = null,
    /** Index into [Seed.tracks] for positions 1..n (element 0 = position 1). */
    val tracks: List<Int>,
    /** Epoch seconds of the first planned broadcast, if the edition has a schedule. */
    val plannedStart: Long? = null,
    /** Planned start of each position relative to [plannedStart], in seconds (-1 = unknown). */
    val plannedOffsets: List<Int>? = null,
)

@Serializable
data class SeedTrack(
    /** Canonical id: the first NPO UUID this song was seen with. */
    val id: String,
    /** Every NPO UUID this song has had (including [id]). */
    val npoIds: List<String>,
    val artist: String,
    val title: String,
    val cover: String? = null,
    val preview: String? = null,
    /** Statistics slug, e.g. "queen/bohemian-rhapsody". */
    val slug: String? = null,
    /** NPO song page path, e.g. "/muziek/nummers/{uuid}/bohemian-rhapsody". */
    val detail: String? = null,
    val releaseYear: Int? = null,
)
