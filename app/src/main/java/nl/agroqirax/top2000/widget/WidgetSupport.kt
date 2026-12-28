package nl.agroqirax.top2000.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.CoverUrls
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.ui.theme.colorSchemeFor
import nl.agroqirax.top2000.ui.theme.coverSeed
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color as ComposeColor

/** Widget colours follow the app's colour source; light/dark follow the system. */
internal suspend fun widgetColors(context: Context, songCover: String?): ColorProviders? {
    val settings = context.container.settings.settings.first()
    // Device colours: Glance's default dynamic theme already uses the wallpaper on Android 12+.
    if (settings.colorSource == ColorSource.DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return null
    val seed: ComposeColor? = if (settings.colorSource == ColorSource.SONG && songCover != null) {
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

/**
 * The cover, for behind a widget. The large one, unless that has to come over a metered network:
 * with a new song every few minutes, day and night, that adds up. Then the small one the list has.
 */
internal suspend fun widgetCover(context: Context, url: String?): Bitmap? {
    if (url == null) return null
    val metered = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
    return loadCover(context, url, LARGE_COVER_PX, download = !metered) ?: loadCover(context, url, CoverUrls.SMALL_PX, download = true)
}

private suspend fun loadCover(context: Context, url: String, px: Int, download: Boolean): Bitmap? = withTimeoutOrNull(COVER_TIMEOUT_MS) {
    val request = ImageRequest.Builder(context)
        .data(CoverUrls.forSize(url, px))
        .size(px)
        .allowHardware(false)
        .networkCachePolicy(if (download) CachePolicy.ENABLED else CachePolicy.DISABLED)
        .build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}

/**
 * The cover as a widget's background, as on the app's player card: over the whole width at the
 * top, fading out above the text ([textHeight], at the bottom). A wide, low widget ([beside]) has
 * it at the start, faded out where the text starts (see [textStart]).
 *
 * The fade is a layer of its own, in the background's colour, stretched over the cover: launchers
 * don't always give a widget the size they say, and a fade in the picture would be cut off then.
 */
@Composable
internal fun CoverBackground(cover: Bitmap, beside: Boolean, textHeight: Dp) {
    val size = LocalSize.current
    val height = min(size.width, size.height)
    val picture = remember(cover, size, beside) { if (beside) cover else cover.top(height / size.width) }
    val fade = remember(size, beside, textHeight) {
        if (beside) {
            fade(vertical = false) { x -> smooth((x - 0.3f) / 0.7f) }
        } else {
            val text = (size.height - textHeight) / height
            val start = text - FADE_ABOVE_TEXT / height
            fade(vertical = true) { y ->
                val aboveText = AT_TEXT * smooth((y - start) / (text - start)) + (1 - AT_TEXT) * smooth((y - text) / 0.2f)
                // Always gone at its own end, also where that's above the text (in a high, narrow widget).
                max(aboveText, smooth((y - 0.55f) / 0.45f))
            }
        }
    }
    val area = when {
        beside -> GlanceModifier.fillMaxHeight().width(besideWidth(size))
        size.height > size.width -> GlanceModifier.fillMaxWidth().height(height)
        else -> GlanceModifier.fillMaxSize()
    }
    Box(area) {
        Image(ImageProvider(picture), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize())
        Image(
            ImageProvider(fade),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground),
            modifier = GlanceModifier.fillMaxSize(),
        )
    }
}

/** Where the text starts beside the cover. */
internal fun textStart(size: DpSize): Dp = besideWidth(size) + 4.dp

/** The cover is square, but leaves the text most of a small widget. */
private fun besideWidth(size: DpSize): Dp = min(size.height, size.width * 0.4f)

/** The top of the (square) cover, [part] of its width high. */
private fun Bitmap.top(part: Float): Bitmap {
    val square = min(width, height)
    val high = (square * part).roundToInt().coerceIn(1, square)
    return Bitmap.createBitmap(this, (width - square) / 2, (height - square) / 2, square, high)
}

/** A thin strip, to stretch and tint: as opaque as [opacity] says from 0 (the start or top) to 1. */
private fun fade(vertical: Boolean, opacity: (Float) -> Float): Bitmap {
    val pixels = IntArray(FADE_STEPS) { i ->
        Color.argb((opacity(i / (FADE_STEPS - 1f)).coerceIn(0f, 1f) * 255).roundToInt(), 255, 255, 255)
    }
    val (w, h) = if (vertical) 1 to FADE_STEPS else FADE_STEPS to 1
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

/** 0 to 1 with a soft start and end: a straight fade shows where it starts. */
private fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** What the previews in the widget picker show: the newest list's number one. */
internal suspend fun previewSong(context: Context): TimelineRow? {
    val db = context.container.db
    val year = db.editions().latest()?.year ?: return null
    return db.charts().timeline(year).first().firstOrNull()
}

internal fun Context.isNight(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

private const val COVER_TIMEOUT_MS = 5_000L
private const val LARGE_COVER_PX = 600

/** Over this height the cover fades before it gets to the text; there [AT_TEXT] of it is gone. */
private val FADE_ABOVE_TEXT = 56.dp
private const val AT_TEXT = 0.85f
private const val FADE_STEPS = 256
