package nl.agroqirax.top2000.widget

import androidx.glance.color.ColorProviders
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import nl.agroqirax.top2000.MainActivity
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.live.OnAir
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.playback.PlayerConnection

/** Home-screen widget: what's on NPO Radio 2, with a play/pause button. */
class NowPlayingWidget : GlanceAppWidget() {
    /** Exact: the cover behind it is cut and faded to fit the widget's own size. */
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(320.dp, 180.dp)))

    /** Everything one rendering needs, loaded outside composition. */
    private class Data(val np: NowPlaying, val playback: PlaybackStatus, val cover: Bitmap?, val colors: ColorProviders?, val now: Long)

    private suspend fun load(context: Context): Data {
        val c = context.container
        val np = c.nowPlaying.snapshot()
        return Data(np, c.nowPlaying.playback.value, widgetCover(context, np.coverUrl), widgetColors(context, np.coverUrl), c.clock.heard())
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        c.awaitReady()
        val initial = load(context)
        c.widgets.scheduleNext()
        provideContent {
            // The session outlives single updates: reload on every update request, not just once.
            val data by produceState(initial) { c.widgets.revisions.collect { value = load(context) } }
            Themed(data)
        }
    }

    /** For the widget picker (Android 15 and up): the newest list's number one, as if it's on air. */
    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val c = context.container
        c.awaitReady()
        val now = c.clock.now()
        val np = previewSong(context)?.let { song ->
            NowPlaying(
                onAir = OnAir(song.position, null, confirmed = true, pending = false, start = now - 120, end = now + 180, anchor = null),
                row = song,
                artist = song.artist,
                title = song.title,
                coverUrl = song.coverUrl,
            )
        } ?: NowPlaying()
        val data = Data(np, PlaybackStatus.STOPPED, widgetCover(context, np.coverUrl), widgetColors(context, np.coverUrl), now)
        provideContent { Themed(data) }
    }

    @Composable
    private fun Themed(d: Data) {
        if (d.colors != null) {
            GlanceTheme(d.colors) { Content(d.np, d.playback, d.cover, d.now) }
        } else {
            GlanceTheme { Content(d.np, d.playback, d.cover, d.now) }
        }
    }

    @Composable
    private fun Content(np: NowPlaying, playback: PlaybackStatus, cover: Bitmap?, now: Long) {
        val size = LocalSize.current
        val colors = GlanceTheme.colors
        val position = np.position
        val label = when {
            np.onAir?.pending == true -> R.string.player_coming_up
            position != null && np.onAir?.confirmed == true -> R.string.player_on_air
            position != null -> R.string.player_on_air_scheduled
            else -> R.string.player_on_radio2
        }
        // Too low for the cover to show above the text: beside it.
        val beside = size.width > size.height * 2 || size.height < LOW
        val upNext = if (size.height >= (if (beside) 180.dp else 260.dp)) np.upNext.take(2) else emptyList()
        val textHeight = (if (upNext.isEmpty()) 96.dp else 164.dp) * context().resources.configuration.fontScale
        Box(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(24.dp)
                .background(colors.widgetBackground)
                .clickable(actionStartActivity(MainActivity.playerIntent(context()))),
            contentAlignment = Alignment.TopStart,
        ) {
            if (cover != null) CoverBackground(cover, beside, textHeight)
            Column(
                GlanceModifier
                    .fillMaxSize()
                    .padding(start = if (beside && cover != null) textStart(size) else 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalAlignment = if (beside || cover == null) Alignment.CenterVertically else Alignment.Bottom,
            ) {
                Details(np, playback, now, label, upNext)
            }
        }
    }

    @Composable
    private fun ColumnScope.Details(np: NowPlaying, playback: PlaybackStatus, now: Long, label: Int, upNext: List<TimelineRow>) {
        val colors = GlanceTheme.colors
        val position = np.position
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    context().getString(label),
                    style = TextStyle(color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Text(
                    when {
                        np.title == null -> context().getString(R.string.station_name)
                        position != null -> "$position · ${np.title}"
                        else -> np.title
                    },
                    style = TextStyle(color = colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    maxLines = 2,
                )
                np.artist?.let {
                    Text(it, style = TextStyle(color = colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            CircleIconButton(
                imageProvider = ImageProvider(if (playback == PlaybackStatus.STOPPED) R.drawable.ic_play else R.drawable.ic_pause),
                contentDescription = context().getString(if (playback == PlaybackStatus.STOPPED) R.string.action_listen_live else R.string.action_pause),
                onClick = actionRunCallback<TogglePlaybackAction>(),
                backgroundColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            )
        }
        np.onAir?.progress(now)?.let { progress ->
            Spacer(GlanceModifier.height(10.dp))
            LinearProgressIndicator(
                progress = progress,
                modifier = GlanceModifier.fillMaxWidth().height(4.dp),
                color = colors.primary,
                backgroundColor = colors.surfaceVariant,
            )
        }
        if (upNext.isNotEmpty()) {
            Spacer(GlanceModifier.height(10.dp))
            Text(
                context().getString(R.string.live_up_next),
                style = TextStyle(color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
            )
            upNext.forEach { UpNextRow(it) }
        }
    }

    @Composable
    private fun UpNextRow(row: TimelineRow) {
        val colors = GlanceTheme.colors
        Row(GlanceModifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.position.toString(),
                style = TextStyle(color = colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.width(40.dp),
            )
            Text(
                "${row.title} · ${row.artist}",
                style = TextStyle(color = colors.onSurfaceVariant, fontSize = 13.sp),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
    }

    @Composable
    private fun context(): Context = androidx.glance.LocalContext.current

    companion object {
        private val LOW = 130.dp
    }
}

class TogglePlaybackAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        PlayerConnection(context.applicationContext).toggleAndRelease()
    }
}

class NowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()
}
