package nl.agroqirax.top2000.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.core.schedule.Schedule
import nl.agroqirax.top2000.data.db.EditionEntity
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import java.time.Instant
import java.time.LocalDate

data class LiveState(
    val edition: EditionEntity? = null,
    val phase: Schedule.Phase = Schedule.Phase.UNSCHEDULED,
    val numberOne: TimelineRow? = null,
    /** Start of the next broadcast (Dec 25, 00:00) when no schedule is known yet. */
    val nextBroadcastStart: Long? = null,
)

class LiveViewModel(private val container: AppContainer) : ViewModel() {
    private val favorites = FavoritesRepository(container.db, container.clock)

    val state: StateFlow<LiveState> = combine(container.nowPlaying.liveEdition, container.clock.ticks(5_000)) { le, now ->
        val phase = le?.schedule?.phaseAt(now) ?: Schedule.Phase.UNSCHEDULED
        val date = Instant.ofEpochSecond(now).atZone(AMSTERDAM).toLocalDate()
        val nextStartYear = if (phase == Schedule.Phase.BEFORE || phase == Schedule.Phase.LIVE) null else {
            if (date.isBefore(LocalDate.of(date.year, 12, 25))) date.year else date.year + 1
        }
        LiveState(
            edition = le?.edition,
            phase = phase,
            numberOne = le?.byPosition?.get(1),
            nextBroadcastStart = nextStartYear?.let { LocalDate.of(it, 12, 25).atStartOfDay(AMSTERDAM).toEpochSecond() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveState())

    fun toggleFavorite(row: TimelineRow) {
        viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
    }
}
