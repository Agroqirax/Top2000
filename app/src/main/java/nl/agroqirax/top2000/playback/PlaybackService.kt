package nl.agroqirax.top2000.playback

import androidx.media3.session.DefaultMediaNotificationProvider
import android.app.PendingIntent
import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import nl.agroqirax.top2000.data.repo.FavoritesRepository
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.AppContainer
import nl.agroqirax.top2000.MainActivity
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.npo.CoverUrls
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.data.prefs.StreamQuality
import java.io.IOException

/**
 * Plays NPO Radio 2's live audio: NPO's own HLS stream, from the same encoder as the visual radio,
 * [nl.agroqirax.top2000.core.live.LiveDelay.PLAYER_MS] behind its timestamps (see [LiveJoin]). The
 * media session's metadata follows [NowPlaying], so the notification, lock screen and Bluetooth
 * show the Top 2000 position, song and cover.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var container: AppContainer
    private lateinit var exo: ExoPlayer
    private lateinit var radio: LiveRadioPlayer
    private lateinit var join: LiveJoin
    private var session: MediaSession? = null
    private var quality = StreamQuality.NORMAL
    private var retryJob: Job? = null
    private var retries = 0
    private lateinit var favorites: FavoritesRepository

    /** The song on air and whether it's a favourite; null when no known song plays. */
    private var favorite: Pair<String, Boolean>? = null

    override fun onCreate() {
        super.onCreate()
        container = applicationContext.container
        favorites = FavoritesRepository(container.db, container.clock)
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(AppContainer.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        // The station's URI stands for NPO's stream URL of the moment, fetched as the player loads it.
        val streams = ResolvingDataSource.Factory(http, ::resolveStation)
        exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(streams))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exo.addListener(listener)
        exo.setMediaItem(stationItem(quality, MediaMetadata.EMPTY))
        // The status-bar icon (also shown by the lock screen and At a Glance): a radio rather than
        // Media3's default play-in-a-circle.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_radio) },
        )

        join = LiveJoin(exo)
        radio = LiveRadioPlayer(exo, join, container.clock::heardMillis)
        session = MediaSession.Builder(this, radio)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 0, MainActivity.playerIntent(this),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .setBitmapLoader(CoilBitmapLoader(this, lifecycleScope))
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                    .setAvailableSessionCommands(
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                            .add(CMD_FAVORITE)
                            .build(),
                    )
                    .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    when (customCommand.customAction) {
                        CMD_FAVORITE.customAction -> {
                            val (trackId, isFavorite) = favorite
                                ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                            lifecycleScope.launch { favorites.setFavorite(trackId, !isFavorite) }
                        }
                        else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    isForPlayback: Boolean,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(listOf(stationItem(quality, exo.mediaMetadata)), 0, C.TIME_UNSET),
                )
            })
            .setCustomLayout(mediaButtons(null))
            .build()

        lifecycleScope.launch {
            // The heart follows the song on air (and changes made in the app); there's none
            // while no known song plays.
            container.nowPlaying.state.map { it.trackId }.distinctUntilChanged()
                .flatMapLatest { id ->
                    if (id == null) flowOf(null) else favorites.observeIsFavorite(id).map { id to it }
                }
                .distinctUntilChanged()
                .collect { fav ->
                    favorite = fav
                    session?.setCustomLayout(mediaButtons(fav?.second))
                }
        }
        lifecycleScope.launch {
            container.settings.settings.map { it.streamQuality }.distinctUntilChanged().collect { q ->
                if (q == quality) return@collect
                quality = q
                val wasPlaying = exo.playWhenReady
                // Through idle, so it counts as a new connection: the new one comes in at another
                // point in the broadcast (each keeps its own few seconds of the connect burst).
                exo.stop()
                exo.setMediaItem(stationItem(q, exo.currentMediaItem?.mediaMetadata ?: MediaMetadata.EMPTY))
                if (wasPlaying) exo.prepare()
            }
        }
        lifecycleScope.launch {
            // For the debug screen: where the audio really is.
            container.nowPlaying.playback.collectLatest { status ->
                if (status != PlaybackStatus.PLAYING) return@collectLatest
                while (isActive) {
                    exo.currentLiveOffset.takeIf { it != C.TIME_UNSET }?.let { container.nowPlaying.playerOffsetMs.value = it }
                    delay(5_000)
                }
            }
        }
        lifecycleScope.launch {
            container.nowPlaying.state.map { now -> songTimes(now).let { it to metadataFor(now, it) } }
                .distinctUntilChanged()
                .collect { (song, metadata) ->
                    // The song first: the metadata update below reads the duration from the player.
                    radio.song = song
                    val item = exo.currentMediaItem ?: return@collect
                    exo.replaceMediaItem(0, item.buildUpon().setMediaMetadata(metadata).build())
                }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        container.nowPlaying.playback.value = PlaybackStatus.STOPPED
        container.nowPlaying.playerOffsetMs.value = null
        session?.release()
        session = null
        exo.release()
        super.onDestroy()
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            // A live stream doesn't end: the server closed the connection (a restart, say).
            if (playbackState == Player.STATE_ENDED && exo.playWhenReady) retry()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            container.nowPlaying.playback.value = when {
                player.isPlaying -> PlaybackStatus.PLAYING
                player.playWhenReady && player.playbackState == Player.STATE_BUFFERING -> PlaybackStatus.BUFFERING
                else -> PlaybackStatus.STOPPED
            }
            if (!player.isPlaying && !player.playWhenReady) container.nowPlaying.playerOffsetMs.value = null
            if (player.isPlaying) retries = 0
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Playback error (retry $retries)", error)
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                // Paused for hours: NPO no longer has that part. Joins live again (see LiveJoin).
                exo.prepare()
                return
            }
            // Refused (401/403/410): NPO's URL has expired, so fetch a new one.
            val refused = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode in 400..499
            retry(newUrl = refused)
        }
    }

    /** Network blips are common on mobile: reconnect a few times with a growing delay. */
    private fun retry(newUrl: Boolean = false) {
        if (retries >= MAX_RETRIES) return
        retryJob?.cancel()
        retryJob = lifecycleScope.launch {
            if (newUrl) container.liveStreams.invalidate()
            delay(2_000L shl retries++)
            if (exo.playWhenReady) {
                exo.stop()
                exo.prepare()
            }
        }
    }

    /**
     * The button beside play/pause: a heart for the song on air. [isFavorite] is null when there's
     * no known song, and then there's no button.
     *
     * A custom layout rather than media button preferences: for those, Media3 reserves every skip
     * slot without a button, and Android 17 draws a reserved slot as empty space beside the
     * progress bar. Without reservations Android puts the heart in the (empty) skip-back slot,
     * left of the bar, and the bar takes the rest of the row.
     */
    private fun mediaButtons(isFavorite: Boolean?): List<CommandButton> = listOfNotNull(
        isFavorite?.let { fav ->
            CommandButton.Builder(if (fav) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setCustomIconResId(if (fav) R.drawable.ic_favorite_filled else R.drawable.ic_favorite)
                .setDisplayName(getString(if (fav) R.string.action_unfavorite else R.string.action_favorite))
                .setSessionCommand(CMD_FAVORITE)
                .build()
        },
    )

    private fun stationItem(quality: StreamQuality, metadata: MediaMetadata): MediaItem =
        MediaItem.Builder()
            .setMediaId("npo-radio-2-${quality.name.lowercase()}")
            .setUri("$STATION_SCHEME://radio-2/audio?kbps=${quality.kbps}")
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .setLiveConfiguration(LiveJoin.configuration)
            .setMediaMetadata(metadata)
            .build()

    /**
     * The station's URI to NPO's stream URL. Runs on the player's loading thread, so it may wait
     * for the network; the URL is fetched once a day or so (see [nl.agroqirax.top2000.data.live.LiveStreams]).
     */
    private fun resolveStation(spec: DataSpec): DataSpec {
        if (spec.uri.scheme != STATION_SCHEME) return spec
        val kbps = spec.uri.getQueryParameter("kbps")?.toIntOrNull() ?: StreamQuality.NORMAL.kbps
        val url = try {
            runBlocking { container.liveStreams.audioUrl(kbps) }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("NPO's stream link failed", e)
        } ?: throw IOException("NPO lists no audio stream")
        return spec.withUri(url.toUri())
    }

    /** When the song on air started and should end, in epoch ms on NPO's clock; null when that isn't known. */
    private fun songTimes(now: NowPlaying): LongRange? {
        val onAir = now.onAir?.takeUnless { it.pending } ?: return null
        val start = onAir.start ?: return null
        val end = onAir.end?.takeIf { it > start } ?: return null
        return start * 1000..end * 1000
    }

    private fun metadataFor(now: NowPlaying, song: LongRange?): MediaMetadata {
        val station = getString(R.string.station_name)
        val position = now.position.takeIf { now.onAir?.pending == false }
        return MediaMetadata.Builder()
            .setTitle(now.title ?: station)
            .setArtist(
                when {
                    now.artist == null -> null
                    position != null -> "#$position · ${now.artist}"
                    else -> now.artist
                },
            )
            .setStation(station)
            .setArtworkUri(now.coverUrl?.let { CoverUrls.forSize(it, CoilBitmapLoader.ARTWORK_PX) }?.toUri())
            .setDurationMs(song?.let { it.last - it.first })
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
    }

    /**
     * Live radio can't really pause: the broadcast goes on, and so do the song, the lyrics and the
     * progress shown. So once the audio has fallen behind where it should be (see [LiveJoin]),
     * playing again jumps to where the broadcast is now instead of going on where it stopped.
     * That's whatever stopped it: the pause button, another app or the visual radio taking the
     * audio focus (Media3 pauses the player itself then, past this class), a call, or a stall.
     * Seeking is disabled.
     *
     * While the song on air has known times, it poses as a song instead of a live stream: the
     * position is how far into the song the listener is, so the system media controls show its
     * progress (Media3 reports no position for live items). [heardMillis] is the moment of the
     * broadcast the listener hears.
     */
    private class LiveRadioPlayer(
        private val exo: ExoPlayer,
        private val join: LiveJoin,
        private val heardMillis: () -> Long,
    ) : ForwardingPlayer(exo) {
        init {
            exo.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    // Playing again by itself: the audio focus came back (a call ended) or a stall
                    // cleared. At most a moment of the old audio plays before this jumps.
                    if (isPlaying && join.stale) join.rejoin()
                }
            })
        }

        /** The listeners the session added through this player, to tell them the position jumped. */
        private val listeners = mutableListOf<Player.Listener>()

        /** The song on air as epoch ms start..end on NPO's clock; null when unknown, and then it's a live stream. */
        var song: LongRange? = null
            set(value) {
                if (field == value) return
                field = value
                announcePosition()
            }

        override fun addListener(listener: Player.Listener) {
            super.addListener(listener)
            listeners += listener
        }

        override fun removeListener(listener: Player.Listener) {
            super.removeListener(listener)
            listeners -= listener
        }

        /**
         * A new song restarts the position, which Media3 only passes on with player events: send
         * the event a seek would.
         */
        private fun announcePosition() {
            val position = currentPosition
            val info = Player.PositionInfo(
                null, currentMediaItemIndex, currentMediaItem, null, currentPeriodIndex,
                position, position, C.INDEX_UNSET, C.INDEX_UNSET,
            )
            val events = Player.Events(FlagSet.Builder().add(Player.EVENT_POSITION_DISCONTINUITY).build())
            for (listener in listeners.toList()) {
                listener.onPositionDiscontinuity(info, info, Player.DISCONTINUITY_REASON_INTERNAL)
                listener.onEvents(this, events)
            }
        }

        override fun isCurrentMediaItemLive(): Boolean = song == null && super.isCurrentMediaItemLive()

        override fun getCurrentPosition(): Long =
            song?.let { (heardMillis() - it.first).coerceIn(0, it.last - it.first) } ?: super.getCurrentPosition()

        override fun getDuration(): Long = song?.let { it.last - it.first } ?: super.getDuration()

        override fun getBufferedPosition(): Long = if (song != null) currentPosition else super.getBufferedPosition()

        override fun getContentPosition(): Long = if (song != null) currentPosition else super.getContentPosition()

        override fun getContentDuration(): Long = if (song != null) duration else super.getContentDuration()

        override fun getContentBufferedPosition(): Long =
            if (song != null) currentPosition else super.getContentBufferedPosition()

        override fun getCurrentLiveOffset(): Long = if (song != null) C.TIME_UNSET else super.getCurrentLiveOffset()

        override fun play() {
            resumeLive()
            super.play()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) resumeLive()
            super.setPlayWhenReady(playWhenReady)
        }

        /** Before playing: connects while there's no connection, or jumps to now when it's behind. */
        private fun resumeLive() {
            when (exo.playbackState) {
                Player.STATE_IDLE -> exo.prepare()
                Player.STATE_ENDED -> {
                    exo.stop()
                    exo.prepare()
                }
                else -> if (join.stale) join.rejoin()
            }
        }

        override fun getAvailableCommands(): Player.Commands =
            super.getAvailableCommands().buildUpon()
                .removeAll(
                    Player.COMMAND_SEEK_BACK,
                    Player.COMMAND_SEEK_FORWARD,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                )
                .build()

        override fun isCommandAvailable(command: Int): Boolean = getAvailableCommands().contains(command)
    }

    private companion object {
        const val TAG = "PlaybackService"
        const val MAX_RETRIES = 5

        /** Stands for NPO's audio stream in the media item: see [resolveStation]. */
        const val STATION_SCHEME = "npo-live"
        val CMD_FAVORITE = SessionCommand("nl.agroqirax.top2000.FAVORITE", Bundle.EMPTY)
    }
}
