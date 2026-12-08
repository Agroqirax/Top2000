package nl.agroqirax.top2000.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.data.db.AlertRow
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.live.FetchInfo
import nl.agroqirax.top2000.data.live.IcyEvent
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.data.prefs.AppSettings
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DebugSection(val title: String, val rows: List<Pair<String, String>>)

/** Things read from the database and settings, refreshed every few seconds. */
private class Stored(
    val edition: EditionEntity?,
    val settings: AppSettings,
    val lastSync: Long,
    val notifiedUntil: Long,
    val lyricsOffsetMs: Long,
    val lyricsVideoOffsetMs: Long,
    val videoLatencyMs: Long?,
    val nextAlert: AlertRow?,
    val canPost: Boolean,
    val canScheduleExact: Boolean,
)

private class Live(
    val np: NowPlaying,
    val plays: List<Play>,
    val icy: IcyEvent?,
    val playback: PlaybackStatus,
    val fetch: FetchInfo?,
)

/**
 * Broadcast-week diagnostics: what the app thinks is on air and why. Labels are English only;
 * this screen exists in debug builds alone. All times are Amsterdam time.
 */
class DebugViewModel(private val container: AppContainer) : ViewModel() {
    private val np = container.nowPlaying

    private val stored = flow {
        while (true) {
            emit(load())
            delay(5_000)
        }
    }

    private val live = combine(np.state, np.plays, np.icy, np.playback, np.lastFetch) { state, plays, icy, playback, fetch ->
        Live(state, plays, icy, playback, fetch)
    }

