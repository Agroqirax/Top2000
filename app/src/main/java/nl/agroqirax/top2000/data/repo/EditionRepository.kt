package nl.agroqirax.top2000.data.repo

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.identity.MatchKind
import nl.agroqirax.top2000.core.identity.MergeInput
import nl.agroqirax.top2000.core.identity.TrackIndex
import nl.agroqirax.top2000.core.identity.TrackMerger
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.npo.ChartResponse
import nl.agroqirax.top2000.core.npo.EditionSlugs
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.db.ChartEntryEntity
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.db.TrackAliasEntity
import nl.agroqirax.top2000.data.db.TrackEntity
import nl.agroqirax.top2000.data.net.ChartFetch
import nl.agroqirax.top2000.data.net.NpoClient
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import java.io.File
import java.time.Instant
import java.time.LocalDate

sealed interface SyncOutcome {
    data object UpToDate : SyncOutcome
    data class NewEdition(val year: Int) : SyncOutcome
    data class Updated(val year: Int) : SyncOutcome
    data class Failed(val error: Throwable) : SyncOutcome
}

/**
 * Discovers editions that are not in the bundled seed, and refreshes the newest one (also when
 * the seed has it) until its broadcast is over. Request budget per device: one tiny slug guess
 * per day from Nov 15 until the list is published, a scrape of the /top2000 dropdown at most
 * daily from Dec 16 (or on a manual refresh), and ETag-conditional refreshes of the current list
 * every 6 h until it ends (the first one in full when it came with the seed).
 */
