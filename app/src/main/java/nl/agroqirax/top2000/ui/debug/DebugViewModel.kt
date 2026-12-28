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
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.data.db.AlertRow
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.live.FetchInfo
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.core.live.Programme
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DebugSection(val title: String, val rows: List<Pair<String, String>>)

/** Things read from the database and settings, refreshed every few seconds. */
private class Stored(
    val edition: EditionEntity?,
    val lastSync: Long,
    val leadMinutes: Int,
    val nextAlert: AlertRow?,
)

private class Live(
    val np: NowPlaying,
    val plays: List<Play>,
    val programmes: List<Programme>,
    val fetch: FetchInfo?,
)

/**
 * What the app thinks is on air and why, to copy into a bug report. Labels are English only, like
 * the report. All times are Amsterdam time.
 */
class DebugViewModel(private val container: AppContainer) : ViewModel() {
    private val np = container.nowPlaying

    private val stored = flow {
        while (true) {
            emit(load())
            delay(5_000)
        }
    }

    private val live = combine(np.state, np.plays, np.programmes, np.lastFetch) { state, plays, programmes, fetch ->
        Live(state, plays, programmes, fetch)
    }

    val sections: StateFlow<List<DebugSection>> = combine(live, stored, container.clock.ticks(1_000)) { l, s, _ -> build(l, s) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The same as on screen, as plain text to paste into a bug report. */
    fun asText(): String = sections.value.joinToString("\n\n") { section ->
        "## ${section.title}\n" + section.rows.joinToString("\n") { (k, v) -> "$k: $v" }
    }

    private suspend fun load(): Stored {
        val prefs = container.settings
        val edition = container.db.editions().latest()
        return Stored(
            edition = edition,
            lastSync = prefs.lastSync(),
            leadMinutes = prefs.settings.first().leadMinutes,
            nextAlert = edition?.let { container.db.favorites().upcomingAlerts(it.year, container.clock.now()).firstOrNull() },
        )
    }

    private fun build(l: Live, s: Stored): List<DebugSection> {
        val onAir = l.np.onAir
        return listOf(
            DebugSection(
                "On air",
                listOf(
                    "Time heard" to time(container.clock.heard()),
                    "Shown" to (l.np.title?.let { "${l.np.artist} – $it" + if (l.np.isProgramme) " (programme)" else "" } ?: "—"),
                    "Cover" to (l.np.coverUrl ?: "—"),
                    "Position" to (onAir?.position?.let { "#$it" } ?: "—"),
                    "Next" to (l.np.upNext.firstOrNull()?.let { "#${it.position}" } ?: "—"),
                    "Times" to "${time(onAir?.start)} → ${time(onAir?.end)}",
                    "Known from" to (onAir?.source?.name ?: "—"),
                ),
            ),
            DebugSection(
                "NPO's answer",
                buildList {
                    add("Last asked" to (l.fetch?.let { time(it.atMillis / 1000) + (it.error?.let { e -> " FAILED: $e" } ?: " ok") } ?: "not yet"))
                    l.programmes.forEach { p ->
                        add("Programme" to "${time(p.start)} → ${time(p.end)}  ${p.name}, ${p.presenters.joinToString().ifEmpty { "no presenter" }}, ${if (p.imageUrl != null) "with" else "no"} picture")
                    }
                    l.plays.forEach { p ->
                        add("Song" to "${time(p.start)} → ${time(p.end)}  ${p.artist} – ${p.title}" + p.chartPosition?.let { " (#$it)" }.orEmpty())
                    }
                },
            ),
            DebugSection(
                "List and alerts",
                listOf(
                    "Newest list" to (s.edition?.year?.toString() ?: "—"),
                    "Phase" to l.np.phase.name,
                    "Last checked" to time(s.lastSync.takeIf { it > 0 }),
                    "Next favourite" to (s.nextAlert?.let { "#${it.position} ${it.title} at ${time(it.plannedTime)}" } ?: "—"),
                    "Its alert" to time(s.nextAlert?.let { it.plannedTime - s.leadMinutes * 60L }),
                ),
            ),
        )
    }

    private fun time(epochSeconds: Long?): String =
        epochSeconds?.let { Instant.ofEpochSecond(it).atZone(AMSTERDAM).format(FORMAT) } ?: "—"

    private companion object {
        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM HH:mm:ss", Locale.ROOT)
    }
}
