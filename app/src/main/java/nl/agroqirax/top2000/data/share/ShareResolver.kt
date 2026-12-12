package nl.agroqirax.top2000.data.share

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.importer.ArtistMatcher
import nl.agroqirax.top2000.core.importer.ImportedSong
import nl.agroqirax.top2000.core.importer.MatchCandidate
import nl.agroqirax.top2000.core.importer.MatchQuality
import nl.agroqirax.top2000.core.importer.TrackMatcher
import nl.agroqirax.top2000.core.links.MusicService
import nl.agroqirax.top2000.core.links.ServiceArtists
import nl.agroqirax.top2000.core.links.ServiceLink
import nl.agroqirax.top2000.core.links.ServiceLinks
import nl.agroqirax.top2000.core.links.ServiceSongs
import nl.agroqirax.top2000.core.links.Shared
import nl.agroqirax.top2000.core.text.SongTitle
import nl.agroqirax.top2000.data.db.AppDatabase
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Where something shared to the app leads. */
sealed interface ShareTarget {
    data class Song(val trackId: String) : ShareTarget

    /** An artist with songs in the Top 2000, by [name] as they're credited there. */
    data class Artist(val name: String) : ShareTarget

    /** Not surely a Top 2000 song or artist: a search for its title or name, which also shows namesakes. */
    data class Search(val query: String) : ShareTarget

    /** An album, a playlist, …: not one song. */
    data class NotASong(val service: MusicService) : ShareTarget

    /** The service didn't say which song it is, or which [artist]. */
    data class Unknown(val service: MusicService, val artist: Boolean = false) : ShareTarget
}

/**
 * Finds the Top 2000 song or artist a shared link or line is. A link is first looked up by its id, which only
 * works for songs whose NPO page was opened before (NPO links YouTube and Spotify); otherwise its
 * service is asked which song it is ([ServiceSongs], one request), and the answer is matched by
 * name like an imported playlist: only a sure match opens the song. An artist's link is the
 * same, minus the id: the artist's name, from the service, is matched to the Top 2000's credits.
 */
class ShareResolver(private val db: AppDatabase, private val http: OkHttpClient) {
    /** Throws when the service can't be reached and the shared text doesn't name the song either. */
    suspend fun resolve(shared: Shared): ShareTarget? = when (shared) {
        is Shared.Song -> pick(shared.guesses)
        is Shared.Service -> service(shared.link, shared.hints, hops = 0)
        else -> null
    }

    private suspend fun service(link: ServiceLink, hints: List<ImportedSong>, hops: Int): ShareTarget = when (link) {
        is ServiceLink.NotASong -> ShareTarget.NotASong(link.service)
        is ServiceLink.Short -> {
            val followed = if (hops < MAX_HOPS) orHints(hints) { follow(link) } else null
            when {
                followed != null -> service(followed, hints, hops + 1)
                hints.isNotEmpty() -> pick(hints)
                else -> ShareTarget.Unknown(link.service)
            }
        }
        is ServiceLink.Track -> {
            val known = when (link.service) {
                MusicService.YOUTUBE -> db.tracks().trackIdForYoutubeId(link.id)
                MusicService.SPOTIFY -> db.tracks().trackIdForSpotifyId(link.id)
                else -> null
            }
            if (known != null) {
                ShareTarget.Song(known)
            } else {
                // What the service says first: the text around a link is less exact.
                val guesses = orHints(hints) { ask(link) }.orEmpty() + hints
                if (guesses.isEmpty()) ShareTarget.Unknown(link.service) else pick(guesses)
            }
        }
        is ServiceLink.Artist -> {
            // An artist link's text names just the artist ("Queen on Apple Music"), if anything.
            val names = listOfNotNull(orHints(hints) { askArtist(link) }) + hints.filter { it.artist.isEmpty() }.map { it.title }
            if (names.isEmpty()) ShareTarget.Unknown(link.service, artist = true) else pickArtist(names)
        }
    }

    /** [block]'s answer; when it fails, null if [hints] can stand in, or else the failure. */
    private suspend fun <T> orHints(hints: List<ImportedSong>, block: suspend () -> T): T? =
        try {
            block()
        } catch (e: IOException) {
            if (hints.isEmpty()) throw e
            null
        }

    private suspend fun pick(guesses: List<ImportedSong>): ShareTarget {
        val rows = db.tracks().matchRows()
        val id = withContext(Dispatchers.Default) {
            val matcher = TrackMatcher(rows.map { MatchCandidate(it.id, it.artist, it.title, it.best) })
            guesses.firstNotNullOfOrNull { g -> matcher.match(g).takeIf { it.quality == MatchQuality.SURE }?.best?.id }
        }
        return id?.let(ShareTarget::Song) ?: ShareTarget.Search(searchQuery(guesses.first().title))
    }

    private suspend fun pickArtist(names: List<String>): ShareTarget {
        val credits = db.tracks().matchRows().map { it.artist }
        val name = withContext(Dispatchers.Default) {
            val matcher = ArtistMatcher(credits)
            names.firstNotNullOfOrNull(matcher::find)
        }
        return name?.let(ShareTarget::Artist) ?: ShareTarget.Search(names.first())
    }

    private suspend fun askArtist(link: ServiceLink.Artist): String? {
        val body = get(ServiceArtists.url(link)) ?: return null
        return ServiceArtists.name(link.service, body)
    }

    private suspend fun ask(link: ServiceLink.Track): List<ImportedSong> {
        val body = get(ServiceSongs.url(link)) ?: return emptyList()
        return withContext(Dispatchers.Default) { ServiceSongs.songs(link.service, body) }
    }

    /** Where a short link leads: the address it redirects to, or else the page's, or a song link on it. */
    private suspend fun follow(link: ServiceLink.Short): ServiceLink? = withContext(Dispatchers.IO) {
        http.newCall(request(link.url)).execute().use { r ->
            val landed = ServiceLinks.parse(r.request.url.toString())
            if (landed != null && landed !is ServiceLink.Short) return@use landed
            if (!r.isSuccessful) return@use null
            val page = r.body.string()
            // The page's own address says what it is; links on it may be to the artist, other songs, ….
            ServiceSongs.meta(page)["og:url"]?.let(ServiceLinks::parse)
                ?.takeIf { (it is ServiceLink.Track || it is ServiceLink.Artist) && it.service == link.service }
                ?: LINK.findAll(page).map { ServiceLinks.parse(it.value) }
                    .firstOrNull { it is ServiceLink.Track && it.service == link.service }
        }
    }

    /** The body, or null when the service says there's no such thing (4xx). */
    private suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        http.newCall(request(url)).execute().use { r ->
            when {
                r.isSuccessful -> r.body.string()
                r.code in 400..499 -> null
                else -> throw IOException("HTTP ${r.code} for $url")
            }
        }
    }

    // English pages: the parsers read their wording ("… by … on TIDAL").
    private fun request(url: String) = Request.Builder().url(url).header("Accept-Language", "en").build()

    private companion object {
        const val MAX_HOPS = 2
        val LINK = Regex("""https://[^\s"'<>\\]+""")
        val BRACKETS = Regex("""\s*[(\[][^)\]]*[)\]]""")

        /** "Bohemian Rhapsody (Official Video) - Remastered 2011" → "Bohemian Rhapsody". */
        fun searchQuery(title: String): String =
            SongTitle.short(title).replace(BRACKETS, "").trim().ifEmpty { title }
    }
}
