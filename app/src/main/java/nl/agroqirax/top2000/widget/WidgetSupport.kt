package nl.agroqirax.top2000.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProviders
import androidx.glance.material3.ColorProviders
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.CoverUrls
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.theme.colorSchemeFor
import nl.agroqirax.top2000.ui.theme.coverSeed

/** Widget colours follow the app's colour source; light/dark follow the system. */
internal suspend fun widgetColors(context: Context, songCover: String?): ColorProviders? {
    val settings = context.container.settings.settings.first()
    // Device colours: Glance's default dynamic theme already uses the wallpaper on Android 12+.
    if (settings.colorSource == ColorSource.DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return null
    val seed: Color? = if (settings.colorSource == ColorSource.SONG && songCover != null) {
        withTimeoutOrNull(COVER_TIMEOUT_MS) { coverSeed(context, songCover) }
    } else {
        null
    }
    val plain = settings.copy(pureBlack = false)
    return ColorProviders(
        light = colorSchemeFor(context, plain, dark = false, songSeed = seed),
        dark = colorSchemeFor(context, plain, dark = true, songSeed = seed),
    )
}

/** A small cover bitmap (the list-row variant, usually cached already). */
internal suspend fun widgetCover(context: Context, url: String?): Bitmap? {
    if (url == null) return null
    return withTimeoutOrNull(COVER_TIMEOUT_MS) {
        val request = ImageRequest.Builder(context)
            .data(CoverUrls.forSize(url, CoverUrls.SMALL_PX))
            .size(CoverUrls.SMALL_PX)
            .allowHardware(false)
            .build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }
}

internal fun Context.isNight(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

private const val COVER_TIMEOUT_MS = 5_000L
