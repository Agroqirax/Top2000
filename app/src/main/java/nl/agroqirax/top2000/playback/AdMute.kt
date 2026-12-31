package nl.agroqirax.top2000.playback

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.ads.AdBreaks
import nl.agroqirax.top2000.core.ads.AudioSegments
import nl.agroqirax.top2000.core.ads.Downsampler
import nl.agroqirax.top2000.core.ads.Jingle
import nl.agroqirax.top2000.core.ads.JingleFinder
import nl.agroqirax.top2000.core.ads.Muted
import nl.agroqirax.top2000.core.live.LiveDelay
import nl.agroqirax.top2000.core.live.Play
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Mutes the ads around the hour (see [AdBreaks]), if the listener wants that.
 *
 * NPO's stream doesn't say where the ads are, but they start and end with a jingle. The players
 * download the sound about 16 s before it's heard ([LiveDelay]): around the hour, [listenTo] looks
 * for the jingles in those same downloads, so it asks NPO for nothing extra and knows of the ads
 * before they're heard. [PlayerVolume] then turns the sound down in time.
 */
class AdMute(settings: SettingsRepository, scope: CoroutineScope, private val plays: StateFlow<List<Play>>) {
    @Volatile
    private var ads = false

    @Volatile
    private var news = false

    private val _muted = MutableStateFlow<Muted?>(null)

    /** What the player that's heard is silent for now, to show that it isn't broken. */
    val muted: StateFlow<Muted?> = _muted.asStateFlow()
    private var mutedBy: PlayerVolume? = null

    /** [by] is silent for [what], or no longer. While one player takes over from another, the last one to say so counts. */
    internal fun report(by: PlayerVolume, what: Muted?) {
        if (what == null && mutedBy !== by) return
        mutedBy = by.takeIf { what != null }
        _muted.value = what
    }

    /** Found by any player, so one that takes over during the ads knows of them too. */
    private var jingles = emptyList<Jingle>()

