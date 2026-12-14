package nl.agroqirax.top2000.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Upsert
    suspend fun upsert(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAliases(aliases: List<TrackAliasEntity>)

    @Query("SELECT * FROM track WHERE id = :id")
    fun observe(id: String): Flow<TrackEntity?>

    @Query("SELECT * FROM track WHERE id = :id")
    suspend fun get(id: String): TrackEntity?

    @Query("SELECT * FROM track WHERE slug = :slug LIMIT 1")
    suspend fun bySlug(slug: String): TrackEntity?

    /** Every song with its highest position, for matching imported playlists. */
    @Query("SELECT t.id, t.artist, t.title, t.coverUrl, (SELECT MIN(c.position) FROM chart_entry c WHERE c.trackId = t.id) AS best FROM track t")
    suspend fun matchRows(): List<MatchRow>

    @Query("SELECT trackId FROM track_alias WHERE npoId = :npoId")
    suspend fun trackIdForNpoId(npoId: String): String?

    @Query("SELECT id, artist, title, slug FROM track")
    suspend fun indexRows(): List<TrackIndexRow>

    /** Every artist credit, to tell collaborations from duos (see ArtistCredits). */
    @Query("SELECT DISTINCT artist FROM track")
    fun observeArtists(): Flow<List<String>>

    @Query("SELECT * FROM track_alias")
    suspend fun aliases(): List<TrackAliasEntity>

    @Query("SELECT * FROM track WHERE id IN (:ids)")
    fun observeAll(ids: List<String>): Flow<List<TrackEntity>>

    /** The artist credited on most songs whose statistics slug starts with "[artistSlug]/". */
    @Query("SELECT artist FROM track WHERE slug LIKE :artistSlug || '/%' GROUP BY artist ORDER BY COUNT(*) DESC LIMIT 1")
    suspend fun artistForSlug(artistSlug: String): String?

    @Query(
        """
        SELECT :year AS year, t.id AS trackId, t.artist, t.title, t.coverUrl, t.searchText, t.releaseYear,
               e.position, e.plannedTime, e.previousPosition, COALESCE(e.isReentry, 0) AS isReentry,
               (SELECT COUNT(*) FROM chart_entry c WHERE c.trackId = t.id) AS editions,
               (SELECT MIN(c.position) FROM chart_entry c WHERE c.trackId = t.id) AS best,
               EXISTS(SELECT 1 FROM favorite f WHERE f.trackId = t.id) AS isFavorite
        FROM track t LEFT JOIN chart_entry e ON e.trackId = t.id AND e.year = :year
        ORDER BY best
        """,
    )
    /** Every song, with where it stands in [year] (which needn't be out yet: then it's in none). */
    fun searchRows(year: Int): Flow<List<SearchRow>>

    @Upsert
    suspend fun upsertDetails(details: TrackDetailsEntity)

    @Query("SELECT * FROM track_details WHERE trackId = :trackId")
    fun observeDetails(trackId: String): Flow<TrackDetailsEntity?>

    @Query("SELECT * FROM track_details WHERE trackId = :trackId")
    suspend fun details(trackId: String): TrackDetailsEntity?

    /** The song whose NPO page links this YouTube video: known only for songs opened before. */
    @Query("SELECT trackId FROM track_details WHERE youtubeId = :youtubeId LIMIT 1")
    suspend fun trackIdForYoutubeId(youtubeId: String): String?

    /** The song whose NPO page links this Spotify track (`…/track/{id}`): known only for songs opened before. */
    @Query("SELECT trackId FROM track_details WHERE spotifyUrl LIKE '%/track/' || :spotifyId || '%' LIMIT 1")
    suspend fun trackIdForSpotifyId(spotifyId: String): String?
}

@Dao
interface EditionDao {
    @Upsert
    suspend fun upsert(edition: EditionEntity)

    @Query("SELECT * FROM edition ORDER BY year DESC")
    fun observeAll(): Flow<List<EditionEntity>>

    @Query("SELECT * FROM edition ORDER BY year DESC")
    suspend fun all(): List<EditionEntity>

    @Query("SELECT * FROM edition WHERE year = :year")
    suspend fun get(year: Int): EditionEntity?

    @Query("SELECT * FROM edition WHERE year = :year")
    fun observe(year: Int): Flow<EditionEntity?>

    @Query("SELECT * FROM edition ORDER BY year DESC LIMIT 1")
    fun observeLatest(): Flow<EditionEntity?>

    @Query("SELECT * FROM edition ORDER BY year DESC LIMIT 1")
    suspend fun latest(): EditionEntity?

    @Query("SELECT * FROM edition WHERE year < :year ORDER BY year DESC LIMIT 1")
    suspend fun before(year: Int): EditionEntity?

    @Query("UPDATE edition SET lastFetched = :at WHERE year = :year")
    suspend fun markFetched(year: Int, at: Long)
}

