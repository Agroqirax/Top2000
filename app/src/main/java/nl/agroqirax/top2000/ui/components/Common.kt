package nl.agroqirax.top2000.ui.components

import android.animation.ValueAnimator
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import nl.agroqirax.top2000.container
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.npo.CoverUrls
import nl.agroqirax.top2000.ui.theme.LocalMovementColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun AppIcon(@DrawableRes icon: Int, contentDescription: String?, modifier: Modifier = Modifier) {
    Icon(painterResource(icon), contentDescription, modifier)
}

/** The song a [CoverImage] is of, so a cover can be looked up when NPO has none (see CoverRepository). */
data class CoverSong(val artist: String, val title: String)

/** The cover of [song], looked up while this is on screen. */
@Composable
private fun lookedUpCover(song: CoverSong): String? {
    val covers = LocalContext.current.container.covers
    val url by produceState(covers.cached(song.artist, song.title), song) { value = covers.cover(song.artist, song.title) }
    return url
}

/**
 * Album cover with a music-note placeholder. [song]: when [url] is null (NPO has no cover), one
 * is looked up elsewhere while this is on screen.
 */
@Composable
fun CoverImage(url: String?, size: Dp, modifier: Modifier = Modifier, corner: Dp = size / 5, song: CoverSong? = null) {
    @Suppress("NAME_SHADOWING")
    val url = url ?: song?.let { lookedUpCover(it) }
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(R.drawable.ic_music_note, null, Modifier.size(size / 2.5f))
        if (url != null) {
            val px = with(LocalDensity.current) { size.roundToPx() }
            val context = LocalContext.current
            // Coil's crossfade runs on its own clock, so it ignores "Remove animations" unless told.
            val fade = ValueAnimator.areAnimatorsEnabled()
            AsyncImage(
                model = remember(url, px, fade) {
                    ImageRequest.Builder(context).data(CoverUrls.forSize(url, px)).crossfade(fade).build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        }
    }
}

/** Tabular (fixed-width) digits so numbers line up in lists. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/** Chart position, bold with tabular digits so rows line up. */
@Composable
fun PositionNumber(position: Int, modifier: Modifier = Modifier, large: Boolean = false) {
    Text(
        text = position.toString(),
        modifier = modifier,
        style = (if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge).tabular(),
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.End,
    )
}

/**
 * Movement compared to the previous edition: ▲ risen, ▼ fallen, = stale, NEW, RE(-entry). Where a
 * song is shown big it ends the artist · year line; in lists it starts it, so the pills line up.
 * [scale]: larger, as in living-room mode.
 */
@Composable
fun DeltaChip(position: Int, previousPosition: Int?, isReentry: Boolean, modifier: Modifier = Modifier, scale: Float = 1f) {
    val colors = MaterialTheme.colorScheme
    val movement = LocalMovementColors.current
    val (text, container, content) = when {
        previousPosition == null && isReentry -> Triple(stringResource(R.string.delta_reentry), colors.secondaryContainer, colors.onSecondaryContainer)
        previousPosition == null -> Triple(stringResource(R.string.delta_new), colors.tertiaryContainer, colors.onTertiaryContainer)
        previousPosition > position -> Triple("▲${previousPosition - position}", movement.riseContainer, movement.onRiseContainer)
        previousPosition < position -> Triple("▼${position - previousPosition}", movement.fallContainer, movement.onFallContainer)
        else -> Triple("=", colors.surfaceContainerHighest, colors.onSurfaceVariant)
    }
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(50), modifier = modifier) {
        val style = MaterialTheme.typography.labelMedium
        Text(
            text = text,
            style = if (scale == 1f) style else style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight * scale),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp * scale, vertical = 2.dp * scale),
        )
    }
}

object TimeFormat {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

    fun time(epochSeconds: Long): String = Instant.ofEpochSecond(epochSeconds).atZone(zone).format(time)

    /** "Thu 25 Dec" in the user's language. */
    fun day(epochSeconds: Long): String =
        Instant.ofEpochSecond(epochSeconds).atZone(zone)
            .format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))

    fun dayTime(epochSeconds: Long): String = "${day(epochSeconds)} · ${time(epochSeconds)}"

    fun hourKey(epochSeconds: Long): Long = Instant.ofEpochSecond(epochSeconds).atZone(zone).let {
        it.toLocalDate().toEpochDay() * 24 + it.hour
    }
}

/** "3 d 4 h", "2 h 5 min", "12 min" — coarse, friendly countdown text. */
@Composable
fun durationText(seconds: Long): String {
    LocalConfiguration.current // re-read on locale changes
    return durationText(LocalContext.current, seconds)
}

fun durationText(context: Context, seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    val days = s / 86_400
    val hours = (s % 86_400) / 3_600
    val minutes = (s % 3_600) / 60
    return when {
        days > 0 -> context.getString(R.string.duration_days_hours, days, hours)
        hours > 0 -> context.getString(R.string.duration_hours_minutes, hours, minutes)
        else -> context.getString(R.string.duration_minutes, minutes.coerceAtLeast(1))
    }
}

@Composable
fun EmptyState(@DrawableRes icon: Int, title: String, body: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Column(
        modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(icon, null, Modifier.size(48.dp).padding(bottom = 8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * A pill that floats over a list to bring it back to what's on now ("Jump to now", "Follow
 * along"). Solid with a shadow, so the text scrolling under it doesn't show through.
 */
@Composable
fun FloatingPill(@DrawableRes icon: Int, text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalButton(
        onClick = onClick,
        elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = 3.dp, pressedElevation = 3.dp),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = modifier,
    ) {
        AppIcon(icon, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(text)
    }
}