    /** Finding them takes a moment of work per segment: one at a time, out of the players' way. */
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { work ->
        Thread(work, "jingles").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    init {
        scope.launch {
            settings.settings.collect {
                ads = it.muteAds
                news = it.muteNews
            }
        }
    }

    /** What to be silent for in what's heard at [at], epoch ms on NPO's clock; null for nothing. */
    fun mutedAt(at: Long): Muted? {
        if (!mayBeAds(at)) return null
        val found = synchronized(this) { jingles }
        return if (found.isEmpty()) null else AdBreaks.mutedAt(at, found, plays.value.map { it.start * 1000 }, news)
    }

    fun mayBeAds(at: Long): Boolean = ads && AdBreaks.near(at)

    private fun add(jingle: Jingle) = synchronized(this) {
        // Found again in the next segment, or in the other stream.
        jingles = jingles.filter { jingle.at - it.at < KEEP_MS && !(it.kind == jingle.kind && abs(it.at - jingle.at) < SAME_MS) } + jingle
    }

    /** [upstream] for one player of NPO's HLS, with an ear on the audio it downloads. [lateMs] as for [LiveJoin]. */
    @OptIn(UnstableApi::class)
    fun listenTo(upstream: DataSource.Factory, lateMs: Long = 0): DataSource.Factory {
        val listener = Listener(lateMs)
        return DataSource.Factory { ListeningDataSource(upstream.createDataSource(), listener) }
    }

    /** Follows one stream: the segments' times from its playlist, and the jingles in the segments. */
    private inner class Listener(private val lateMs: Long) {
        private val finder = JingleFinder()

        @Volatile
        private var starts = emptyMap<String, Long>()

        fun wants(uri: Uri): Boolean {
            if (!ads) return false
            val name = uri.lastPathSegment ?: return false
            // The playlist a little early: a segment's time comes from the one before it.
            if (name.endsWith(".m3u8")) return System.currentTimeMillis().let { AdBreaks.near(it - MARGIN_MS) || AdBreaks.near(it + MARGIN_MS) }
            return AudioSegments.isAudio(name) && starts[name]?.let { AdBreaks.near(it) } == true
        }

        fun loaded(uri: Uri, data: ByteArray) {
            val name = uri.lastPathSegment ?: return
            if (name.endsWith(".m3u8")) {
                // On the player's loading thread: the segments in it are asked for right after.
                AudioSegments.starts(data.decodeToString()).takeIf { it.isNotEmpty() }?.let { found ->
                    starts = found.mapValues { it.value + LiveDelay.STAMPS_BEHIND_NPO_MS - lateMs }
                }
                return
            }
            val at = starts[name] ?: return
            worker.execute {
                try {
                    val sound = decode(data) ?: return@execute
                    for (jingle in finder.next(sound, at)) {
                        Log.i(TAG, "${jingle.kind} at ${jingle.at}")
                        add(jingle)
                    }
                } catch (e: Exception) {
                    // Not worth disturbing the radio for: the ads are heard, then.
                    Log.w(TAG, "Listening for the jingles failed", e)
                }
            }
        }
    }

    /** Passes everything on, and gives the listener a copy of what it wants once it's complete. */
    @OptIn(UnstableApi::class)
    private class ListeningDataSource(private val upstream: DataSource, private val listener: Listener) : DataSource {
        private var uri: Uri? = null
        private var copy: ByteArrayOutputStream? = null

        override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

        override fun open(dataSpec: DataSpec): Long {
            copy = null
            uri = dataSpec.uri
            val length = upstream.open(dataSpec)
            // The rest of a segment, after an interruption, can't be decoded by itself.
            if (dataSpec.position == 0L && listener.wants(dataSpec.uri)) copy = ByteArrayOutputStream()
            return length
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val n = upstream.read(buffer, offset, length)
            if (n > 0) {
                copy?.write(buffer, offset, n)
            } else if (n == C.RESULT_END_OF_INPUT) {
                val data = copy?.toByteArray()
                copy = null
                if (data != null) uri?.let { listener.loaded(it, data) }
            }
            return n
        }

        override fun getUri(): Uri? = upstream.uri

        override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

        override fun close() {
            copy = null
            upstream.close()
        }
    }

    private companion object {
        const val TAG = "AdMute"
        const val KEEP_MS = 60 * 60_000L
        const val SAME_MS = 3_000L
        const val MARGIN_MS = 60_000L
        const val TIMEOUT_US = 10_000L

        /** An AAC segment as mono sound for [JingleFinder]; null when it's not something we can use. */
        fun decode(segment: ByteArray): FloatArray? {
            val from = AudioSegments.audioStart(segment)
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(object : MediaDataSource() {
                    override fun getSize(): Long = (segment.size - from).toLong()
                    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                        if (position >= getSize()) return -1
                        val n = minOf(size.toLong(), getSize() - position).toInt()
                        segment.copyInto(buffer, offset, from + position.toInt(), from + position.toInt() + n)
                        return n
                    }

                    override fun close() = Unit
                })
                if (extractor.trackCount == 0) return null
                extractor.selectTrack(0)
                val format = extractor.getTrackFormat(0)
                codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
                codec.configure(format, null, null, 0)
                codec.start()
                val pcm = ByteArrayOutputStream()
                val info = MediaCodec.BufferInfo()
                var fed = false
                var idle = 0
                while (idle < MAX_IDLE) {
                    if (!fed) {
                        val input = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (input >= 0) {
                            val n = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                            fed = n < 0
                            codec.queueInputBuffer(input, 0, maxOf(n, 0), maxOf(extractor.sampleTime, 0), if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                            extractor.advance()
                        }
                    }
                    val output = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (output < 0) {
                        idle++
                        continue
                    }
                    idle = 0
                    val bytes = ByteArray(info.size)
                    codec.getOutputBuffer(output)!!.apply { position(info.offset) }.get(bytes)
                    pcm.write(bytes)
                    codec.releaseOutputBuffer(output, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                val decoded = codec.outputFormat
                val samples = java.nio.ByteBuffer.wrap(pcm.toByteArray()).order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                return Downsampler.toMono8k(
                    ShortArray(samples.remaining()).also(samples::get),
                    decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                    decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                )
            } finally {
                codec?.release()
                extractor.release()
            }
        }

        /** Two seconds without anything from the decoder: it's stuck. */
        const val MAX_IDLE = 200
    }
}

/** "Ads muted", for where the player shows it. */
@get:StringRes
val Muted.label: Int
    get() = when (this) {
        Muted.ADS -> R.string.player_ads_muted
        Muted.NEWS -> R.string.player_news_muted
    }

/**
 * The volume of one of the app's radio players: off while another one is heard ([on]), and faded
 * out for the ads (see [AdMute]). Lives as long as [player] does; [scope] must be on its thread.
 * [lateMs] as for [LiveJoin].
 */
@OptIn(UnstableApi::class)
class PlayerVolume(
    private val player: ExoPlayer,
    scope: CoroutineScope,
    private val adMute: AdMute,
    private val lateMs: Long = 0,
) {
    /** Whether this player has the sound. */
    var on: Boolean = false
        set(value) {
            field = value
            // Straight to where it should be: taking over during the ads, it starts silent.
            update(fade = false)
        }

    /** 1 is normal, 0 silent for the ads. */
    private var level = 1f

    init {
        update(fade = false)
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                // Before it's heard, and as it starts: nothing to fade then.
                if (!player.isPlaying || events.contains(Player.EVENT_IS_PLAYING_CHANGED)) update(fade = false)
            }
        })
        scope.launch {
            try {
                while (!player.isReleased) delay(update(fade = on && player.isPlaying))
            } finally {
                adMute.report(this@PlayerVolume, null)
            }
        }
    }

    /** Sets the volume for what plays now, a step at a time with [fade]; returns after how long to do so again. */
    private fun update(fade: Boolean): Long {
        if (player.isReleased) return IDLE_MS
        val heard = heardAt()
        val muted = heard?.let(adMute::mutedAt)
        val target = if (muted != null) 0f else 1f
        level = if (fade) target.coerceIn(level - FADE_STEP, level + FADE_STEP) else target
        val volume = if (on) level else 0f
        if (player.volume != volume) player.volume = volume
        adMute.report(this, muted.takeIf { on && player.isPlaying })
        return if (level != target || heard != null && adMute.mayBeAds(heard)) STEP_MS else IDLE_MS
    }

    /** The moment of the broadcast that's playing, epoch ms on NPO's clock. */
    private fun heardAt(): Long? {
        val offset = player.currentLiveOffset.takeIf { it != C.TIME_UNSET } ?: return null
        return System.currentTimeMillis() - offset + LiveDelay.STAMPS_BEHIND_NPO_MS - lateMs
    }

    private companion object {
        const val STEP_MS = 50L

        /** In two seconds from normal to silent. */
        const val FADE_STEP = STEP_MS / 2_000f
        const val IDLE_MS = 1_000L
    }
}
