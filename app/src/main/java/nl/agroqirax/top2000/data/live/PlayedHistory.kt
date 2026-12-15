package nl.agroqirax.top2000.data.live

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.npo.PlayedPages
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.net.NpoClient
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.TreeMap

/**
 * The songs NPO Radio 2 played, from its played list ([PlayedPages]), for the List tab outside the
 * Top 2000: the miniplayer only lists the last few. Loaded an hour at a time, the current hour
 * when the tab opens ([refresh]) and earlier ones as the listener scrolls back ([loadOlder]); in
 * memory only.
 *
 * Request budget: one request per hour of songs (two for the odd hour with more than 12), only
 * when the list is open: [refresh] at most every [REFRESH_MS], [loadOlder] when scrolled to the
 * end, at most [MAX_DAYS] back. Not while time travelling: today's plays would only confuse it.
 */
class PlayedHistory(private val npo: NpoClient, private val clock: AppClock) {
    /** Whether there's more to load before the oldest play. */
    enum class Older { MORE, LOADING, FAILED, END }

    private val mutex = Mutex()

    /** Loaded hours (start, epoch seconds) → their plays; without gaps from the first to the last. */
    private val hours = TreeMap<Long, List<Play>>()
    private var refreshedAt = 0L
    private var emptyHours = 0

    private val _plays = MutableStateFlow<List<Play>>(emptyList())

    /** Every play loaded, newest first. */
    val plays: StateFlow<List<Play>> = _plays.asStateFlow()

    private val _older = MutableStateFlow(Older.MORE)
    val older: StateFlow<Older> = _older.asStateFlow()

    /** Loads the hours since the last refresh, the current one included; after a long break only that one. */
    suspend fun refresh() = locked { refreshLocked() }

    /** Loads the hour before the oldest loaded; does nothing while loading or at the end. */
    suspend fun loadOlder() = locked {
        if (_older.value == Older.END || _older.value == Older.FAILED) return@locked
        // Nothing loaded yet (the first refresh failed): that's what to load first.
        if (hours.isEmpty()) return@locked refreshLocked(force = true)
        val hour = hours.firstKey() - HOUR
        if (hourOf(clock.realNow()) - hour > MAX_DAYS * DAY) {
            _older.value = Older.END
            return@locked
        }
        _older.value = Older.LOADING
        _older.value = try {
            val plays = fetchHour(hour)
            hours[hour] = plays
            publish()
            // A run of empty hours: NPO has no list that far back (or it's down). Don't go on.
            emptyHours = if (plays.isEmpty()) emptyHours + 1 else 0
            if (emptyHours >= MAX_EMPTY_HOURS) Older.END else Older.MORE
        } catch (e: CancellationException) {
            _older.value = Older.MORE
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Played list failed", e)
            Older.FAILED
        }
    }

    /** After a failure: [loadOlder] tries again. */
    fun retry() {
        if (_older.value == Older.FAILED) _older.value = Older.MORE
    }

    private suspend fun refreshLocked(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && hours.isNotEmpty() && now - refreshedAt < REFRESH_MS) return
        val current = hourOf(clock.realNow())
        // Fill the hours since the last one loaded (it may still have been going on), or start
        // over after a long break rather than fill a gap of many hours.
        if (hours.isNotEmpty() && current - hours.lastKey() > MAX_CATCH_UP_HOURS * HOUR) {
            hours.clear()
            emptyHours = 0
            _older.value = Older.MORE
        }
        var hour = if (hours.isEmpty()) current else hours.lastKey()
        try {
            while (hour <= current) {
                hours[hour] = fetchHour(hour)
                hour += HOUR
            }
            refreshedAt = now
            if (_older.value == Older.FAILED) _older.value = Older.MORE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Played list failed", e)
            // Nothing to show at all: the list offers to try again.
            if (hours.isEmpty()) _older.value = Older.FAILED
        }
        publish()
    }

    /** Runs [block] unless it's time travelling or something is loading already (then it's dropped, not queued). */
    private suspend fun locked(block: suspend () -> Unit) {
        if (clock.offsetSeconds != 0L || !mutex.tryLock()) return
        try {
            block()
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun fetchHour(start: Long): List<Play> {
        val local = Instant.ofEpochSecond(start).atZone(AMSTERDAM)
        val date = local.toLocalDate()
        val first = npo.played(date, local.hour, 1) ?: throw IOException("Unexpected played list for $local")
        val rest = (2..first.pages.coerceAtMost(MAX_PAGES)).flatMap { page -> npo.played(date, local.hour, page)?.plays.orEmpty() }
        return first.plays + rest
    }

    private fun publish() {
        _plays.value = Play.merge(emptyList(), hours.values.flatten(), Int.MAX_VALUE)
    }

    private fun hourOf(epochSeconds: Long): Long =
        Instant.ofEpochSecond(epochSeconds).atZone(AMSTERDAM).truncatedTo(ChronoUnit.HOURS).toEpochSecond()

    private companion object {
        const val TAG = "PlayedHistory"
        const val HOUR = 3600L
        const val DAY = 86_400L
        const val REFRESH_MS = 5 * 60_000L
        const val MAX_CATCH_UP_HOURS = 3
        const val MAX_DAYS = 7
        const val MAX_EMPTY_HOURS = 3
        /** An hour has 12–16 songs: two pages; more would be a surprise. */
        const val MAX_PAGES = 3
    }
}
