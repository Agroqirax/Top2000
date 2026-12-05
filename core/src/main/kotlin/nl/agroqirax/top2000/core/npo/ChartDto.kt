package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.Serializable

/** Response of `GET https://www.nporadio2.nl/api/charts/{slug}`. */
@Serializable
data class ChartResponse(
    val chartDate: String? = null,
    val editionIsActive: Boolean = false,
    val slug: String? = null,
    val positions: List<ChartPositionDto> = emptyList(),
)

@Serializable
data class ChartPositionDto(
    /** Planned broadcast start (ISO-8601 with offset). Published with the list, never updated live. */
    val broadcastTime: String? = null,
    /** Same as [broadcastTime] in epoch milliseconds. */
    val broadcastUnixTime: Long? = null,
    val position: PositionDto,
    val track: TrackDto,
)

@Serializable
data class PositionDto(
    val current: Int,
    /** Position in the previous edition; 0 for new entries *and* re-entries. */
    val previous: Int? = null,
    /** "new", "risen", "fallen" or "stale". */
    val type: String? = null,
)

@Serializable
data class TrackDto(
    /** NPO track UUID. Rarely null (two 2021 entries), so never rely on it alone. */
    val id: String? = null,
    val artist: String = "",
    val title: String = "",
    val coverUrl: String? = null,
    val previewUrl: String? = null,
    /** e.g. "/top2000/statistieken/door-de-jaren-heen/queen/bohemian-rhapsody" */
    val historyUrl: String? = null,
    /** e.g. "/muziek/nummers/{uuid}/bohemian-rhapsody" */
    val detailUrl: String? = null,
)
