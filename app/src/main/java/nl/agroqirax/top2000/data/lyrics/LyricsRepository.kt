package nl.agroqirax.top2000.data.lyrics

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.lyrics.Lyrics
import nl.agroqirax.top2000.core.lyrics.LyricsPicker
import nl.agroqirax.top2000.core.lyrics.LrclibTrack
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.text.TextNormalizer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** What to look lyrics up for; [durationS] is the length of the play on air, if known. */
data class LyricsQuery(val artist: String, val title: String, val durationS: Double?) {
    val key: String get() = TextNormalizer.nameKey(artist, title) + "|" + (durationS?.toInt() ?: "")
}

sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult
    data object NotFound : LyricsResult
    data object Failed : LyricsResult
}

/**
 * Lyrics from LRCLIB (largest catalogue of line-synced lyrics). Only asked when someone opens the
 * lyrics, at most three small requests per song, and answers are kept in memory for the session.
 */
class LyricsRepository(private val http: OkHttpClient) {
    private val cache = LruCache<String, LyricsResult>(40)

    suspend fun lyrics(query: LyricsQuery): LyricsResult {
        cache.get(query.key)?.let { return it }
        val result = try {
            withContext(Dispatchers.IO) { lookUp(query) }?.let { LyricsResult.Found(it) } ?: LyricsResult.NotFound
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Lyrics for ${query.artist} - ${query.title} failed", e)
            LyricsResult.Failed
        }
        if (result != LyricsResult.Failed) cache.put(query.key, result)
        return result
    }

    private fun lookUp(q: LyricsQuery): Lyrics? {
        var plain: Lyrics? = null
        // 1. Exact LRCLIB match (it matches the duration within a couple of seconds itself).
        if (q.durationS != null) {
            get(lrclib("get").addQueryParameter("artist_name", q.artist).addQueryParameter("track_name", q.title)
                .addQueryParameter("duration", q.durationS.toInt().toString()).build())
                ?.let { NpoJson.decodeFromString<LrclibTrack>(it) }
                ?.let { track -> LyricsPicker.fromLrclib(track)?.let { if (it.synced) return it else plain = it } }
        }
        // 2. LRCLIB search, picking the version as long as the play.
        // 3. Only if that finds no synced lyrics: the search again without "(Albumversie)" and the like.
        for (title in listOfNotNull(q.title, LyricsPicker.fallbackTitle(q.title))) {
            search(q.artist, title)?.let { results ->
                LyricsPicker.pickLrclib(results, q.durationS)?.let(LyricsPicker::fromLrclib)?.let { return it }
                if (plain == null) plain = results.firstNotNullOfOrNull { r -> LyricsPicker.fromLrclib(r.copy(syncedLyrics = null)) }
            }
        }
        return plain
    }

    private fun search(artist: String, title: String): List<LrclibTrack>? =
        get(lrclib("search").addQueryParameter("artist_name", artist).addQueryParameter("track_name", title).build())
            ?.let { NpoJson.decodeFromString<List<LrclibTrack>>(it) }

    private fun lrclib(endpoint: String) = LRCLIB.toHttpUrl().newBuilder().addPathSegments("api/$endpoint")

    /** Body of a successful response, null for "not found"; throws on other failures. */
    private fun get(url: HttpUrl): String? =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            when {
                r.code == 404 -> null
                !r.isSuccessful -> throw IOException("HTTP ${r.code} for ${url.host}")
                else -> r.body.string()
            }
        }

    private companion object {
        const val TAG = "Lyrics"
        const val LRCLIB = "https://lrclib.net"
    }
}
