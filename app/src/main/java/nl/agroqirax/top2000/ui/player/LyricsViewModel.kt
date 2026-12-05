package nl.agroqirax.top2000.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.live.IcyTitle
import nl.agroqirax.top2000.core.lyrics.Lyrics
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.lyrics.LyricsQuery
import nl.agroqirax.top2000.data.lyrics.LyricsResult

/** How the lyrics position is known. */
enum class LyricsSync {
    /** From the moment the stream's title changed: exact, plus the learned offset. */
    STREAM,

    /** The listener tapped the line being sung. */
    TAPPED,

    /** Not playing, or joined mid-song: lyrics are shown without following along. */
    NONE,
}

data class LyricsUiState(
    val artist: String? = null,
    val title: String? = null,
    val loading: Boolean = false,
    val lyrics: Lyrics? = null,
    val failed: Boolean = false,
    val playing: Boolean = false,
    val sync: LyricsSync = LyricsSync.NONE,
    /** Wall-clock millis at which the song's lyrics time is 0 (before [offsetMs]). */
    val anchorMillis: Long? = null,
    val offsetMs: Long = 0,
) {
    /** Lyrics time in ms at wall-clock [nowMillis], or null when not following along. */
    fun positionAt(nowMillis: Long): Long? {
        val anchor = anchorMillis ?: return null
        return nowMillis - anchor + if (sync == LyricsSync.STREAM) offsetMs else 0
    }
}

private data class SongRef(val artist: String, val title: String, val durationS: Double?, val trackId: String?) {
    val key = TextNormalizer.nameKey(artist, title)
}

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModel(private val container: AppContainer) : ViewModel() {
    private val settings = container.settings

    /** A tap-to-sync anchor for one song (when the stream gave none). */
    private val tapped = MutableStateFlow<Pair<String, Long>?>(null)

    // Re-looked-up once the play's length is known: it decides between radio edit and album version.
    private val song = container.nowPlaying.state.map(::songOf)
        .distinctUntilChanged { a, b -> a?.key == b?.key && a?.durationS == b?.durationS }

    private val lyrics = song.flatMapLatest { ref ->
        flow<Pair<SongRef?, LyricsResult?>> {
            if (ref == null) {
                emit(null to null)
                return@flow
            }
            emit(ref to null)
            val youtubeId = ref.trackId?.let { container.db.tracks().details(it)?.youtubeId }
            emit(ref to container.lyrics.lyrics(LyricsQuery(ref.artist, ref.title, ref.durationS, youtubeId)))
        }
    }

    val state: StateFlow<LyricsUiState> = combine(
        lyrics,
        container.nowPlaying.icy,
        container.nowPlaying.playback,
        settings.lyricsOffset,
        tapped,
    ) { (ref, result), icy, playback, offset, tap ->
        val playing = playback == PlaybackStatus.PLAYING
        val streamAnchor = icy?.takeIf { playing && it.boundary && ref != null && IcyTitle.matches(it.title, ref.title) }?.atMillis
        val tapAnchor = tap?.takeIf { playing && it.first == ref?.key }?.second
        LyricsUiState(
            artist = ref?.artist,
            title = ref?.title,
            loading = ref != null && result == null,
            lyrics = (result as? LyricsResult.Found)?.lyrics,
            failed = result == LyricsResult.Failed,
            playing = playing,
            sync = when {
                streamAnchor != null -> LyricsSync.STREAM
                tapAnchor != null -> LyricsSync.TAPPED
                else -> LyricsSync.NONE
            },
            anchorMillis = streamAnchor ?: tapAnchor,
            offsetMs = offset,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState())

    /**
     * "This line is being sung now". With a stream anchor this teaches the offset between NPO's
     * title change and the song (kept for next songs); without one it anchors just this song.
     */
    fun syncTo(lineStartMs: Long, nowMillis: Long = System.currentTimeMillis()) {
        val s = state.value
        val title = s.title ?: return
        when (s.sync) {
            LyricsSync.STREAM -> viewModelScope.launch {
                settings.setLyricsOffset(lineStartMs - (nowMillis - s.anchorMillis!!) + TAP_REACTION_MS)
            }
            else -> tapped.value = TextNormalizer.nameKey(s.artist.orEmpty(), title) to (nowMillis - lineStartMs - TAP_REACTION_MS)
        }
    }

    fun resetOffset() = viewModelScope.launch { settings.setLyricsOffset(0) }

    private fun songOf(np: NowPlaying): SongRef? {
        val title = np.title ?: return null
        val artist = np.artist ?: return null
        // The play's length picks the right version (radio edit, album, live).
        val play = np.onAir?.play?.takeIf { TextNormalizer.title(it.title) == TextNormalizer.title(title) }
        val duration = play?.end?.let { end -> (end - play.start).takeIf { it in 30..1800 }?.toDouble() }
        return SongRef(artist, title, duration, np.trackId)
    }

    private companion object {
        /** People tap a little after hearing the line start. */
        const val TAP_REACTION_MS = 250L
    }
}
