package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Visual radio (the studio camera stream), as NPO's own web player gets it:
 *  1. the miniplayer's coreChannels[].liveVideo.tokenUrl (play-api.nporadio.nl) returns a player token;
 *  2. POST https://{environmentDomain}/stream-link with that token returns a plain HLS URL, no DRM.
 * The response also names a pre-roll ad, which this app doesn't play.
 */

/** The answer of a liveVideo tokenUrl. */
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
    /** Null for visual radio; anything else would need a licence we don't have. */
    val drm: String? = null,
)

object VisualRadio {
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
     * When a stream URL stops working: NPO puts `_<epoch seconds>` before the first path
     * segment after the host's hash (e.g. `/861…4b_1796567905/…`). Null when there is none.
     */
    fun expiresAt(url: String): Long? =
        Regex("""/[0-9a-f]{16,}_(\d{10})/""").find(url)?.groupValues?.get(1)?.toLongOrNull()

    val json = Json { ignoreUnknownKeys = true }
}
