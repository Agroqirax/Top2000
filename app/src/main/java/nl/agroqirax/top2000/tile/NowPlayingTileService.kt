package nl.agroqirax.top2000.tile

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.data.live.NowPlaying
import nl.agroqirax.top2000.data.live.PlaybackStatus
import nl.agroqirax.top2000.playback.PlayerConnection

/**
 * Quick Settings tile: shows what's on air and toggles the live stream. It only updates while
 * the shade is open, from data the app already has (the plan, plus recent miniplayer results).
 */
class NowPlayingTileService : TileService() {
    private var job: Job? = null
    private var player: PlayerConnection? = null

    override fun onStartListening() {
        super.onStartListening()
        val c = applicationContext.container
        job?.cancel()
        job = c.scope.launch(Dispatchers.Main) {
            combine(c.nowPlaying.state, c.nowPlaying.playback) { np, pb -> np to pb }
                .distinctUntilChanged()
                .collect { (np, pb) -> update(np, pb) }
        }
    }

    override fun onStopListening() {
        job?.cancel()
        job = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val connection = player ?: PlayerConnection(applicationContext).also { player = it }
        connection.toggle()
    }

    override fun onDestroy() {
        player?.disconnect()
        player = null
        job?.cancel()
        super.onDestroy()
    }

    private fun update(np: NowPlaying, playback: PlaybackStatus) {
        val tile = qsTile ?: return
        val station = getString(R.string.station_name)
        val position = np.position.takeIf { np.onAir?.pending == false }
        tile.state = if (playback == PlaybackStatus.STOPPED) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.ic_radio)
        tile.label = np.title ?: station
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                np.artist == null -> getString(R.string.action_listen_live)
                position != null -> "#$position · ${np.artist}"
                else -> np.artist
            }
        }
        tile.contentDescription = listOfNotNull(position?.let { "#$it" }, np.title, np.artist).joinToString(", ").ifEmpty { station }
        tile.updateTile()
    }
}
