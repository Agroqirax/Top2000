package nl.agroqirax.top2000.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import nl.agroqirax.top2000.core.live.LiveDelay

/**
 * The app's notion of "now" in epoch seconds. With the debug options a time-travel offset can be set
 * to replay a past broadcast (e.g. 2025) as if it were live.
 */
class AppClock {
    @Volatile
    var offsetSeconds: Long = 0L

    fun now(): Long = System.currentTimeMillis() / 1000 + offsetSeconds

    /** [now] in epoch milliseconds, for what moves smoothly (progress bars). */
    fun nowMillis(): Long = System.currentTimeMillis() + offsetSeconds * 1000

    /**
     * The moment of the broadcast the listener hears now (epoch ms, on NPO's clock): [nowMillis]
     * less [LiveDelay.LISTENER_MS]. The same whether they listen, watch, or neither: see [LiveDelay].
     */
    fun heardMillis(): Long = nowMillis() - LiveDelay.LISTENER_MS

    /** [heardMillis] in epoch seconds. */
    fun heard(): Long = heardMillis() / 1000

    /** Wall-clock time, ignoring time travel: for cache ages and network politeness. */
    fun realNow(): Long = System.currentTimeMillis() / 1000

    /** Emits [now] immediately and then every [periodMillis]. */
    fun ticks(periodMillis: Long = 15_000): Flow<Long> = flow {
        while (true) {
            emit(now())
            delay(periodMillis)
        }
    }
}