    val sections: StateFlow<List<DebugSection>> = combine(live, stored, container.clock.ticks(1_000)) { l, s, now -> build(l, s, now) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun checkNow() = np.checkNow()

    fun postNextAlert() = viewModelScope.launch { container.alarms.notifyNextNow() }

    fun updateWidgets() = viewModelScope.launch { container.widgets.updateAll() }

    /** Set while a New Year try-out runs. */
    val newYearTest = np.newYearTest

    /** Midnight in 70 s, as heard: a minute of countdown, the last ten seconds, then the celebration. */
    fun testNewYear() {
        np.newYearTest.value = container.clock.nowMillis() - np.listenerDelayMs() + 70_000
    }

    fun stopNewYearTest() {
        np.newYearTest.value = null
    }

    /** The same as on screen, as plain text to paste into a bug report. */
    fun asText(): String = sections.value.joinToString("\n\n") { section ->
        "## ${section.title}\n" + section.rows.joinToString("\n") { (k, v) -> "$k: $v" }
    }

    private suspend fun load(): Stored {
        val prefs = container.settings
        val edition = container.db.editions().latest()
        val now = container.clock.now()
        return Stored(
            edition = edition,
            settings = prefs.settings.first(),
            lastSync = prefs.lastSync(),
            notifiedUntil = prefs.notifiedUntil(),
            lyricsOffsetMs = prefs.lyricsOffset.first(),
            lyricsVideoOffsetMs = prefs.lyricsVideoOffset.first(),
            videoLatencyMs = container.nowPlaying.videoLatency.value,
            nextAlert = edition?.let { container.db.favorites().upcomingAlerts(it.year, now).firstOrNull() },
            canPost = container.notifications.canPost(),
            canScheduleExact = container.alarms.canScheduleExact(),
        )
    }

    private fun build(l: Live, s: Stored, now: Long): List<DebugSection> {
        val realNow = System.currentTimeMillis() / 1000
        val schedule = np.liveEdition.value?.schedule
        val resolver = np.liveEdition.value?.resolver
        val onAir = l.np.onAir
        val anchor = onAir?.anchor
        val anchorPlanned = anchor?.let { schedule?.planned(it.position) }
        return listOf(
            DebugSection(
                "Clock",
                listOf(
                    "Real time" to time(realNow),
                    "App time" to time(now),
                    "Time travel" to if (s.settings.timeTravelOffset == 0L) "off" else seconds(s.settings.timeTravelOffset),
                ),
            ),
            DebugSection(
                "Edition",
                listOf(
                    "Latest" to (s.edition?.let { "${it.year} (${it.slug})" } ?: "—"),
                    "Phase" to l.np.phase.name,
                    "Planned" to "${time(s.edition?.plannedStart)} → ${time(s.edition?.plannedLastStart)}",
                    "Source" to (s.edition?.let { if (it.fromSeed) "seed" else "network" } ?: "—"),
                    "Active (NPO)" to (s.edition?.isActive?.toString() ?: "—"),
                    "Last fetched" to time(s.edition?.lastFetched),
                    "ETag" to (s.edition?.etag ?: "—"),
                    "Last sync check" to time(s.lastSync.takeIf { it > 0 }),
                ),
            ),
            DebugSection(
                "On air (resolved)",
                listOf(
                    "Position" to (onAir?.position?.let { "#$it" } ?: "—"),
                    "Song" to (l.np.title?.let { "${l.np.artist} – $it" } ?: "—"),
                    "Confirmed by NPO" to (onAir?.confirmed?.toString() ?: "—"),
                    "Pending (about to start)" to (onAir?.pending?.toString() ?: "—"),
                    "Expected" to "${time(onAir?.start)} → ${time(onAir?.end)}",
                    "Planned" to time(onAir?.position?.let { schedule?.planned(it) }),
                    "Anchor" to (anchor?.let { "#${it.position} started ${time(it.actualStart)}" } ?: "—"),
                    "Drift" to (if (anchor != null && anchorPlanned != null) seconds(anchor.actualStart - anchorPlanned) else "—"),
                    "Up next" to l.np.upNext.joinToString { "#${it.position}" }.ifEmpty { "—" },
                ),
            ),
            DebugSection(
                "NPO miniplayer (raw)",
                buildList {
                    add("Last request" to (l.fetch?.let { time(it.atMillis / 1000) + (it.error?.let { e -> " FAILED: $e" } ?: " ok") } ?: "none yet"))
                    if (l.plays.isEmpty()) add("Plays" to "—")
                    l.plays.forEachIndexed { i, p ->
                        val chart = p.chartPosition?.let { " · chart #$it (${p.chartSlug})" }.orEmpty()
                        val ours = resolver?.positionOf(p)?.let { " · ours #$it" }.orEmpty()
                        add("Play ${i + 1}" to "${time(p.start)} → ${time(p.end)}  ${p.artist} – ${p.title}$chart$ours")
                    }
                },
            ),
            DebugSection(
                "Stream",
                listOf(
                    "Playback" to l.playback.name,
                    "Audio started behind live" to (np.streamBehindMs.value?.let { "$it ms" } ?: "—"),
                    "Audio behind from stops" to "${np.audioDelay.value.ms} ms",
                    "Listener hears" to "${np.listenerDelayMs()} ms behind",
                    "Last ICY title" to (l.icy?.title ?: "—"),
                    "Heard at" to (l.icy?.let { time(it.atMillis / 1000) + if (it.boundary) " (song change)" else " (on connect)" } ?: "—"),
                    "Lyrics offset" to "${s.lyricsOffsetMs} ms",
                    "Visual radio behind" to (s.videoLatencyMs?.let { "$it ms" } ?: "—"),
                    "Lyrics video offset" to "${s.lyricsVideoOffsetMs} ms",
                ),
            ),
            DebugSection(
                "Favourite alerts",
                listOf(
                    "Enabled" to s.settings.notifyFavorites.toString(),
                    "Lead time" to "${s.settings.leadMinutes} min",
                    "Notifications allowed" to s.canPost.toString(),
                    "Exact alarms allowed" to s.canScheduleExact.toString(),
                    "Alerted up to" to time(s.notifiedUntil.takeIf { it > 0 }),
                    "Next favourite" to (s.nextAlert?.let { "#${it.position} ${it.title} at ${time(it.plannedTime)}" } ?: "—"),
                    "Its alert at" to time(s.nextAlert?.let { it.plannedTime - s.settings.leadMinutes * 60L }),
                ),
            ),
        )
    }

    private fun time(epochSeconds: Long?): String =
        epochSeconds?.let { Instant.ofEpochSecond(it).atZone(AMSTERDAM).format(FORMAT) } ?: "—"

    private fun seconds(value: Long): String {
        val sign = if (value < 0) "−" else "+"
        val a = kotlin.math.abs(value)
        return when {
            a >= 86_400 -> "$sign${a / 86_400} d ${a % 86_400 / 3_600} h"
            a >= 3_600 -> "$sign${a / 3_600} h ${a % 3_600 / 60} min"
            a >= 60 -> "$sign${a / 60} min ${a % 60} s"
            else -> "$sign$a s"
        }
    }

    private companion object {
        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM HH:mm:ss", Locale.ROOT)
    }
}
