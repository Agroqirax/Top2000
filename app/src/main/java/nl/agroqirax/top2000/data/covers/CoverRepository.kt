package nl.agroqirax.top2000.data.covers

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.covers.DeezerCovers
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.db.CoverLookupEntity
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Covers for songs NPO has none for, from Deezer ([DeezerCovers]): looked up when such a song
 * shows on screen, one request each, and kept. "None found" is kept too, and asked again after
 * [RETRY_AFTER]; a failure (offline) isn't, so the next showing tries again.
 */
class CoverRepository(
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val clock: AppClock,
) {
    /** This session's answers by song key; "" for none found. */
    private val known = ConcurrentHashMap<String, String>()

    /** One request at a time: asks for the same song wait for the first one's answer. */
    private val mutex = Mutex()
    private var lastRequestElapsed = 0L

    private fun key(artist: String, title: String) = TextNormalizer.nameKey(artist, title)

    /** The cover already known this session, without waiting. */
    fun cached(artist: String, title: String): String? = known[key(artist, title)]?.ifEmpty { null }

    /** The song's cover: from memory, the database, or Deezer. Null when there's none (or no connection). */
    suspend fun cover(artist: String, title: String): String? {
        val key = key(artist, title)
        known[key]?.let { return it.ifEmpty { null } }
        return mutex.withLock {
            known[key]?.let { return@withLock it.ifEmpty { null } }
            val now = clock.realNow()
            val saved = db.covers().get(key)
            val url = if (saved != null && (saved.coverUrl != null || now - saved.checkedAt < RETRY_AFTER)) {
                saved.coverUrl
            } else {
                try {
                    // Once asked, the answer is kept even if the song has left the screen meanwhile.
                    withContext(NonCancellable) {
                        lookUp(artist, title).also { db.covers().upsert(CoverLookupEntity(key, it, now)) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Cover for $artist - $title failed", e)
                    return@withLock null
                }
            }
            known[key] = url.orEmpty()
            url
        }
    }

    private suspend fun lookUp(artist: String, title: String): String? {
        val wait = MIN_GAP_MS - (SystemClock.elapsedRealtime() - lastRequestElapsed)
        if (wait > 0) delay(wait)
        lastRequestElapsed = SystemClock.elapsedRealtime()
        val body = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(DeezerCovers.searchUrl(artist, title)).build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                r.body.string()
            }
        }
        return DeezerCovers.pick(body, artist, title)
    }

    private companion object {
        const val TAG = "Covers"

        /** Deezer allows 50 requests in 5 s; a list scrolled through stays well under it. */
        const val MIN_GAP_MS = 100L

        /** When nothing was found: Deezer's catalogue grows, so ask again after a month. */
        const val RETRY_AFTER = 30 * 24 * 3600L
    }
}