class EditionRepository(
    context: Context,
    private val db: AppDatabase,
    private val npo: NpoClient,
    private val settings: SettingsRepository,
    private val clock: AppClock,
    /** Called once when a new edition has been imported, e.g. to tell the user. */
    private val onNewEdition: suspend (year: Int) -> Unit = {},
) {
    private val rawDir = File(context.filesDir, "editions")
    private val mutex = Mutex()

    suspend fun syncIfStale() {
        if (clock.now() - settings.lastSync() > SIX_HOURS) sync(force = false)
    }

    suspend fun sync(force: Boolean): SyncOutcome = mutex.withLock {
        val now = clock.now()
        val date = Instant.ofEpochSecond(now).atZone(AMSTERDAM).toLocalDate()
        val outcome = runCatching {
            var result: SyncOutcome = SyncOutcome.UpToDate
            // Editions that should exist by now but are missing (e.g. 2026 after ~Dec 15).
            val expected = if (date.monthValue == 12 || (date.monthValue == 11 && date.dayOfMonth >= 15)) date.year else date.year - 1
            // Never backfill history from the network: that's what the bundled seed is for. Even if
            // the seed is missing or the app is years out of date, fetch at most the last few.
            val latestYear = db.editions().latest()?.year ?: 0
            for (year in maxOf(latestYear + 1, expected - MAX_DISCOVERY_BACKLOG + 1)..expected) {
                if (discover(year, date, now, force)) result = SyncOutcome.NewEdition(year) else break
            }
            (result as? SyncOutcome.NewEdition)?.let { new ->
                try {
                    onNewEdition(new.year)
                } catch (e: Exception) {
                    Log.w(TAG, "New-edition callback failed", e)
                }
            }
            // Keep the newest edition fresh until its broadcast is over, also when the seed has it
            // (bundled once the list is out): NPO still fills in covers and links until then.
            val current = db.editions().latest()
            if (result == SyncOutcome.UpToDate && current != null && needsRefresh(current, now, force)) {
                if (refresh(current, now)) result = SyncOutcome.Updated(current.year)
            }
            result
        }.getOrElse {
            Log.w(TAG, "Edition sync failed", it)
            SyncOutcome.Failed(it)
        }
        if (outcome !is SyncOutcome.Failed) settings.setLastSync(now)
        outcome
    }

    private fun needsRefresh(edition: EditionEntity, now: Long, force: Boolean): Boolean {
        val finishedAt = edition.plannedLastStart?.plus(ONE_DAY)
            ?: LocalDate.of(edition.year + 1, 1, 2).atStartOfDay(AMSTERDAM).toEpochSecond()
        // From the seed and over: the seed was built from its final version.
        if (edition.fromSeed && now > finishedAt) return false
        val fetched = edition.lastFetched ?: 0L
        if (fetched > finishedAt) return false // final version already fetched
        return now - fetched > if (force) TWO_MINUTES else SIX_HOURS
    }

    private suspend fun discover(year: Int, date: LocalDate, now: Long, force: Boolean): Boolean {
        val guess = EditionSlugs.guess(year)
        val guessed = npo.chart(guess, null)
        if (guessed is ChartFetch.Ok) {
            import(year, guess, guessed.body, guessed.etag, now)
            return true
        }
        // The guess failed: maybe NPO changed the slug scheme. Scrape the dropdown, sparingly.
        val pastNormalDate = date.year > year || (date.monthValue == 12 && date.dayOfMonth >= 16)
        val scrapeInterval = if (force) TEN_MINUTES else TWENTY_HOURS
        if (!(pastNormalDate || force) || now - settings.lastScrape() < scrapeInterval) return false
        settings.setLastScrape(now)
        val slug = EditionSlugs.parseDropdown(npo.top2000Page()).firstOrNull { EditionSlugs.yearOf(it) == year }
            ?: return false
        val fetched = npo.chart(slug, null) as? ChartFetch.Ok ?: return false
        import(year, slug, fetched.body, fetched.etag, now)
        return true
    }

    private suspend fun refresh(edition: EditionEntity, now: Long): Boolean =
        when (val r = npo.chart(edition.slug, edition.etag)) {
            is ChartFetch.Ok -> {
                import(edition.year, edition.slug, r.body, r.etag, now); true
            }
            ChartFetch.NotModified -> {
                db.editions().markFetched(edition.year, now); false
            }
            ChartFetch.NotFound -> false
        }

    private suspend fun import(year: Int, slug: String, body: String, etag: String?, now: Long) {
        val chart = NpoJson.decodeFromString<ChartResponse>(body)
        withContext(Dispatchers.IO) {
            rawDir.mkdirs()
            File(rawDir, "$year.json").writeText(body)
            File(rawDir, "$year.meta").writeText("$slug\n${etag.orEmpty()}")
        }
        importChart(year, slug, chart, etag, now)
    }

    /** After a seed update, re-link editions that were fetched from the network. */
    suspend fun reimportStored() = mutex.withLock {
        val files = rawDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
        for (file in files) {
            val year = file.nameWithoutExtension.toIntOrNull() ?: continue
            val existing = db.editions().get(year)
            if (existing?.fromSeed == true) continue
            val meta = File(rawDir, "$year.meta").takeIf { it.exists() }?.readLines().orEmpty()
            val slug = meta.getOrNull(0) ?: existing?.slug ?: continue
            val chart = NpoJson.decodeFromString<ChartResponse>(file.readText())
            importChart(year, slug, chart, meta.getOrNull(1)?.ifBlank { null }, existing?.lastFetched ?: 0L)
        }
    }

    private suspend fun importChart(year: Int, slug: String, chart: ChartResponse, etag: String?, now: Long) {
        val positions = chart.positions.sortedBy { it.position.current }
        val index = buildIndex(year)
        val report = TrackMerger.merge(index, year, positions.map {
            MergeInput(
                position = it.position.current,
                previous = it.position.previous,
                npoId = it.track.id,
                artist = it.track.artist,
                title = it.track.title,
                historySlug = EditionSlugs.historySlug(it.track.historyUrl),
            )
        })
        Log.i(TAG, "Imported $year: ${MatchKind.entries.joinToString { "${it.name}=${report.count(it)}" }}, conflicts=${report.conflicts.size}")
        val canonicalByPosition = report.entries.associate { it.position to it.canonicalId }

        db.withTransaction {
            db.tracks().upsert(positions.map { p ->
                val id = canonicalByPosition.getValue(p.position.current)
                val existing = db.tracks().get(id)
                TrackEntity(
                    id = id,
                    artist = p.track.artist.trim(),
                    title = p.track.title.trim(),
                    coverUrl = p.track.coverUrl ?: existing?.coverUrl,
                    previewUrl = p.track.previewUrl ?: existing?.previewUrl,
                    slug = EditionSlugs.historySlug(p.track.historyUrl) ?: existing?.slug,
                    detailPath = p.track.detailUrl ?: existing?.detailPath,
                    releaseYear = existing?.releaseYear,
                    searchText = searchText(p.track.artist, p.track.title),
                )
            })
            db.tracks().insertAliases(positions.mapNotNull { p ->
                p.track.id?.let { TrackAliasEntity(it, canonicalByPosition.getValue(p.position.current)) }
            })
            val previousEdition = db.editions().before(year)
            val previous = previousEdition?.let { db.charts().entries(it.year) }.orEmpty().associate { it.trackId to it.position }
            val entries = positions.map { p ->
                val id = canonicalByPosition.getValue(p.position.current)
                val prev = previous[id]
                ChartEntryEntity(
                    year = year,
                    position = p.position.current,
                    trackId = id,
                    plannedTime = p.broadcastUnixTime?.takeIf { it > 0 }?.div(1000),
                    previousPosition = prev,
                    isReentry = prev == null && db.charts().appearedBefore(id, year),
                )
            }
            db.charts().deleteYear(year)
            db.charts().insert(entries)
            val times = entries.mapNotNull { it.plannedTime }
            db.editions().upsert(
                EditionEntity(
                    year = year,
                    slug = slug,
                    chartDate = chart.chartDate,
                    plannedStart = times.minOrNull(),
                    plannedLastStart = times.maxOrNull(),
                    fromSeed = false,
                    etag = etag,
                    lastFetched = now,
                    isActive = chart.editionIsActive,
                ),
            )
        }
    }

    private suspend fun buildIndex(year: Int): TrackIndex {
        val index = TrackIndex()
        val aliases = db.tracks().aliases().groupBy({ it.trackId }, { it.npoId })
        db.tracks().indexRows().forEach { index.register(it.id, aliases[it.id].orEmpty(), it.slug, it.artist, it.title) }
        db.editions().before(year)?.let { prev ->
            val entries = db.charts().entries(prev.year)
            val byPosition = arrayOfNulls<String>(entries.maxOfOrNull { it.position } ?: 0)
            entries.forEach { byPosition[it.position - 1] = it.trackId }
            index.putEdition(prev.year, byPosition)
        }
        return index
    }

    private companion object {
        const val TAG = "EditionRepository"
        const val TWO_MINUTES = 120L
        const val TEN_MINUTES = 600L
        const val SIX_HOURS = 6 * 3600L
        const val TWENTY_HOURS = 20 * 3600L
        const val ONE_DAY = 24 * 3600L

        /** Editions sync may discover in one go (e.g. an app not updated for a year). */
        const val MAX_DISCOVERY_BACKLOG = 2
    }
}
