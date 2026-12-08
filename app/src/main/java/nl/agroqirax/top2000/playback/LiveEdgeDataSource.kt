package nl.agroqirax.top2000.playback

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import nl.agroqirax.top2000.core.live.IcyBurstTrimmer

/**
 * Plays an Icecast stream close to live: skips most of the burst Icecast sends on connect, see
 * [IcyBurstTrimmer]. Without it NPO's AAC stream plays about 64 s behind the broadcast, with it
 * about 10 s.
 *
 * Streams without ICY metadata or a bitrate header pass through as they are. Media3 reads the ICY
 * metadata from what this returns, and finds it where it expects: only whole blocks are dropped.
 */
@OptIn(UnstableApi::class)
class LiveEdgeDataSource(
    private val upstream: DataSource,
    /** How far behind the server's live edge a connection starts (ms), or null when unknown. */
    private val onStart: (behindMs: Long?) -> Unit,
) : DataSource {
    private var trimmer: IcyBurstTrimmer? = null

    override fun open(dataSpec: DataSpec): Long {
        val length = upstream.open(dataSpec)
        val metaint = header("icy-metaint")?.toIntOrNull()
        // "64", or per channel as "128,128" on some servers.
        val kbps = header("icy-br")?.substringBefore(',')?.trim()?.toIntOrNull()
        trimmer = if (metaint != null && metaint > 0 && kbps != null && kbps > 0) {
            IcyBurstTrimmer({ buffer, offset, len -> upstream.read(buffer, offset, len) }, metaint, kbps)
        } else {
            onStart(null)
            null
        }
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val t = trimmer ?: return upstream.read(buffer, offset, length)
        val first = t.behindMs == null
        return t.read(buffer, offset, length).also {
            if (first) {
                Log.d(TAG, "Skipped ${t.skippedMs} ms of the connect burst, ${t.behindMs} ms behind live")
                onStart(t.behindMs)
            }
        }
    }

    private fun header(name: String): String? =
        upstream.responseHeaders.entries.firstOrNull { it.key?.equals(name, ignoreCase = true) == true }?.value?.firstOrNull()

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        trimmer = null
        upstream.close()
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val onStart: (behindMs: Long?) -> Unit,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = LiveEdgeDataSource(upstream.createDataSource(), onStart)
    }

    private companion object {
        const val TAG = "LiveEdge"
    }
}
