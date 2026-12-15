package nl.agroqirax.top2000.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.importer.MatchCandidate
import nl.agroqirax.top2000.core.importer.TrackMatcher
import nl.agroqirax.top2000.data.db.AppDatabase

/**
 * Which of our songs a radio play is, so the player can favourite it and show its details: by
 * NPO's track id, and otherwise by name. NPO's radio often uses another id for a song than its
 * lists did ("Clean Bandit ft. Jess Glynne – Rather Be" was in the 2014 list as one, played in
 * 2026 as another), but spells it the same, so only an exact match counts ([TrackMatcher.exact]).
 *
 * Answers are remembered until [invalidate], e.g. when a new edition brings new songs.
 */
class TrackLookup(private val db: AppDatabase) {
    private val mutex = Mutex()
    private val known = HashMap<String, String?>()
    private var matcher: TrackMatcher? = null

    /** Our track id for a play, or null for a song that's never been in the list. */
    suspend fun trackId(npoId: String?, artist: String, title: String): String? = mutex.withLock {
        val key = npoId ?: "$artist|$title"
        if (key in known) return@withLock known[key]
        val id = npoId?.let { db.tracks().trackIdForNpoId(it) }
            ?: artist.takeIf { title.isNotBlank() }?.let { matcher().exact(it, title)?.id }
        known[key] = id
        id
    }

    suspend fun invalidate() = mutex.withLock {
        known.clear()
        matcher = null
    }

    private suspend fun matcher(): TrackMatcher = matcher ?: run {
        val rows = db.tracks().matchRows()
        withContext(Dispatchers.Default) { TrackMatcher(rows.map { MatchCandidate(it.id, it.artist, it.title, it.best) }) }
    }.also { matcher = it }
}
