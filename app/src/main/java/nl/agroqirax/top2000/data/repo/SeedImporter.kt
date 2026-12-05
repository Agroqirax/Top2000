package nl.agroqirax.top2000.data.repo

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.seed.Seed
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.db.ChartEntryEntity
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.db.TrackAliasEntity
import nl.agroqirax.top2000.data.db.TrackEntity
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Imports the bundled historical editions (assets/seed) into Room. Runs on first launch and
 * whenever an app update ships a newer seed; user data (favourites) is never touched.
 */
class SeedImporter(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    /**
     * The repo stores the seed gzipped, but the Android build un-gzips `.gz` assets and drops the
     * extension (the APK compresses it anyway), so normally `seed.json` is what's packaged.
     */
    private fun openSeed(): InputStream =
        try {
            context.assets.open("seed/seed.json")
        } catch (_: FileNotFoundException) {
            GZIPInputStream(context.assets.open("seed/seed.json.gz"))
        }

    /** @return true when the seed was (re)imported. */
    suspend fun importIfNeeded(): Boolean = withContext(Dispatchers.IO) {
        val bundled = context.assets.open("seed/version.txt").bufferedReader().use { it.readText().trim().toInt() }
        if (bundled <= settings.seedVersion()) return@withContext false

        val seed: Seed = openSeed().bufferedReader().use { NpoJson.decodeFromString(it.readText()) }
        db.withTransaction {
            db.tracks().upsert(seed.tracks.map { t ->
                TrackEntity(
                    id = t.id,
                    artist = t.artist,
                    title = t.title,
                    coverUrl = t.cover,
                    previewUrl = t.preview,
                    slug = t.slug,
                    detailPath = t.detail,
                    releaseYear = t.releaseYear,
                    searchText = searchText(t.artist, t.title),
                )
            })
            db.tracks().insertAliases(seed.tracks.flatMap { t -> t.npoIds.map { TrackAliasEntity(it, t.id) } })

            val seen = HashSet<String>()
            var previous: Map<String, Int> = emptyMap()
            for (edition in seed.editions.sortedBy { it.year }) {
                val ids = edition.tracks.map { seed.tracks[it].id }
                val entries = ids.mapIndexed { i, id ->
                    val planned = edition.plannedStart?.let { start ->
                        edition.plannedOffsets?.getOrNull(i)?.takeIf { it >= 0 }?.let { start + it }
                    }
                    val prev = previous[id]
                    ChartEntryEntity(edition.year, i + 1, id, planned, prev, isReentry = prev == null && id in seen)
                }
                db.charts().deleteYear(edition.year)
                db.charts().insert(entries)
                val times = entries.mapNotNull { it.plannedTime }
                db.editions().upsert(
                    EditionEntity(
                        year = edition.year,
                        slug = edition.slug,
                        chartDate = edition.chartDate,
                        plannedStart = times.minOrNull(),
                        plannedLastStart = times.maxOrNull(),
                        fromSeed = true,
                        etag = null,
                        lastFetched = null,
                        isActive = false,
                    ),
                )
                seen += ids
                previous = ids.withIndex().associate { (i, id) -> id to i + 1 }
            }
        }
        settings.setSeedVersion(seed.version)
        true
    }
}

internal fun searchText(artist: String, title: String): String =
    nl.agroqirax.top2000.core.text.TextNormalizer.let { it.artist(artist) + " " + it.title(title) }
