package nl.agroqirax.top2000.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import nl.agroqirax.top2000.MainActivity
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.ui.components.TimeFormat
import nl.agroqirax.top2000.ui.components.durationText
import java.time.Instant

/** What a countdown widget points at, resolved from local data. */
data class CountdownTarget(
    val state: State,
    val position: Int? = null,
    val title: String? = null,
    val artist: String? = null,
    val coverUrl: String? = null,
    val trackId: String? = null,
    val planned: Long? = null,
    val year: Int? = null,
) {
    enum class State { COUNTING, ON_AIR, PLAYED, NOT_IN_LIST, AWAITING_LIST, UNSCHEDULED, NO_FAVORITES }
}

/** Counts down to a chosen song, or to the next favourite. Configured by [CountdownConfigActivity]. */
class CountdownWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        c.awaitReady()
        val prefs: Preferences = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val now = c.clock.now()
        val target = resolve(context, prefs[TRACK_ID], now)
        val cover = widgetCover(context, target.coverUrl)
        val colors = widgetColors(context, target.coverUrl)
        // The chronometer runs on the device clock; translate from the (possibly time-travelling) app clock.
        val elapsedBase = target.planned?.let { SystemClock.elapsedRealtime() + (it - now) * 1000 }
        c.widgets.scheduleNext()
        provideContent {
            if (colors != null) GlanceTheme(colors) { Content(target, cover, now, elapsedBase) } else GlanceTheme { Content(target, cover, now, elapsedBase) }
        }
    }

    @Composable
    private fun Content(target: CountdownTarget, cover: Bitmap?, now: Long, elapsedBase: Long?) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val medium = LocalSize.current.width >= MEDIUM.width && LocalSize.current.height >= MEDIUM.height
        val open = target.trackId?.let { MainActivity.songIntent(context, it) } ?: MainActivity.listIntent(context)
        Column(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(24.dp)
                .background(colors.widgetBackground)
                .clickable(actionStartActivity(open))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (medium && target.title != null) {
                    Box(GlanceModifier.size(44.dp).cornerRadius(12.dp).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                        if (cover != null) {
                            Image(ImageProvider(cover), null, contentScale = ContentScale.Crop, modifier = GlanceModifier.size(44.dp))
                        }
                    }
                    Spacer(GlanceModifier.width(10.dp))
                }
                Column(GlanceModifier.defaultWeight()) {
                    Text(
                        when {
                            target.title == null -> context.getString(R.string.widget_next_favorite)
                            target.position != null -> "${target.position} · ${target.title}"
                            else -> target.title
                        },
                        style = TextStyle(color = colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        maxLines = if (medium) 2 else 1,
                    )
                    target.artist?.let { Text(it, style = TextStyle(color = colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1) }
                }
            }
            Spacer(GlanceModifier.width(4.dp))
            val planned = target.planned
            when (target.state) {
                CountdownTarget.State.COUNTING -> {
                    if (planned != null && planned - now <= CHRONOMETER_SECONDS && elapsedBase != null) {
                        val views = RemoteViews(context.packageName, R.layout.widget_chronometer).apply {
                            setChronometer(R.id.countdown, elapsedBase, null, true)
                            setChronometerCountDown(R.id.countdown, true)
                            setTextColor(R.id.countdown, colors.primary.getColor(context).toArgb())
                        }
                        AndroidRemoteViews(views)
                    } else if (planned != null) {
                        Big(durationText(context, planned - now))
                    }
                    planned?.let { Small(context.getString(R.string.widget_planned, TimeFormat.dayTime(it))) }
                }
                CountdownTarget.State.ON_AIR -> Big(context.getString(R.string.player_on_air))
                CountdownTarget.State.PLAYED -> {
                    Big(context.getString(R.string.widget_played))
                    planned?.let { Small(TimeFormat.dayTime(it)) }
                }
                CountdownTarget.State.NOT_IN_LIST -> Small(context.getString(R.string.widget_not_in_list, target.year ?: 0))
                CountdownTarget.State.AWAITING_LIST -> Small(context.getString(R.string.status_awaiting, target.year ?: 0))
                CountdownTarget.State.UNSCHEDULED -> Small(context.getString(R.string.widget_unscheduled))
                CountdownTarget.State.NO_FAVORITES -> Small(context.getString(R.string.widget_no_favorites))
            }
        }
    }

    @Composable
    private fun Big(text: String) {
        Text(text, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }

    @Composable
    private fun Small(text: String) {
        Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 2)
    }

    companion object {
        val TRACK_ID = stringPreferencesKey("track_id")
        private val SMALL = DpSize(110.dp, 70.dp)
        private val MEDIUM = DpSize(200.dp, 110.dp)

        /** Switch to a ticking chronometer in the last hour. */
        private const val CHRONOMETER_SECONDS = 3_600L

        /** After the planned start a song counts as on air for this long. */
        private const val ON_AIR_SECONDS = 5 * 60L

        suspend fun resolve(context: Context, trackId: String?, now: Long): CountdownTarget {
            val db = context.container.db
            val latest = db.editions().latest()
            val date = Instant.ofEpochSecond(now).atZone(AMSTERDAM).toLocalDate()
            val awaitingYear = date.year.takeIf { date.monthValue >= 11 && (latest?.year ?: 0) < it }
            if (trackId == null) {
                if (awaitingYear != null || latest == null) return CountdownTarget(CountdownTarget.State.AWAITING_LIST, year = awaitingYear)
                val next = db.favorites().upcomingAlerts(latest.year, now - ON_AIR_SECONDS).firstOrNull()
                    ?: return CountdownTarget(CountdownTarget.State.NO_FAVORITES)
                return CountdownTarget(
                    if (next.plannedTime > now) CountdownTarget.State.COUNTING else CountdownTarget.State.ON_AIR,
                    next.position, next.title, next.artist, next.coverUrl, next.trackId, next.plannedTime, latest.year,
                )
            }
            val track = db.tracks().get(trackId) ?: return CountdownTarget(CountdownTarget.State.NO_FAVORITES)
            fun target(state: CountdownTarget.State, position: Int? = null, planned: Long? = null, year: Int? = latest?.year) =
                CountdownTarget(state, position, track.title, track.artist, track.coverUrl, track.id, planned, year)
            if (awaitingYear != null || latest == null) return target(CountdownTarget.State.AWAITING_LIST, year = awaitingYear)
            val entry = db.charts().entry(latest.year, trackId) ?: return target(CountdownTarget.State.NOT_IN_LIST)
            val planned = entry.plannedTime ?: return target(CountdownTarget.State.UNSCHEDULED, entry.position)
            val state = when {
                planned > now -> CountdownTarget.State.COUNTING
                now - planned < ON_AIR_SECONDS -> CountdownTarget.State.ON_AIR
                else -> CountdownTarget.State.PLAYED
            }
            return target(state, entry.position, planned)
        }
    }
}

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountdownWidget()
}
