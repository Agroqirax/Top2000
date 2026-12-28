package nl.agroqirax.top2000.data.repo

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import nl.agroqirax.top2000.core.npo.SongPage
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.db.TrackDetailsEntity
import nl.agroqirax.top2000.data.net.NpoClient

/**
 * YouTube id, Spotify link and background story from the NPO song page. Fetched only when
 * someone opens that song, then kept for a month (a missing page is remembered too), so a
 * device asks NPO at most once per song per month.
 */
class TrackDetailsRepository(
    private val db: AppDatabase,
    private val npo: NpoClient,
    private val clock: AppClock,
) {
    private val mutex = Mutex()

    // Rows cached before stories were cleaned can still hold HTML, or no story to speak of; clean them here rather
    // than asking NPO again.
    fun observe(trackId: String) = db.tracks().observeDetails(trackId).map { d ->
        d?.copy(summary = d.summary?.let(SongPage::story))
    }

    suspend fun refreshIfStale(trackId: String) = mutex.withLock {
        val now = clock.realNow()
        val cached = db.tracks().details(trackId)
        if (cached != null && now - cached.fetchedAt < MAX_AGE) return@withLock
        val path = db.tracks().get(trackId)?.detailPath ?: return@withLock
        try {
            val html = npo.songPage(path)
            val details = html?.let { withContext(Dispatchers.Default) { SongPage.parse(it) } }
            db.tracks().upsertDetails(
                TrackDetailsEntity(
                    trackId = trackId,
                    youtubeId = details?.youtubeId,
                    spotifyUrl = details?.spotifyUrl,
                    summary = details?.summary,
                    fetchedAt = now,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline or NPO hiccup: try again next time the song is opened.
            Log.w(TAG, "Song page for $trackId failed", e)
        }
    }

    private companion object {
        const val TAG = "TrackDetails"
        const val MAX_AGE = 30 * 24 * 3600L
    }
}
