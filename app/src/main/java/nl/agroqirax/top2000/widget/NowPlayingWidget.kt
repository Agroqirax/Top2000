package nl.agroqirax.top2000.widget

import androidx.glance.color.ColorProviders
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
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
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import nl.agroqirax.top2000.MainActivity
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.playback.PlayerConnection

/** Home-screen widget: what's on NPO Radio 2, with a play/pause button. */
class NowPlayingWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    /** Everything one rendering needs, loaded outside composition. */
    private class Data(val np: NowPlaying, val playback: PlaybackStatus, val cover: Bitmap?, val colors: ColorProviders?, val now: Long)

    private suspend fun load(context: Context): Data {
        val c = context.container
        val np = c.nowPlaying.snapshot()
        return Data(np, c.nowPlaying.playback.value, widgetCover(context, np.coverUrl), widgetColors(context, np.coverUrl), c.clock.now())
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        c.awaitReady()
        val initial = load(context)
        c.widgets.scheduleNext()
        provideContent {
            // The session outlives single updates: reload on every update request, not just once.
            val data by produceState(initial) { c.widgets.revisions.collect { value = load(context) } }
            val d = data
            if (d.colors != null) {
                GlanceTheme(d.colors) { Content(d.np, d.playback, d.cover, d.now) }
            } else {
                GlanceTheme { Content(d.np, d.playback, d.cover, d.now) }
            }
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
        Column(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(24.dp)
                .background(colors.widgetBackground)
                .clickable(actionStartActivity(Intent(context(), MainActivity::class.java)))
                .padding(12.dp),
            // Centred: on a big widget (e.g. a tablet) the content used to sit at the top.
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CoverBox(cover, if (size.height >= LARGE.height) 72.dp else 56.dp)
                Spacer(GlanceModifier.width(12.dp))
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
            if (size.height >= LARGE.height && np.upNext.isNotEmpty()) {
                Spacer(GlanceModifier.height(10.dp))
                Text(
                    context().getString(R.string.live_up_next),
                    style = TextStyle(color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                )
                np.upNext.take(2).forEach { UpNextRow(it) }
            }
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
    private fun CoverBox(cover: Bitmap?, size: androidx.compose.ui.unit.Dp) {
        Box(
            GlanceModifier.size(size).cornerRadius(16.dp).background(GlanceTheme.colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(ImageProvider(cover), contentDescription = null, contentScale = ContentScale.Crop, modifier = GlanceModifier.size(size))
            } else {
                Image(ImageProvider(R.drawable.ic_radio), contentDescription = null, modifier = GlanceModifier.size(size / 2))
            }
        }
    }

    @Composable
    private fun context(): Context = androidx.glance.LocalContext.current

    companion object {
        private val SMALL = DpSize(180.dp, 80.dp)
        private val WIDE = DpSize(260.dp, 100.dp)
        private val LARGE = DpSize(260.dp, 180.dp)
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
