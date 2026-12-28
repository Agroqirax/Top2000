package nl.agroqirax.top2000.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.core.live.LiveDelay
import nl.agroqirax.top2000.core.lyrics.Lyrics
import nl.agroqirax.top2000.core.text.TextNormalizer
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.lyrics.LyricsQuery
import nl.agroqirax.top2000.data.lyrics.LyricsResult

/** How the lyrics position is known. */
enum class LyricsSync {
    /** From the song's start as NPO lists it, as the listener hears it, plus the learned offset. */
    NPO,

    /** The listener tapped the line being sung. */
    TAPPED,

    /** No start known (NPO doesn't list the song): lyrics are shown without following along. */
    NONE,
}

data class LyricsUiState(
    val artist: String? = null,
    val title: String? = null,
    val loading: Boolean = false,
    val lyrics: Lyrics? = null,
    val failed: Boolean = false,
    /**
     * The audio stream or the visual radio is on. If not, the listener may hear the broadcast
     * elsewhere (a TV, a radio): that has a timing of its own.
     */
    val streaming: Boolean = false,
    val sync: LyricsSync = LyricsSync.NONE,
    /** Wall-clock millis at which the song's lyrics time is 0 (before [offsetMs]). */
    val anchorMillis: Long? = null,
    /** The learned offset for [LyricsSync.NPO] (0 for a tap, which is exact). */
    val offsetMs: Long = 0,
    /** The song's length as NPO lists it, when known. */
    val durationMs: Long? = null,
) {
    /** Lyrics time in ms at wall-clock [nowMillis], or null when not following along. */
    fun positionAt(nowMillis: Long): Long? {
        val anchor = anchorMillis ?: return null
        return nowMillis - anchor + offsetMs
    }
}

private data class SongRef(val artist: String, val title: String, val durationS: Double?) {
    val key = TextNormalizer.nameKey(artist, title)
}

/** The offset in use, which depends on whether the app itself plays (see [LyricsUiState.streaming]). */
private data class Timing(val streaming: Boolean, val offsetMs: Long)

/** A tap-to-sync anchor for one song: wall-clock millis at which its lyrics time is 0. */
private data class Tap(val songKey: String, val anchorMillis: Long)

/**
 * The lyrics of the song on air, following along with the broadcast as the listener hears it
 * ([LiveDelay]). That's one clock for the audio, the visual radio and neither, so the lyrics carry
 * on through a pause or a switch, like the song does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModel(private val container: AppContainer) : ViewModel() {
    private val settings = container.settings
    private val np = container.nowPlaying

    /** Set when NPO gives no start and the listener tapped a line. */
    private val tapped = MutableStateFlow<Tap?>(null)

    // Re-looked-up once the play's length is known: it decides between radio edit and album version.
    private val song = np.state.map(::songOf)
        .distinctUntilChanged { a, b -> a?.key == b?.key && a?.durationS == b?.durationS }

    private val lyrics = song.flatMapLatest { ref ->
        flow<Pair<SongRef?, LyricsResult?>> {
            if (ref == null) {
                emit(null to null)
                return@flow
            }
            emit(ref to null)
            emit(ref to container.lyrics.lyrics(LyricsQuery(ref.artist, ref.title, ref.durationS)))
        }
    }

    /** The song's start as NPO lists it (epoch ms, NPO's clock), with its title. */
    private val playStart = np.state.map { it.onAir?.play?.let { play -> play.title to play.start * 1000 } }.distinctUntilChanged()

    // Elsewhere starts from the streams' offset, until one is learned there.
    private val timing = combine(np.playback, np.videoPlaying, settings.lyricsOffset, settings.lyricsOffsetElsewhere) { audio, video, streamed, elsewhere ->
        val streaming = audio != PlaybackStatus.STOPPED || video
        Timing(streaming, if (streaming) streamed else elsewhere ?: streamed)
    }.distinctUntilChanged()

    val state: StateFlow<LyricsUiState> = combine(lyrics, playStart, timing, tapped) { (ref, result), start, timing, tap ->
        val npoAnchor = start
            ?.takeIf { (title, _) -> ref != null && TextNormalizer.title(title) == TextNormalizer.title(ref.title) }
            ?.let { (_, startMillis) -> startMillis + LiveDelay.LISTENER_MS }
        val tapAnchor = tap?.takeIf { it.songKey == ref?.key }?.anchorMillis
        val sync = when {
            npoAnchor != null -> LyricsSync.NPO
            tapAnchor != null -> LyricsSync.TAPPED
            else -> LyricsSync.NONE
        }
        LyricsUiState(
            artist = ref?.artist,
            title = ref?.title,
            loading = ref != null && result == null,
            lyrics = (result as? LyricsResult.Found)?.lyrics,
            failed = result == LyricsResult.Failed,
            streaming = timing.streaming,
            sync = sync,
            anchorMillis = npoAnchor ?: tapAnchor,
            offsetMs = if (sync == LyricsSync.NPO) timing.offsetMs else 0,
            durationMs = ref?.durationS?.let { (it * 1000).toLong() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState())

    /**
     * "This line is being sung now". With NPO's start this teaches the offset between that start
     * and the song (kept for next songs); without one it anchors just this song. Also while the app
     * plays nothing: then it's heard elsewhere, and the offset is kept apart from the streams'.
     */
    fun syncTo(lineStartMs: Long, nowMillis: Long = System.currentTimeMillis()) {
        val s = state.value
        val title = s.title ?: return
        if (s.sync == LyricsSync.NPO) {
            val learned = lineStartMs - (nowMillis - s.anchorMillis!!) + TAP_REACTION_MS
            viewModelScope.launch { setOffset(s.streaming, learned) }
        } else {
            tapped.value = Tap(TextNormalizer.nameKey(s.artist.orEmpty(), title), nowMillis - lineStartMs - TAP_REACTION_MS)
        }
    }

    private val nudging = Mutex()

    /**
     * Shows the lyrics [deltaMs] further on (sooner; back when negative): for a remote, which
     * can't tap the line being sung. With NPO's start it changes the learned offset.
     */
    fun nudge(deltaMs: Long) = viewModelScope.launch {
        nudging.withLock {
            when (state.value.sync) {
                // Read from the setting itself: presses in a row come quicker than the state.
                LyricsSync.NPO -> setOffset(state.value.streaming, timing.first().offsetMs + deltaMs)
                LyricsSync.TAPPED -> tapped.update { it?.copy(anchorMillis = it.anchorMillis - deltaMs) }
                LyricsSync.NONE -> Unit
            }
        }
    }

    private suspend fun setOffset(streaming: Boolean, value: Long) {
        if (streaming) settings.setLyricsOffset(value) else settings.setLyricsOffsetElsewhere(value)
    }

    /** Forgets the learned offset. */
    fun resetOffset() = viewModelScope.launch {
        if (state.value.sync == LyricsSync.NPO) setOffset(state.value.streaming, 0)
    }

    private fun songOf(np: NowPlaying): SongRef? {
        if (!np.hasSong) return null // the programme between songs
        val title = np.title ?: return null
        val artist = np.artist ?: return null
        // The play's length picks the right version (radio edit, album, live).
        val play = np.onAir?.play?.takeIf { TextNormalizer.title(it.title) == TextNormalizer.title(title) }
        val duration = play?.end?.let { end -> (end - play.start).takeIf { it in 30..1800 }?.toDouble() }
        return SongRef(artist, title, duration)
    }

    private companion object {
        /** People tap a little after hearing the line start. */
        const val TAP_REACTION_MS = 250L
    }
}
