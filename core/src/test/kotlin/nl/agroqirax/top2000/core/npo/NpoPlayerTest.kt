package nl.agroqirax.top2000.core.npo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NpoPlayerTest {
    // Shaped like a real response (2026-12-05), with the long values shortened.
    private val videoResponse = """
        {"stream":{"streamURL":"https://npo-tv.prd.cdn.bcms.kpn.com/861218218f253200f9a382ed02ac0e4b_1796567905/L1/ea649bff/d4f81d3f.isml/index.m3u8",
          "streamProfile":"hls","sourceProfile":"-","drm":null,"avType":"vod","isLiveStream":true,"hasDvrWindow":false},
         "assets":{"subtitles":null,"preroll":"https://example.invalid/ad"},
         "metadata":{"prid":"LI_RADIO2_300879","hasPreroll":true,"title":"Visual radio NPO Radio 2"},
         "user":{"type":"anonymous"}}
    """.trimIndent()

    private val audioMasterUrl =
        "https://radio.ak.md.npox.nl/L1/cb60cbaa/bd370791.isml/index.m3u8?hdnts=exp=1796843957~acl=/L1/cb60cbaa/bd370791.isml/*~id=test~hmac=00"

    private val audioMaster: String by lazy { javaClass.getResource("/fixtures/hls-audio-master-2026-12-08.m3u8")!!.readText() }

    @Test
    fun parsesTheHlsUrl() {
        val parsed = NpoPlayer.json.decodeFromString<StreamLinkResponse>(videoResponse)
        val url = NpoPlayer.hlsUrl(parsed)
        assertEquals("https://npo-tv.prd.cdn.bcms.kpn.com/861218218f253200f9a382ed02ac0e4b_1796567905/L1/ea649bff/d4f81d3f.isml/index.m3u8", url)
        assertEquals(1796567905L, NpoPlayer.expiresAt(url!!))
    }

    @Test
    fun readsTheExpiryOfAkamaiTokens() {
        assertEquals(1796843957L, NpoPlayer.expiresAt(audioMasterUrl))
        val media = NpoPlayer.variantUrl(audioMaster, audioMasterUrl, 128)!!
        assertEquals(1796843968L, NpoPlayer.expiresAt(media))
    }

    @Test
    fun picksTheAudioVariantForTheQuality() {
        val base = "https://radio.ak.md.npox.nl/L1/cb60cbaa/bd370791.isml/hdntl=exp=1796843968~acl=%2fL1%2fcb60cbaa%2fbd370791.isml%2f*~id=test~data=hdntl~hmac=00/"
        assertEquals(base + "bd370791-audio_dut=64000.m3u8", NpoPlayer.variantUrl(audioMaster, audioMasterUrl, 64))
        assertEquals(base + "bd370791-audio_dut=128000.m3u8", NpoPlayer.variantUrl(audioMaster, audioMasterUrl, 128))
        assertEquals(base + "bd370791-audio_dut=256000.m3u8", NpoPlayer.variantUrl(audioMaster, audioMasterUrl, 256))
        // Less than the smallest: the smallest.
        assertEquals(base + "bd370791-audio_dut=64000.m3u8", NpoPlayer.variantUrl(audioMaster, audioMasterUrl, 32))
        assertNull(NpoPlayer.variantUrl("#EXTM3U\n", audioMasterUrl, 128))
    }

    @Test
    fun refusesDrmAndMissingStreams() {
        assertNull(NpoPlayer.hlsUrl(StreamLinkResponse(StreamLink("https://x/y.m3u8", "hls", drm = "widevine"))))
        assertNull(NpoPlayer.hlsUrl(StreamLinkResponse(null)))
        assertNull(NpoPlayer.hlsUrl(StreamLinkResponse(StreamLink("http://x/y.m3u8", "hls", null))))
    }

    @Test
    fun parsesThePlayerToken() {
        val token = NpoPlayer.json.decodeFromString<PlayerTokenResponse>(
            """{"environmentDomain":"prod.npoplayer.nl","mid":"LI_RADIO2_300879","playerToken":"a.b.c"}""",
        )
        assertEquals("prod.npoplayer.nl", token.environmentDomain)
        assertEquals("a.b.c", token.playerToken)
    }

    @Test
    fun onlyTrustsNpoPlayerHosts() {
        assertTrue(NpoPlayer.isTrustedDomain("prod.npoplayer.nl"))
        assertFalse(NpoPlayer.isTrustedDomain("npoplayer.nl.evil.example"))
        assertFalse(NpoPlayer.isTrustedDomain("evilnpoplayer.nl"))
    }

    @Test
    fun noExpiryWithoutTheMarker() {
        assertNull(NpoPlayer.expiresAt("https://example.org/live/index.m3u8"))
    }
}
