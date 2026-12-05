package nl.agroqirax.top2000.ui.theme

import android.content.Context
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
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.ktx.themeColorOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.npo.CoverUrls

private val seedCache = LruCache<String, Color>(64)

/**
 * The Material seed colour of a cover image, or null when it can't be loaded. Uses the small
 * cover variant, which list rows have usually cached already.
 */
suspend fun coverSeed(context: Context, url: String): Color? {
    seedCache.get(url)?.let { return it }
    val request = ImageRequest.Builder(context)
        .data(CoverUrls.forSize(url, CoverUrls.SMALL_PX))
        .size(CoverUrls.SMALL_PX)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
    val color = withContext(Dispatchers.Default) { result.image.toBitmap().asImageBitmap().themeColorOrNull() } ?: return null
    seedCache.put(url, color)
    return color
}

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
