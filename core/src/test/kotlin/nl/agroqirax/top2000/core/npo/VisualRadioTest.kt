package nl.agroqirax.top2000.core.npo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisualRadioTest {
    // Shaped like a real response (2026-12-05), with the long values shortened.
    private val response = """
        {"stream":{"streamURL":"https://npo-tv.prd.cdn.bcms.kpn.com/861218218f253200f9a382ed02ac0e4b_1796567905/L1/ea649bff/d4f81d3f.isml/index.m3u8",
          "streamProfile":"hls","sourceProfile":"-","drm":null,"avType":"vod","isLiveStream":true,"hasDvrWindow":false},
         "assets":{"subtitles":null,"preroll":"https://example.invalid/ad"},
         "metadata":{"prid":"LI_RADIO2_300879","hasPreroll":true,"title":"Visual radio NPO Radio 2"},
         "user":{"type":"anonymous"}}
    """.trimIndent()

    @Test
    fun parsesTheHlsUrl() {
        val parsed = VisualRadio.json.decodeFromString<StreamLinkResponse>(response)
        val url = VisualRadio.hlsUrl(parsed)
        assertEquals("https://npo-tv.prd.cdn.bcms.kpn.com/861218218f253200f9a382ed02ac0e4b_1796567905/L1/ea649bff/d4f81d3f.isml/index.m3u8", url)
        assertEquals(1796567905L, VisualRadio.expiresAt(url!!))
    }

    @Test
    fun refusesDrmAndMissingStreams() {
        assertNull(VisualRadio.hlsUrl(StreamLinkResponse(StreamLink("https://x/y.m3u8", "hls", drm = "widevine"))))
        assertNull(VisualRadio.hlsUrl(StreamLinkResponse(null)))
        assertNull(VisualRadio.hlsUrl(StreamLinkResponse(StreamLink("http://x/y.m3u8", "hls", null))))
    }

    @Test
    fun parsesThePlayerToken() {
        val token = VisualRadio.json.decodeFromString<PlayerTokenResponse>(
            """{"environmentDomain":"prod.npoplayer.nl","mid":"LI_RADIO2_300879","playerToken":"a.b.c"}""",
        )
        assertEquals("prod.npoplayer.nl", token.environmentDomain)
        assertEquals("a.b.c", token.playerToken)
    }

    @Test
    fun onlyTrustsNpoPlayerHosts() {
        assertTrue(VisualRadio.isTrustedDomain("prod.npoplayer.nl"))
        assertFalse(VisualRadio.isTrustedDomain("npoplayer.nl.evil.example"))
        assertFalse(VisualRadio.isTrustedDomain("evilnpoplayer.nl"))
    }

    @Test
    fun noExpiryWithoutTheMarker() {
        assertNull(VisualRadio.expiresAt("https://example.org/live/index.m3u8"))
    }
}
