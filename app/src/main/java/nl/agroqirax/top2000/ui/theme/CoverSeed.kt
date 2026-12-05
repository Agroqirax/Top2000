package nl.agroqirax.top2000.ui.theme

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

private val seedCache = LruCache<String, Color>(64)

/** The Material seed colour extracted from a cover image (cached), or null while unknown. */
@Composable
fun rememberCoverSeed(url: String?): Color? {
    val context = LocalContext.current
    var seed by remember(url) { mutableStateOf(url?.let(seedCache::get)) }
    LaunchedEffect(url) {
        if (url == null || seed != null) return@LaunchedEffect
        val request = ImageRequest.Builder(context).data(url).size(128).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return@LaunchedEffect
        val color = withContext(Dispatchers.Default) {
            result.image.toBitmap().asImageBitmap().themeColorOrNull()
        } ?: return@LaunchedEffect
        seedCache.put(url, color)
        seed = color
    }
    return seed
}
