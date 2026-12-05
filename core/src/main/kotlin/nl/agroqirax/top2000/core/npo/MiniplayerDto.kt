package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.Serializable

/** Response of `GET https://www.nporadio2.nl/api/miniplayer/info?channel=npo-radio-2`. */
@Serializable
data class MiniplayerResponse(val data: MiniplayerData? = null)

@Serializable
data class MiniplayerData(
    val coreChannels: Paged<CoreChannel>? = null,
    val radioBroadcasts: Paged<RadioBroadcast>? = null,
    val upcomingBroadcasts: Paged<RadioBroadcast>? = null,
    val radioTrackPlays: Paged<RadioTrackPlay>? = null,
)

@Serializable
data class Paged<T>(val data: List<T> = emptyList())

@Serializable
data class CoreChannel(
    val slug: String? = null,
    val liveVideo: TokenHolder? = null,
    val liveAudio: TokenHolder? = null,
)

@Serializable
data class TokenHolder(val tokenUrl: String? = null)

@Serializable
data class RadioBroadcast(
    val name: String? = null,
    /** Local Amsterdam time, "yyyy-MM-dd HH:mm:ss". */
    val from: String? = null,
    val until: String? = null,
    val radioPresenters: List<Named> = emptyList(),
)

@Serializable
data class Named(val name: String? = null)

@Serializable
data class RadioTrackPlay(
    val id: String? = null,
    val artist: String? = null,
    val song: String? = null,
    /** Actual start, local Amsterdam time, "yyyy-MM-dd HH:mm:ss". */
    val from: String? = null,
    val until: String? = null,
    val radioTracks: RadioTrack? = null,
    /** Only present while a chart (e.g. the Top 2000) is being broadcast. */
    val cmsChartEditionPositions: ChartEditionPosition? = null,
)

@Serializable
data class RadioTrack(
    /** Same UUID space as [TrackDto.id]. */
    val id: String? = null,
    val artist: String? = null,
    val name: String? = null,
    val coverUrl: String? = null,
)

@Serializable
data class ChartEditionPosition(
    val position: String? = null,
    val lastPosition: String? = null,
    val cmsChartEditions: ChartEditionRef? = null,
)

@Serializable
data class ChartEditionRef(val slug: String? = null)
