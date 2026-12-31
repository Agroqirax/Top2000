package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI

/*
 * NPO Radio 2's live streams, as NPO's own web player gets them:
 *  1. the miniplayer's coreChannels[].liveAudio / liveVideo .tokenUrl (play-api.nporadio.nl)
 *     returns a player token;
 *  2. POST https://{environmentDomain}/stream-link with that token returns a plain HLS URL, no DRM.
 * The response also names a pre-roll ad, which this app doesn't play.
 *
 * Both come from Unified Streaming with matching timestamps, though the video's sound is a little
 * later (LiveDelay.VIDEO_LATE_MS): the audio from Akamai
 * (AAC at 64, 128, 160 and 256 kb/s, 7.68 s segments, a 3 h window), the video from KPN (480p to
 * 1080p, 5.76 s segments).
 */

/** The answer of a tokenUrl. */
@Serializable
data class PlayerTokenResponse(
    val playerToken: String,
    val environmentDomain: String,
)

@Serializable
data class StreamLinkResponse(val stream: StreamLink? = null)

@Serializable
data class StreamLink(
    @SerialName("streamURL") val streamUrl: String? = null,
    val streamProfile: String? = null,
    /** Null for NPO Radio 2; anything else would need a licence we don't have. */
    val drm: String? = null,
)

object NpoPlayer {
    /** What NPO's web player asks for: HLS, without DRM. */
    const val REQUEST_BODY = """{"profileName":"hls","referrerUrl":"https://www.nporadio2.nl/"}"""

    /** Only send the player token to NPO's player hosts, whatever a response says. */
    fun isTrustedDomain(domain: String): Boolean =
        domain == "npoplayer.nl" || domain.endsWith(".npoplayer.nl")

    /** The HLS URL in a stream-link response, or null when there is none we can play. */
    fun hlsUrl(response: StreamLinkResponse): String? {
        val stream = response.stream ?: return null
        if (stream.drm != null) return null
        return stream.streamUrl?.takeIf { it.startsWith("https://") }
    }

    /**
     * When a stream URL stops working (epoch seconds), or null when it doesn't say. The video's
     * CDN puts `_<epoch seconds>` after the host's hash (`/861…4b_1796567905/…`); the audio's an
     * Akamai token (`hdnts=exp=1796843957~…`, `hdntl=exp=…` in the playlists under it).
     */
    fun expiresAt(url: String): Long? {
        val match = Regex("""/[0-9a-f]{16,}_(\d{10})/""").find(url) ?: Regex("""\bexp=(\d{10})\b""").find(url)
        return match?.groupValues?.get(1)?.toLongOrNull()
    }

    /**
     * The media playlist to play from a multivariant (master) playlist: the variant with the most
     * bandwidth up to [maxKbps] (NPO's are 64, 128, 160 and 256 kb/s of audio, plus some for the
     * container), or the smallest when none fits. Null when [master] lists no variants.
     */
    fun variantUrl(master: String, masterUrl: String, maxKbps: Int): String? {
        val variants = mutableListOf<Pair<Long, String>>()
        val lines = master.lineSequence().map(String::trim).toList()
        for ((i, line) in lines.withIndex()) {
            if (!line.startsWith("#EXT-X-STREAM-INF:")) continue
            val attributes = line.substringAfter(':')
            val bandwidth = Regex("""(?:^|,)AVERAGE-BANDWIDTH=(\d+)""").find(attributes)?.groupValues?.get(1)?.toLongOrNull()
                ?: Regex("""(?:^|,)BANDWIDTH=(\d+)""").find(attributes)?.groupValues?.get(1)?.toLongOrNull()
                ?: continue
            val uri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            variants += bandwidth to uri
        }
        if (variants.isEmpty()) return null
        // AVERAGE-BANDWIDTH runs a little over the audio bitrate: 65000 for the 64 kb/s variant.
        val limit = maxKbps * 1000L * 11 / 10
        val chosen = variants.filter { it.first <= limit }.maxByOrNull { it.first } ?: variants.minBy { it.first }
        return URI(masterUrl).resolve(chosen.second).toString()
    }

    val json = Json { ignoreUnknownKeys = true }
}
