package nl.agroqirax.top2000.data.live

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nl.agroqirax.top2000.core.npo.VisualRadio
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.net.NpoClient

/**
 * The visual radio stream URL, fetched when someone wants to watch and reused until shortly
 * before it expires (NPO hands out URLs that work for about a day).
 */
class VisualRadioRepository(private val npo: NpoClient, private val clock: AppClock) {
    private val mutex = Mutex()
    private var cached: String? = null
    private var validUntil = 0L

    suspend fun streamUrl(): String? = mutex.withLock {
        val now = clock.realNow()
        cached?.takeIf { now < validUntil }?.let { return it }
        val url = npo.visualRadioUrl() ?: return null
        cached = url
        validUntil = (VisualRadio.expiresAt(url) ?: (now + DEFAULT_LIFETIME)) - MARGIN
        url
    }

    /** After a playback error: the URL may have expired early. */
    suspend fun invalidate() = mutex.withLock {
        cached = null
    }

    private companion object {
        const val DEFAULT_LIFETIME = 60 * 60L
        const val MARGIN = 10 * 60L
    }
}
