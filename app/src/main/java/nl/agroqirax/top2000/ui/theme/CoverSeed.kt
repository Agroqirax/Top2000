package nl.agroqirax.top2000.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.ktx.themeColorOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import nl.agroqirax.top2000.core.npo.CoverUrls
import kotlin.math.max
import kotlin.math.roundToInt

private val seedCache = LruCache<String, Color>(64)

/**
 * Quantizing is CPU-heavy and can't be cancelled midway, so it runs one at a time, off the callers'
 * scopes: a caller that gives up (a widget's timeout) doesn't waste the work, and several callers
 * asking for the same cover (app theme, player, every widget) share one run. Before this, those
 * ran in parallel, timed out, never got cached and kept all of Dispatchers.Default busy.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private val seedScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
private val inFlight = HashMap<String, Deferred<Color?>>()

/**
 * The Material seed colour of a cover image, or null when it can't be loaded. Uses the small
 * cover variant, which list rows have usually cached already.
 */
suspend fun coverSeed(context: Context, url: String): Color? {
    seedCache.get(url)?.let { return it }
    val job = synchronized(inFlight) {
        inFlight.getOrPut(url) {
            seedScope.async {
                try {
                    computeSeed(context.applicationContext, url)?.also { seedCache.put(url, it) }
                } finally {
                    synchronized(inFlight) { inFlight.remove(url) }
                }
            }
        }
    }
    return job.await()
}

private suspend fun computeSeed(context: Context, url: String): Color? {
    val request = ImageRequest.Builder(context)
        .data(CoverUrls.forSize(url, CoverUrls.SMALL_PX))
        .size(CoverUrls.SMALL_PX)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
    return result.image.toBitmap().downscaled().asImageBitmap().themeColorOrNull()
}

/** A seed colour needs few pixels; Coil may hand back up to twice [CoverUrls.SMALL_PX]. */
private fun Bitmap.downscaled(): Bitmap {
    val longest = max(width, height)
    if (longest <= SEED_PX) return this
    val factor = SEED_PX.toFloat() / longest
    return scale((width * factor).roundToInt().coerceAtLeast(1), (height * factor).roundToInt().coerceAtLeast(1))
}

private const val SEED_PX = 112

/** [coverSeed] for composables: null until known. */
@Composable
fun rememberCoverSeed(url: String?): Color? {
    val context = LocalContext.current
    var seed by remember(url) { mutableStateOf(url?.let(seedCache::get)) }
    LaunchedEffect(url) {
        if (url != null && seed == null) seed = coverSeed(context, url)
    }
    return seed
}