@Dao
interface ChartDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entries: List<ChartEntryEntity>)

    @Query("DELETE FROM chart_entry WHERE year = :year")
    suspend fun deleteYear(year: Int)

    @Query(
        """
        SELECT c.year, c.position, c.trackId, c.plannedTime, c.previousPosition, c.isReentry,
               t.artist, t.title, t.coverUrl, t.releaseYear,
               EXISTS(SELECT 1 FROM favorite f WHERE f.trackId = c.trackId) AS isFavorite
        FROM chart_entry c JOIN track t ON t.id = c.trackId
        WHERE c.year = :year
        ORDER BY c.position
        """,
    )
    fun timeline(year: Int): Flow<List<TimelineRow>>

    @Query("SELECT year, position, plannedTime FROM chart_entry WHERE trackId = :trackId ORDER BY year")
    fun history(trackId: String): Flow<List<HistoryPoint>>

    @Query("SELECT trackId, year, position FROM chart_entry WHERE trackId IN (:trackIds) ORDER BY year")
    fun histories(trackIds: List<String>): Flow<List<TrackHistoryPoint>>

    @Query("SELECT * FROM chart_entry WHERE year = :year")
    suspend fun entries(year: Int): List<ChartEntryEntity>

    @Query("SELECT position, plannedTime FROM chart_entry WHERE year = :year AND plannedTime IS NOT NULL")
    suspend fun schedule(year: Int): List<PlannedSlot>

    @Query("SELECT * FROM chart_entry WHERE year = :year AND trackId = :trackId")
    suspend fun entry(year: Int, trackId: String): ChartEntryEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM chart_entry WHERE trackId = :trackId AND year < :year)")
    suspend fun appearedBefore(trackId: String, year: Int): Boolean

    @Query(
        """
        SELECT t.artist AS artist, COUNT(*) AS songs, MIN(c.position) AS best
        FROM chart_entry c JOIN track t ON t.id = c.trackId
        WHERE c.year = :year GROUP BY t.artist ORDER BY songs DESC, best ASC LIMIT :limit
        """,
    )
    fun topArtists(year: Int, limit: Int): Flow<List<ArtistCount>>

    /** Every NPO track id of every song in [year], with its position (to place miniplayer plays). */
    @Query("SELECT a.npoId AS npoId, c.position AS position FROM track_alias a JOIN chart_entry c ON c.trackId = a.trackId WHERE c.year = :year")
    suspend fun npoPositions(year: Int): List<NpoPosition>

    @Query("SELECT trackId, COUNT(*) AS editions FROM chart_entry GROUP BY trackId")
    fun editionCounts(): Flow<List<TrackEditionCount>>
}

data class PlannedSlot(val position: Int, val plannedTime: Long)

@Dao
interface FavoriteDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: FavoriteEntity)

    /** Row ids, -1 for songs that already were favourites. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(favorites: List<FavoriteEntity>): List<Long>

    @Query("SELECT trackId FROM favorite")
    suspend fun ids(): List<String>

    @Query("DELETE FROM favorite WHERE trackId = :trackId")
    suspend fun delete(trackId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite WHERE trackId = :trackId)")
    fun observeIsFavorite(trackId: String): Flow<Boolean>

    @Query("SELECT trackId FROM favorite")
    fun observeIds(): Flow<List<String>>

    /** Favourites with notifications on, planned in [year] after [after] (epoch seconds), soonest first. */
    @Query(
        """
        SELECT c.position AS position, c.plannedTime AS plannedTime, t.id AS trackId, t.artist AS artist,
               t.title AS title, t.coverUrl AS coverUrl
        FROM favorite f JOIN chart_entry c ON c.trackId = f.trackId AND c.year = :year
        JOIN track t ON t.id = f.trackId
        WHERE f.notify = 1 AND c.plannedTime > :after
        ORDER BY c.plannedTime
        """,
    )
    suspend fun upcomingAlerts(year: Int, after: Long): List<AlertRow>

    @Query("SELECT COUNT(*) FROM favorite f JOIN chart_entry c ON c.trackId = f.trackId AND c.year = :year")
    suspend fun countIn(year: Int): Int

    @Query("SELECT COUNT(*) FROM favorite")
    fun observeCount(): Flow<Int>

    @Query(
        """
        SELECT :year AS year, COALESCE(c.position, 0) AS position, t.id AS trackId, c.plannedTime AS plannedTime,
               c.previousPosition AS previousPosition, COALESCE(c.isReentry, 0) AS isReentry,
               t.artist AS artist, t.title AS title, t.coverUrl AS coverUrl, t.releaseYear AS releaseYear, 1 AS isFavorite
        FROM favorite f JOIN track t ON t.id = f.trackId
        LEFT JOIN chart_entry c ON c.trackId = f.trackId AND c.year = :year
        ORDER BY c.position IS NULL, c.position, t.artist
        """,
    )
    fun favoritesIn(year: Int): Flow<List<TimelineRow>>
}

/** Covers looked up for songs NPO has none for (see CoverRepository). */
@Dao
interface CoverDao {
    @Query("SELECT * FROM cover_lookup WHERE `key` = :key")
    suspend fun get(key: String): CoverLookupEntity?

    @Upsert
    suspend fun upsert(lookup: CoverLookupEntity)
}

@Database(
    entities = [
        TrackEntity::class,
        TrackAliasEntity::class,
        EditionEntity::class,
        ChartEntryEntity::class,
        FavoriteEntity::class,
        TrackDetailsEntity::class,
        CoverLookupEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tracks(): TrackDao
    abstract fun covers(): CoverDao
    abstract fun editions(): EditionDao
    abstract fun charts(): ChartDao
    abstract fun favorites(): FavoriteDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "top2000.db").build()
    }
}
