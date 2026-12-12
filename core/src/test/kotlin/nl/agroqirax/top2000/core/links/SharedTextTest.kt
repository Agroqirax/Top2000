package nl.agroqirax.top2000.core.links

import nl.agroqirax.top2000.core.importer.ArtistMatcher
import nl.agroqirax.top2000.core.importer.ImportedSong
import nl.agroqirax.top2000.core.importer.PlaylistTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedTextTest {
    private fun track(service: MusicService, id: String, region: String? = null) = ServiceLink.Track(service, id, region)

    @Test
    fun songLinksAsAppsShareThem() {
        val yt = track(MusicService.YOUTUBE, "fJ9rUzIMcZQ")
        assertEquals(yt, ServiceLinks.parse("https://music.youtube.com/watch?v=fJ9rUzIMcZQ&si=abc123"))
        assertEquals(yt, ServiceLinks.parse("https://youtu.be/fJ9rUzIMcZQ?si=abc"))
        assertEquals(yt, ServiceLinks.parse("https://m.youtube.com/watch?feature=share&v=fJ9rUzIMcZQ"))
        assertEquals(yt, ServiceLinks.parse("https://www.youtube.com/shorts/fJ9rUzIMcZQ"))

        val sp = track(MusicService.SPOTIFY, "4u7EnebtmKWzUH433cf5Qv")
        assertEquals(sp, ServiceLinks.parse("https://open.spotify.com/track/4u7EnebtmKWzUH433cf5Qv?si=7a1b"))
        assertEquals(sp, ServiceLinks.parse("https://open.spotify.com/intl-nl/track/4u7EnebtmKWzUH433cf5Qv"))
        assertEquals(sp, ServiceLinks.parse("spotify:track:4u7EnebtmKWzUH433cf5Qv"))

        assertEquals(
            track(MusicService.APPLE_MUSIC, "6781027645", "nl"),
            ServiceLinks.parse("https://music.apple.com/nl/album/bohemian-rhapsody/6781027361?i=6781027645"),
        )
        assertEquals(track(MusicService.APPLE_MUSIC, "6781027645", "nl"), ServiceLinks.parse("https://music.apple.com/nl/song/bohemian-rhapsody/6781027645"))
        assertEquals(track(MusicService.DEEZER, "3135556"), ServiceLinks.parse("https://www.deezer.com/nl/track/3135556?utm_source=deezer"))
        assertEquals(track(MusicService.TIDAL, "1550546"), ServiceLinks.parse("https://tidal.com/browse/track/1550546?u"))
        assertEquals(track(MusicService.TIDAL, "1550546"), ServiceLinks.parse("https://listen.tidal.com/track/1550546"))
        assertEquals(track(MusicService.SHAZAM, "track/5933917"), ServiceLinks.parse("https://www.shazam.com/track/5933917/bohemian-rhapsody"))
        assertEquals(track(MusicService.SHAZAM, "song/1440650711"), ServiceLinks.parse("https://www.shazam.com/nl-nl/song/1440650711/loser"))
    }

    @Test
    fun otherServiceLinks() {
        assertEquals(ServiceLink.Short(MusicService.SPOTIFY, "https://spotify.link/AbCdEf"), ServiceLinks.parse("https://spotify.link/AbCdEf"))
        assertIs<ServiceLink.Short>(ServiceLinks.parse("https://link.deezer.com/s/30abc"))
        assertEquals(ServiceLink.NotASong(MusicService.SPOTIFY), ServiceLinks.parse("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals(ServiceLink.NotASong(MusicService.YOUTUBE), ServiceLinks.parse("https://music.youtube.com/playlist?list=PL123"))
        assertEquals(ServiceLink.NotASong(MusicService.APPLE_MUSIC), ServiceLinks.parse("https://music.apple.com/nl/album/a-night-at-the-opera/6781027361"))
        assertNull(ServiceLinks.parse("https://example.com/track/123"))
        assertNull(ServiceLinks.parse("ftp://open.spotify.com/track/4u7EnebtmKWzUH433cf5Qv"))
    }

    @Test
    fun artistLinks() {
        fun artist(service: MusicService, id: String, region: String? = null) = ServiceLink.Artist(service, id, region)
        assertEquals(artist(MusicService.SPOTIFY, "1dfeR4HaWDbWqFHLkxsg1d"), ServiceLinks.parse("https://open.spotify.com/artist/1dfeR4HaWDbWqFHLkxsg1d?si=x"))
        assertEquals(artist(MusicService.SPOTIFY, "1dfeR4HaWDbWqFHLkxsg1d"), ServiceLinks.parse("https://open.spotify.com/intl-nl/artist/1dfeR4HaWDbWqFHLkxsg1d"))
        assertEquals(artist(MusicService.SPOTIFY, "1dfeR4HaWDbWqFHLkxsg1d"), ServiceLinks.parse("spotify:artist:1dfeR4HaWDbWqFHLkxsg1d"))
        assertEquals(artist(MusicService.APPLE_MUSIC, "3296287", "nl"), ServiceLinks.parse("https://music.apple.com/nl/artist/queen/3296287"))
        assertEquals(artist(MusicService.DEEZER, "412"), ServiceLinks.parse("https://www.deezer.com/nl/artist/412?utm_source=deezer"))
        assertEquals(artist(MusicService.TIDAL, "8847"), ServiceLinks.parse("https://tidal.com/browse/artist/8847?u"))
        assertEquals(artist(MusicService.TIDAL, "8847"), ServiceLinks.parse("https://listen.tidal.com/artist/8847"))
        assertEquals(artist(MusicService.SHAZAM, "278873078"), ServiceLinks.parse("https://www.shazam.com/nl-nl/artist/bruno-mars/278873078"))
        assertEquals(artist(MusicService.YOUTUBE, "UCw8jIQzB2mdvvo_CVplLxug"), ServiceLinks.parse("https://music.youtube.com/channel/UCw8jIQzB2mdvvo_CVplLxug?si=x"))
        assertEquals(artist(MusicService.YOUTUBE, "UCiMhD4jzUqG-IgPzUmmytRQ"), ServiceLinks.parse("https://www.youtube.com/channel/UCiMhD4jzUqG-IgPzUmmytRQ"))
        assertEquals(ServiceLink.NotASong(MusicService.YOUTUBE), ServiceLinks.parse("https://www.youtube.com/@queenofficial"))

        assertEquals("Queen", ServiceArtists.name(MusicService.SPOTIFY, """<meta property="og:title" content="Queen"/><title>Listen to Queen Songs | Spotify</title>"""))
        assertEquals("Daft Punk", ServiceArtists.name(MusicService.TIDAL, """<meta property="og:title" content="Daft Punk"><title>Daft Punk on TIDAL</title>"""))
        val apple = """{"resultCount":1,"results":[{"wrapperType":"artist","artistType":"Artist","artistName":"Bruno Mars","artistId":278873078}]}"""
        assertEquals("Bruno Mars", ServiceArtists.name(MusicService.SHAZAM, apple))
        assertNull(ServiceArtists.name(MusicService.APPLE_MUSIC, """{"resultCount":0,"results":[]}"""))
        assertEquals("Queen", ServiceArtists.name(MusicService.DEEZER, """{"id":412,"name":"Queen"}"""))
        assertNull(ServiceArtists.name(MusicService.DEEZER, """{"error":{"type":"DataException","message":"no data","code":800}}"""))
        val feed = """<feed><link rel="self"/><id>yt:channel:x</id><title>Muse - Topic</title><author>
            <name>Muse - Topic</name><uri>https://www.youtube.com/channel/x</uri></author><entry><author><name>Other</name></author></entry></feed>"""
        assertEquals("Muse", ServiceArtists.name(MusicService.YOUTUBE, feed))
        assertEquals("Queen", ServiceArtists.name(MusicService.YOUTUBE, "<feed><author><name>Queen Official</name></author></feed>"))
        assertEquals("Simon & Garfunkel", ServiceArtists.name(MusicService.YOUTUBE, "<feed><author><name>Simon &amp; Garfunkel</name></author></feed>"))
        assertEquals("https://itunes.apple.com/lookup?id=278873078", ServiceArtists.url(artist(MusicService.SHAZAM, "278873078")))
    }

    @Test
    fun artistsByName() {
        val matcher = ArtistMatcher(listOf("Eagles", "The Eagles", "Eagles", "Queen", "Queen & David Bowie", "Beyoncé"))
        assertEquals("Eagles", matcher.find("The Eagles"))
        assertEquals("Queen", matcher.find("QUEEN"))
        assertEquals("Beyoncé", matcher.find("Beyonce"))
        // Only on a shared credit: the artist page lists those too.
        assertEquals("David Bowie", matcher.find("David Bowie"))
        assertNull(matcher.find("Tame Impala"))
        assertNull(matcher.find(" "))
    }

    @Test
    fun whatServicesSay() {
        val official = """{"title":"Queen – Bohemian Rhapsody (Official Video Remastered)","author_name":"Queen Official"}"""
        assertEquals(ImportedSong("Queen", "Bohemian Rhapsody (Official Video Remastered)"), ServiceSongs.songs(MusicService.YOUTUBE, official).first())
        val topic = """{"title":"Don't Stop Me Now","author_name":"Queen - Topic"}"""
        assertEquals(listOf(ImportedSong("Queen", "Don't Stop Me Now")), ServiceSongs.songs(MusicService.YOUTUBE, topic))

        val spotify = """<head><meta property="og:title" content="Bohemian Rhapsody - Remastered 2011"/>
            <meta content="Queen · A Night At The Opera (2011 Remaster) · Song · 1975" property="og:description"/></head>"""
        assertEquals(listOf(ImportedSong("Queen", "Bohemian Rhapsody - Remastered 2011")), ServiceSongs.songs(MusicService.SPOTIFY, spotify))

        val apple = """{"resultCount":1,"results":[{"wrapperType":"track","kind":"song","artistName":"Queen","trackName":"Bohemian Rhapsody"}]}"""
        assertEquals(listOf(ImportedSong("Queen", "Bohemian Rhapsody")), ServiceSongs.songs(MusicService.APPLE_MUSIC, apple))
        assertEquals(emptyList(), ServiceSongs.songs(MusicService.APPLE_MUSIC, """{"resultCount":0,"results":[]}"""))

        val deezer = """{"id":3135556,"title":"Harder, Better, Faster, Stronger","artist":{"id":27,"name":"Daft Punk"}}"""
        assertEquals(listOf(ImportedSong("Daft Punk", "Harder, Better, Faster, Stronger")), ServiceSongs.songs(MusicService.DEEZER, deezer))
        assertEquals(emptyList(), ServiceSongs.songs(MusicService.DEEZER, """{"error":{"type":"DataException","message":"no data","code":800}}"""))

        val tidal = """<meta property="og:title" content="Daft Punk - One More Time"><title>One More Time by Daft Punk on TIDAL</title>"""
        assertEquals(listOf(ImportedSong("Daft Punk", "One More Time")), ServiceSongs.songs(MusicService.TIDAL, tidal))

        val shazam = """<meta property="og:title" content="Loser - Tame Impala: Song Lyrics, Music Videos &amp; Concerts"/>
            <meta property="og:description" content="Listen to Loser by Tame Impala. See lyrics and music videos, find Tame Impala tour dates, buy concert tickets, and more!"/>"""
        assertEquals(listOf(ImportedSong("Tame Impala", "Loser")), ServiceSongs.songs(MusicService.SHAZAM, shazam))

        assertEquals(emptyList(), ServiceSongs.songs(MusicService.YOUTUBE, "Not Found"))
    }

    @Test
    fun sharedNpoLinksOpenLikeTappedOnes() {
        val song = SharedText.read("https://www.nporadio2.nl/top2000/statistieken/door-de-jaren-heen/queen/bohemian-rhapsody")
        assertEquals(DeepLink.Song("queen/bohemian-rhapsody"), (song as Shared.Npo).link)
        val votes = SharedText.read(
            "Bekijk mijn Top 2000 stemlijst! https://npo.nl/luister/stem/npo-radio-2-top-2000-2026/inzending/0f4a6491-8557-451b-80cb-1f3a67978bbe",
        )
        assertIs<DeepLink.Votes>((votes as Shared.Npo).link)
        assertEquals(Shared.Unsupported("https://www.nporadio2.nl/podcasts"), SharedText.read("https://www.nporadio2.nl/podcasts"))
    }

    @Test
    fun sharedText() {
        val shazam = SharedText.read("I used Shazam to discover Bohemian Rhapsody by Queen. https://www.shazam.com/track/5933917/bohemian-rhapsody")
        assertIs<Shared.Service>(shazam)
        assertEquals(ImportedSong("Queen", "Bohemian Rhapsody"), shazam.hints.first())

        val yt = SharedText.read("https://youtu.be/fJ9rUzIMcZQ", subject = "Queen – Bohemian Rhapsody (Official Video Remastered) - YouTube")
        assertIs<Shared.Service>(yt)
        assertEquals(ImportedSong("Queen", "Bohemian Rhapsody (Official Video Remastered)"), yt.hints.first())

        val apple = SharedText.guesses("'Bohemian Rhapsody' van Queen op Apple Music")
        assertEquals(ImportedSong("Queen", "Bohemian Rhapsody"), apple.first())
        // "by" in the title: the last one splits.
        assertEquals(ImportedSong("Ben E. King", "Stand by Me"), SharedText.guesses("Stand by Me by Ben E. King").first())

        val one = SharedText.read("Queen - Bohemian Rhapsody")
        assertIs<Shared.Song>(one)
        assertEquals(ImportedSong("Queen", "Bohemian Rhapsody"), one.guesses.first())
        assertIs<Shared.Playlist>(SharedText.read("Queen - Bohemian Rhapsody\nEagles - Hotel California\n"))
        assertEquals(Shared.Unsupported("https://example.com/x"), SharedText.read("look https://example.com/x."))
        assertEquals(Shared.Unsupported(null), SharedText.read("  "))
        // A known link wins over others.
        assertIs<Shared.Service>(SharedText.read("https://example.com/x https://open.spotify.com/track/4u7EnebtmKWzUH433cf5Qv"))
    }

    @Test
    fun dashedLists() {
        val table = PlaylistTable.read("1. Queen - Bohemian Rhapsody\n2. Earth, Wind & Fire - September\nEagles – Hotel California - 2013 Remaster\n")
        val columns = table.detected!!
        assertEquals(
            listOf(
                ImportedSong("Queen", "Bohemian Rhapsody"),
                ImportedSong("Earth, Wind & Fire", "September"),
                ImportedSong("Eagles", "Hotel California - 2013 Remaster"),
            ),
            table.songs(columns),
        )
        // A CSV with a header stays a CSV, dashes and all.
        val csv = PlaylistTable.read("Title,Artist\nHotel California - 2013 Remaster,Eagles\n")
        assertEquals(listOf(ImportedSong("Eagles", "Hotel California - 2013 Remaster")), csv.songs(csv.detected!!))
        // Mostly no dashes: the user picks columns.
        assertNull(PlaylistTable.read("Bohemian Rhapsody\nHotel California\nWonderwall - Remastered\n").detected)
        assertTrue(PlaylistTable.read("Bohemian Rhapsody\n").rows.isNotEmpty())
    }
}
