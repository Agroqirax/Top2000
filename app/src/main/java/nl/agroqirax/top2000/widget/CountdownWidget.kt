package nl.agroqirax.top2000.widget

import androidx.glance.currentState
import androidx.glance.color.ColorProviders
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.glance.layout.width
import androidx.glance.layout.height
import android.view.Gravity
import androidx.compose.ui.unit.Dp
import android.util.TypedValue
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
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import nl.agroqirax.top2000.MainActivity
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.notify.COUNTDOWN_EARLY_SECONDS
import nl.agroqirax.top2000.notify.ON_AIR_SECONDS
import nl.agroqirax.top2000.ui.components.TimeFormat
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

    /** Exact: the cover behind it is cut and faded to fit the widget's own size. */
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 180.dp)))

    /** Everything one rendering needs, loaded outside composition. */
    private class Data(
        val target: CountdownTarget,
        val cover: Bitmap?,
        val colors: ColorProviders?,
        val now: Long,
        val elapsedBase: Long?,
        /** See [ticks]. */
        val exact: Boolean = true,
    )

    private suspend fun load(context: Context, trackId: String?): Data {
        val now = context.container.clock.now()
        val target = resolve(context, trackId, now)
        // The chronometer runs on the device clock; translate from the (possibly time-travelling) app clock.
        val elapsedBase = target.planned?.let { SystemClock.elapsedRealtime() + it * 1000 - context.container.clock.nowMillis() }
        // NPO's cover, or else one looked up (see CoverRepository).
        val cover = target.coverUrl ?: target.artist?.let { a -> target.title?.let { t -> context.container.covers.cover(a, t) } }
        return Data(target, widgetCover(context, cover), widgetColors(context, cover), now, elapsedBase, context.container.alarms.canScheduleExact())
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        c.awaitReady()
        val prefs: Preferences = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val initial = load(context, prefs[TRACK_ID])
        c.widgets.scheduleNext()
        provideContent {
            // The session outlives single updates: reload on every update request and when the
            // widget is pointed at another song (the config screen changes the state).
            val trackId = currentState(TRACK_ID)
            val data by produceState(initial, trackId) { c.widgets.revisions.collect { value = load(context, trackId) } }
            Themed(data)
        }
    }

    /** For the widget picker (Android 15 and up): the newest list's number one, some days away. */
    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val c = context.container
        c.awaitReady()
        val song = previewSong(context)
        val planned = song?.plannedTime ?: c.clock.now()
        val target = if (song == null) {
            CountdownTarget(CountdownTarget.State.NO_FAVORITES)
        } else {
            CountdownTarget(CountdownTarget.State.COUNTING, song.position, song.title, song.artist, song.coverUrl, song.trackId, planned, song.year)
        }
        val data = Data(target, widgetCover(context, target.coverUrl), widgetColors(context, target.coverUrl), planned - PREVIEW_DAYS * DAY, null)
        provideContent { Themed(data) }
    }

    @Composable
    private fun Themed(d: Data) {
        if (d.colors != null) {
            GlanceTheme(d.colors) { Content(d) }
        } else {
            GlanceTheme { Content(d) }
        }
    }

    /**
     * The biggest that fits is used. Wide ones put the countdown beside the song, and both beside
     * the cover, so a one-row strip still has room for all; in the others they're below it, [text] high.
     */
    private enum class Layout(
        val size: DpSize,
        val wide: Boolean,
        val text: Dp,
        val bigSp: Int,
        val padding: Dp,
        val artist: Boolean,
        val detail: Boolean,
        val titleLines: Int,
    ) {
        SMALL(DpSize(110.dp, 70.dp), wide = false, text = 62.dp, bigSp = 24, padding = 10.dp, artist = false, detail = false, titleLines = 1),
        MEDIUM(DpSize(150.dp, 100.dp), wide = false, text = 82.dp, bigSp = 26, padding = 12.dp, artist = true, detail = false, titleLines = 1),
        TALL(DpSize(150.dp, 130.dp), wide = false, text = 104.dp, bigSp = 28, padding = 12.dp, artist = true, detail = true, titleLines = 1),
        WIDE(DpSize(280.dp, 70.dp), wide = true, text = 0.dp, bigSp = 26, padding = 10.dp, artist = true, detail = false, titleLines = 1),
        WIDE_TALL(DpSize(340.dp, 104.dp), wide = true, text = 0.dp, bigSp = 30, padding = 12.dp, artist = true, detail = true, titleLines = 1),
        ;

        companion object {
            /** Wide ones only for a widget that's low too: a higher one shows more of the cover the other way. */
            fun of(size: DpSize): Layout {
                val fitting = entries.filter { it.size.width <= size.width && it.size.height <= size.height }
                val low = size.width > size.height * 2
                return fitting.lastOrNull { it.wide == low } ?: fitting.lastOrNull { !it.wide } ?: SMALL
            }
        }
    }

    /** The big line ([big] text or a ticking chronometer), a smaller [detail], or just a [message]. */
    private class Status(
        val big: String? = null,
        val chronometer: Boolean = false,
        val detail: String? = null,
        val message: String? = null,
    ) {
        val hasBig: Boolean get() = chronometer || big != null
    }

    private fun status(context: Context, target: CountdownTarget, now: Long, exact: Boolean): Status {
        val planned = target.planned
        return when (target.state) {
            CountdownTarget.State.COUNTING -> when {
                planned == null -> Status()
                planned - now < CHRONOMETER_SECONDS && !ticks(planned - now, exact) -> Status(big = TimeFormat.time(planned), detail = TimeFormat.day(planned))
                planned - now < CHRONOMETER_SECONDS -> Status(chronometer = true, detail = TimeFormat.dayTime(planned))
                else -> {
                    val days = ((planned - now) / DAY).toInt()
                    Status(big = context.resources.getQuantityString(R.plurals.widget_in_days, days, days), detail = TimeFormat.dayTime(planned))
                }
            }
            CountdownTarget.State.ON_AIR -> Status(big = context.getString(R.string.player_on_air), detail = planned?.let(TimeFormat::time))
            CountdownTarget.State.PLAYED -> Status(big = context.getString(R.string.widget_played), detail = planned?.let(TimeFormat::dayTime))
            CountdownTarget.State.NOT_IN_LIST -> Status(message = context.getString(R.string.widget_not_in_list, target.year ?: 0))
            CountdownTarget.State.AWAITING_LIST -> Status(message = context.getString(R.string.status_awaiting, target.year ?: 0))
            CountdownTarget.State.UNSCHEDULED -> Status(message = context.getString(R.string.widget_unscheduled))
            CountdownTarget.State.NO_FAVORITES -> Status(message = context.getString(R.string.widget_no_favorites))
        }
    }

    @Composable
    private fun Content(d: Data) {
        val target = d.target
        val cover = d.cover
        val elapsedBase = d.elapsedBase
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val size = LocalSize.current
        val layout = Layout.of(size)
        val status = status(context, target, d.now, d.exact)
        val open = target.trackId?.let { MainActivity.songIntent(context, it) } ?: MainActivity.listIntent(context)
        Box(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(24.dp)
                .background(colors.widgetBackground)
                .clickable(actionStartActivity(open)),
            contentAlignment = Alignment.TopStart,
        ) {
            if (cover != null) CoverBackground(cover, layout.wide, layout.text * context.resources.configuration.fontScale)
            // Gaps are padding, not Spacers: a Spacer without a height stretches to fill a Column.
            if (layout.wide) {
                val start = if (cover != null) textStart(size) else layout.padding
                Row(
                    GlanceModifier.fillMaxSize().padding(start = start, top = layout.padding, end = layout.padding, bottom = layout.padding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(GlanceModifier.defaultWeight().padding(end = 8.dp)) {
                        Title(target, layout.titleLines)
                        target.artist?.let { Secondary(it, 1) }
                        status.message?.let { Secondary(it, 2) }
                        if (layout.detail) status.detail?.let { Secondary(it, 1) }
                    }
                    if (status.hasBig) Big(status, layout, elapsedBase)
                }
            } else {
                Column(
                    GlanceModifier.fillMaxSize().padding(layout.padding),
                    verticalAlignment = if (cover != null) Alignment.Bottom else Alignment.CenterVertically,
                ) {
                    Title(target, layout.titleLines)
                    if (layout.artist) target.artist?.let { Secondary(it, 1) }
                    status.message?.let { Secondary(it, 2) }
                    if (status.hasBig) Big(status, layout, elapsedBase)
                    if (layout.detail) status.detail?.let { Secondary(it, 1) }
                }
            }
        }
    }

    @Composable
    private fun Title(target: CountdownTarget, maxLines: Int) {
        val context = LocalContext.current
        Text(
            when {
                target.title == null -> context.getString(R.string.widget_next_favorite)
                target.position != null -> "${target.position} · ${target.title}"
                else -> target.title
            },
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            maxLines = maxLines,
        )
    }

    @Composable
    private fun Secondary(text: String, maxLines: Int) {
        Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = maxLines)
    }

    @Composable
    private fun Big(status: Status, layout: Layout, elapsedBase: Long?) {
        val context = LocalContext.current
        val color = GlanceTheme.colors.primary
        if (status.chronometer && elapsedBase != null) {
            // Ticks by itself on the home screen, so the countdown needs no app wake-ups.
            val views = RemoteViews(context.packageName, R.layout.widget_chronometer).apply {
                setChronometer(R.id.countdown, elapsedBase, null, true)
                setChronometerCountDown(R.id.countdown, true)
                // dp, not sp: the frame below has a fixed size, so larger system fonts must not overflow it.
                setTextViewTextSize(R.id.countdown, TypedValue.COMPLEX_UNIT_DIP, layout.bigSp.toFloat())
                setTextColor(R.id.countdown, color.getColor(context).toArgb())
                setInt(R.id.countdown, "setGravity", (if (layout.wide) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL)
            }
            // Glance stretches an embedded view without a size (it took the title's width in a Row
            // and all spare height in a Column), so give it room for "23:59:59" and no more.
            AndroidRemoteViews(views, GlanceModifier.width((layout.bigSp * 4.6f).dp).height((layout.bigSp * 1.35f).dp))
        } else if (status.big != null) {
            Text(status.big, style = TextStyle(color = color, fontSize = layout.bigSp.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }

    companion object {
        val TRACK_ID = stringPreferencesKey("track_id")
        private const val DAY = 86_400L
        private const val PREVIEW_DAYS = 3

        /**
         * Below a day the countdown is a ticking chronometer (H:MM:SS). Further out a day count is
         * enough, and stays right with the hourly refresh.
         */
        private const val CHRONOMETER_SECONDS = DAY

        /**
         * Whether the countdown ticks with [left] seconds to go. The chronometer goes on below zero
         * until the widget is redrawn. An exact alarm does that in time; without one it can be
         * [WidgetUpdater.INEXACT_SECONDS] late, so the last stretch shows the planned time instead.
         */
        private fun ticks(left: Long, exact: Boolean): Boolean = exact || left > WidgetUpdater.INEXACT_SECONDS

        /** When a widget showing [target] looks different next (its day count aside); null when it won't. */
        fun nextChange(target: CountdownTarget, now: Long, exact: Boolean): Long? {
            val planned = target.planned ?: return null
            return when (target.state) {
                CountdownTarget.State.COUNTING -> {
                    val lastStretch = planned - WidgetUpdater.INEXACT_SECONDS
                    if (!exact && now < lastStretch) lastStretch else planned - COUNTDOWN_EARLY_SECONDS
                }
                CountdownTarget.State.ON_AIR -> planned + ON_AIR_SECONDS
                else -> null
            }
        }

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
                    if (next.plannedTime > now + COUNTDOWN_EARLY_SECONDS) CountdownTarget.State.COUNTING else CountdownTarget.State.ON_AIR,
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
                planned > now + COUNTDOWN_EARLY_SECONDS -> CountdownTarget.State.COUNTING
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
