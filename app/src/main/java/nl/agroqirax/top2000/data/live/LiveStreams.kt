package nl.agroqirax.top2000.data.live

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nl.agroqirax.top2000.core.npo.NpoPlayer
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.net.NpoClient
import nl.agroqirax.top2000.data.net.NpoClient.LiveStream

/**
 * The URLs of NPO Radio 2's live streams, fetched when someone wants to listen or watch and reused
 * until shortly before they expire (NPO hands out URLs that work for about a day).
 */
class LiveStreams(private val npo: NpoClient, private val clock: AppClock) {
    private val mutex = Mutex()
    private val cached = HashMap<String, Pair<String, Long>>()

    /** The visual radio: its multivariant playlist, from which the player picks a size. */
    suspend fun videoUrl(): String? = cachedOr("video") { npo.liveStreamUrl(LiveStream.VIDEO) }

    /**
     * The audio at [kbps] (NPO has 64, 128, 160 and 256): the one variant's playlist, so the
     * player keeps to the chosen quality.
     */
    suspend fun audioUrl(kbps: Int): String? = cachedOr("audio-$kbps") {
        val master = npo.liveStreamUrl(LiveStream.AUDIO) ?: return@cachedOr null
        NpoPlayer.variantUrl(npo.get(master), master, kbps)
    }

    /** After a playback error: a URL may have expired early. */
    suspend fun invalidate() = mutex.withLock { cached.clear() }

    private suspend fun cachedOr(key: String, fetch: suspend () -> String?): String? = mutex.withLock {
        val now = clock.realNow()
        cached[key]?.takeIf { now < it.second }?.let { return it.first }
        val url = fetch() ?: return null
        cached[key] = url to (NpoPlayer.expiresAt(url) ?: (now + DEFAULT_LIFETIME)) - MARGIN
        url
    }

    private companion object {
        const val DEFAULT_LIFETIME = 60 * 60L
        const val MARGIN = 10 * 60L
    }
}
