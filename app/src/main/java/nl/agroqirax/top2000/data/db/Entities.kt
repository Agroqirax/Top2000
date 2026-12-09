package nl.agroqirax.top2000.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A song, identified by its canonical id (see `TrackMerger` in :core). */
@Entity(tableName = "track", indices = [Index("slug")])
data class TrackEntity(
    @PrimaryKey val id: String,
    val artist: String,
    val title: String,
    val coverUrl: String?,
    val previewUrl: String?,
    /** Statistics slug, e.g. "queen/bohemian-rhapsody" (deep links + NPO stats pages). */
    val slug: String?,
    /** NPO song page path, e.g. "/muziek/nummers/{uuid}/bohemian-rhapsody". */
    val detailPath: String?,
    val releaseYear: Int?,
    /** Normalized "artist title" for searching. */
    val searchText: String,
)

/** Every NPO track UUID ever seen, mapped to our canonical track id. */
@Entity(tableName = "track_alias", indices = [Index("trackId")])
data class TrackAliasEntity(
    @PrimaryKey val npoId: String,
    val trackId: String,
)

@Entity(tableName = "edition")
data class EditionEntity(
    @PrimaryKey val year: Int,
    val slug: String,
    val chartDate: String?,
    /** Epoch seconds of the first planned broadcast; null for editions without a schedule. */
    val plannedStart: Long?,
    /** Epoch seconds of the last planned broadcast (#1). */
    val plannedLastStart: Long?,
    /** True when the data came from the bundled seed rather than the network. */
    val fromSeed: Boolean,
    val etag: String?,
    /** Epoch seconds of the last successful network check. */
    val lastFetched: Long?,
    val isActive: Boolean,
)

@Entity(
    tableName = "chart_entry",
    primaryKeys = ["year", "position"],
    indices = [Index("trackId"), Index(value = ["year", "trackId"], unique = true)],
)
data class ChartEntryEntity(
    val year: Int,
    val position: Int,
    val trackId: String,
    /** Planned broadcast start, epoch seconds. */
    val plannedTime: Long?,
    /** Position in the previous edition; null when the song was not in it. */
    val previousPosition: Int?,
    /** Not in the previous edition, but in an earlier one. */
    val isReentry: Boolean,
)

@Entity(tableName = "favorite")
data class FavoriteEntity(
    @PrimaryKey val trackId: String,
    /** Notify before this song is broadcast. */
    val notify: Boolean = true,
    val addedAt: Long,
    /** "manual" or "csv". */
    val source: String = "manual",
)

/** Song details fetched on demand from the NPO song page. */
@Entity(tableName = "track_details")
data class TrackDetailsEntity(
    @PrimaryKey val trackId: String,
    val youtubeId: String?,
    val spotifyUrl: String?,
    val summary: String?,
    val fetchedAt: Long,
)

// ---- Query projections ----

data class TimelineRow(
    val year: Int,
    val position: Int,
    val trackId: String,
    val plannedTime: Long?,
    val previousPosition: Int?,
    val isReentry: Boolean,
    val artist: String,
    val title: String,
    val coverUrl: String?,
    @ColumnInfo(name = "isFavorite") val isFavorite: Boolean,
    val releaseYear: Int?,
)

data class HistoryPoint(val year: Int, val position: Int, val plannedTime: Long?)

data class TrackHistoryPoint(val trackId: String, val year: Int, val position: Int)

data class TrackIndexRow(val id: String, val artist: String, val title: String, val slug: String?)

data class ArtistCount(val artist: String, val songs: Int, val best: Int)

/** Any song, with where it stands in [year] (often the latest edition; nulls when it's not in it). */
data class SearchRow(
    val year: Int,
    val trackId: String,
    val artist: String,
    val title: String,
    val coverUrl: String?,
    val searchText: String,
    val releaseYear: Int?,
    /** Position in [year], null when not in it. */
    val position: Int?,
    val plannedTime: Long?,
    val previousPosition: Int?,
    val isReentry: Boolean,
    val editions: Int,
    val best: Int?,
    val isFavorite: Boolean,
) {
    /** As a row of [year]'s list, for [nl.agroqirax.top2000.ui.components.TrackRow]: position 0 when it's not in it. */
    fun toTimelineRow() = TimelineRow(year, position ?: 0, trackId, plannedTime, previousPosition, isReentry, artist, title, coverUrl, isFavorite, releaseYear)
}

data class MatchRow(val id: String, val artist: String, val title: String, val coverUrl: String?, val best: Int?)

data class TrackEditionCount(val trackId: String, val editions: Int)

data class NpoPosition(val npoId: String, val position: Int)

data class AlertRow(
    val position: Int,
    val plannedTime: Long,
    val trackId: String,
    val artist: String,
    val title: String,
    val coverUrl: String?,
)

/**
 * A cover looked up (on Deezer) for a song NPO has none for, by the song's normalized
 * "artist|title" (songs outside the Top 2000 have no track id). [coverUrl] null: nothing found as
 * of [checkedAt].
 */
@Entity(tableName = "cover_lookup")
data class CoverLookupEntity(
    @PrimaryKey val key: String,
    val coverUrl: String?,
    /** Epoch seconds. */
    val checkedAt: Long,
)
