package nl.agroqirax.top2000.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.ads.Muted
import nl.agroqirax.top2000.data.db.TimelineRow
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.repo.FavoritesRepository

data class PlayerState(
    val nowPlaying: NowPlaying = NowPlaying(),
    val playback: PlaybackStatus = PlaybackStatus.STOPPED,
    val isFavorite: Boolean = false,
    /** What the sound is off for, while it plays. */
    val muted: Muted? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(private val container: AppContainer) : ViewModel() {
    private val favorites = FavoritesRepository(container.db, container.clock)
    private val now = container.nowPlaying.state

    val state: StateFlow<PlayerState> = combine(
        now,
        container.nowPlaying.playback,
        now.flatMapLatest { np -> np.trackId?.let(favorites::observeIsFavorite) ?: flowOf(false) },
        container.adMute.muted,
    ) { np, pb, fav, muted -> PlayerState(np, pb, fav, muted) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerState())

    fun toggle() = container.player.toggle()

    fun play() = container.player.play()

    fun toggleFavorite() {
        val id = state.value.nowPlaying.trackId ?: return
        viewModelScope.launch { favorites.toggle(id, state.value.isFavorite) }
    }

    fun toggleFavorite(row: TimelineRow) {
        viewModelScope.launch { favorites.toggle(row.trackId, row.isFavorite) }
    }

    /** The app's time (time travel included) in epoch milliseconds. */
    fun now(): Long = container.clock.nowMillis()
}
