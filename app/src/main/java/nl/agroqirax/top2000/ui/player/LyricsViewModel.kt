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
import nl.agroqirax.top2000.data.live.AudioDelay
import nl.agroqirax.top2000.data.live.IcyEvent
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.lyrics.LyricsQuery
import nl.agroqirax.top2000.data.lyrics.LyricsResult

/** How the lyrics position is known. */
enum class LyricsSync {
    /** Audio stream: from the moment the stream's title changed, exact, plus the learned offset. */
    STREAM,

    /** Visual radio: from the song's start as NPO lists it and how far the picture is behind, plus the learned offset. */
    VIDEO,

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
    /** The audio stream or the visual radio is playing. */
    val playing: Boolean = false,
    val sync: LyricsSync = LyricsSync.NONE,
    /** Wall-clock millis at which the song's lyrics time is 0 (before [offsetMs]). */
    val anchorMillis: Long? = null,
    /** The learned offset for [sync] (0 for a tap, which is exact). */
    val offsetMs: Long = 0,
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

/**
 * A tap-to-sync anchor for one song, heard on the audio stream or the visual radio. It moves with
 * what plays: with the audio's [AudioDelay] (and is void after a reconnect), or with the video's
 * latency.
 */
private sealed interface Tap {
    val songKey: String
    val anchorMillis: Long

    data class Audio(override val songKey: String, override val anchorMillis: Long, val delay: AudioDelay) : Tap

    data class Video(override val songKey: String, override val anchorMillis: Long, val latency: Long) : Tap
}

/** What's playing, and what can tell where in the song it is. */
private data class Clock(
    val audio: Boolean,
    val icy: IcyEvent?,
    /** See [nl.agroqirax.top2000.data.live.NowPlayingRepository.audioDelay]. */
    val audioDelay: AudioDelay,
    /** See [nl.agroqirax.top2000.data.live.NowPlayingRepository.videoLatency]. */
    val videoLatency: Long?,
    /** The song's start as NPO lists it (wall-clock millis), with its title. */
    val playStart: Pair<String, Long>?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModel(private val container: AppContainer) : ViewModel() {
    private val settings = container.settings
    private val np = container.nowPlaying

    /** Set when the stream gives no anchor (joined mid-song) and the listener tapped a line. */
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

    private val clock = combine(
        np.playback,
        np.icy,
        np.audioDelay,
        np.videoLatency,
        np.state.map { it.onAir?.play?.let { play -> play.title to play.start * 1000 } }.distinctUntilChanged(),
    ) { playback, icy, delay, latency, start -> Clock(playback == PlaybackStatus.PLAYING, icy, delay, latency, start) }

    private val offsets = combine(settings.lyricsOffset, settings.lyricsVideoOffset) { audio, video -> audio to video }

    val state: StateFlow<LyricsUiState> = combine(lyrics, clock, offsets, tapped) { (ref, result), clock, (audioOffset, videoOffset), tap ->
        // The visual radio takes the audio focus, so the audio stream pauses while it plays.
        val video = clock.videoLatency != null
        val playing = clock.audio || video
        val streamAnchor = clock.icy
            ?.takeIf { clock.audio && it.boundary && ref != null && IcyTitle.matches(it.title, ref.title) }
            ?.heardAt(clock.audioDelay)
        val videoAnchor = clock.playStart
            ?.takeIf { (title, _) -> video && ref != null && TextNormalizer.title(title) == TextNormalizer.title(ref.title) }
            ?.let { (_, start) -> start + clock.videoLatency!! }
        val tapAnchor = tap?.takeIf { playing && it.songKey == ref?.key }?.let { t ->
            when {
                t is Tap.Video && video -> t.anchorMillis + clock.videoLatency!! - t.latency
                t is Tap.Audio && !video -> clock.audioDelay.shift(t.anchorMillis, t.delay)
                else -> null
            }
        }
        val sync = when {
            streamAnchor != null -> LyricsSync.STREAM
            videoAnchor != null -> LyricsSync.VIDEO
            tapAnchor != null -> LyricsSync.TAPPED
            else -> LyricsSync.NONE
        }
        LyricsUiState(
            artist = ref?.artist,
            title = ref?.title,
            loading = ref != null && result == null,
            lyrics = (result as? LyricsResult.Found)?.lyrics,
            failed = result == LyricsResult.Failed,
            playing = playing,
            sync = sync,
            anchorMillis = streamAnchor ?: videoAnchor ?: tapAnchor,
            offsetMs = when (sync) {
                LyricsSync.STREAM -> audioOffset
                LyricsSync.VIDEO -> videoOffset
                else -> 0
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState())

    /**
     * "This line is being sung now". With a stream or video anchor this teaches the offset
     * between that anchor and the song (kept for next songs); without one it anchors just this song.
     */
    fun syncTo(lineStartMs: Long, nowMillis: Long = System.currentTimeMillis()) {
        val s = state.value
        val title = s.title ?: return
        if (!s.playing) return
        fun learned() = lineStartMs - (nowMillis - s.anchorMillis!!) + TAP_REACTION_MS
        when (s.sync) {
            LyricsSync.STREAM -> viewModelScope.launch { settings.setLyricsOffset(learned()) }
            LyricsSync.VIDEO -> viewModelScope.launch { settings.setLyricsVideoOffset(learned()) }
            else -> {
                val key = TextNormalizer.nameKey(s.artist.orEmpty(), title)
                val anchor = nowMillis - lineStartMs - TAP_REACTION_MS
                tapped.value = np.videoLatency.value
                    ?.let { Tap.Video(key, anchor, it) }
                    ?: Tap.Audio(key, anchor, np.audioDelay.value)
            }
        }
    }

    /** Forgets the learned offset in use. */
    fun resetOffset() = viewModelScope.launch {
        when (state.value.sync) {
            LyricsSync.STREAM -> settings.setLyricsOffset(0)
            LyricsSync.VIDEO -> settings.setLyricsVideoOffset(0)
            else -> Unit
        }
    }

    private fun songOf(np: NowPlaying): SongRef? {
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
