package nl.agroqirax.top2000.seedtool

import kotlinx.serialization.encodeToString
import nl.agroqirax.top2000.core.identity.MatchKind
import nl.agroqirax.top2000.core.identity.MergeInput
import nl.agroqirax.top2000.core.identity.TrackIndex
import nl.agroqirax.top2000.core.identity.TrackMerger
import nl.agroqirax.top2000.core.npo.ChartResponse
import nl.agroqirax.top2000.core.npo.EditionSlugs
import nl.agroqirax.top2000.core.npo.NpoJson
import nl.agroqirax.top2000.core.seed.ReleaseYears
import nl.agroqirax.top2000.core.seed.Seed
import nl.agroqirax.top2000.core.seed.SeedEdition
import nl.agroqirax.top2000.core.seed.SeedTrack
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Builds the bundled seed from all finished Top 2000 editions.
 *
 * Every response is cached in `seedtool/cache/` and network requests are spaced at least
 * [REQUEST_INTERVAL_MS] apart, so re-running the tool is free: NPO sees ~28 requests once, and
 * Wikipedia one (release years, see [ReleaseYears]).
 *
 * Usage: ./gradlew :seedtool:run [--args="--include-current"]
 *
 * --include-current also bundles this year's list once it's published (and Wikipedia has its
 * column), for the new songs' release years; the app keeps refreshing it until the broadcast ends.
 */
private const val BASE = "https://www.nporadio2.nl"
private const val REQUEST_INTERVAL_MS = 1100L
private val cacheDir = File("seedtool/cache")
private val output = File("app/src/main/assets/seed/seed.json.gz")

private val http: HttpClient = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(20))
    .followRedirects(HttpClient.Redirect.NORMAL)
    .build()
private var lastRequestAt = 0L

fun main(args: Array<String>) {
    val includeCurrent = "--include-current" in args
    val currentYear = LocalDate.now().year

    val slugs = EditionSlugs.parseDropdown(cached("top2000.html", "$BASE/top2000"))
        .mapNotNull { slug -> EditionSlugs.yearOf(slug)?.let { it to slug } }
        .sortedBy { it.first }
    check(slugs.isNotEmpty()) { "No edition slugs found on /top2000 — has the page changed?" }
    println("Found ${slugs.size} editions: ${slugs.first().first}–${slugs.last().first}")

    val index = TrackIndex()
    val editions = mutableListOf<Pair<Int, ChartResponse>>()
    val canonicalByYear = mutableMapOf<Int, List<String>>()
    val problems = mutableListOf<String>()

    for ((year, slug) in slugs) {
        val chart = NpoJson.decodeFromString<ChartResponse>(cached("charts/$slug.json", "$BASE/api/charts/$slug"))
        if (chart.editionIsActive || (year >= currentYear && !includeCurrent)) {
            println("$year: skipped (not finished yet — the app fetches it at runtime)")
            continue
        }
        val positions = chart.positions.sortedBy { it.position.current }
        if (positions.size != 2000) problems += "$year has ${positions.size} entries"
        val report = TrackMerger.merge(index, year, positions.map {
            MergeInput(
                position = it.position.current,
                previous = it.position.previous,
                npoId = it.track.id,
                artist = it.track.artist,
                title = it.track.title,
                historySlug = EditionSlugs.historySlug(it.track.historyUrl),
            )
        })
        editions += year to chart.copy(positions = positions)
        canonicalByYear[year] = report.entries.sortedBy { it.position }.map { it.canonicalId }
        println(
            "$year: ${positions.size} entries | id ${report.count(MatchKind.NPO_ID)}, " +
                "previous ${report.count(MatchKind.PREVIOUS_POSITION)}, slug ${report.count(MatchKind.HISTORY_SLUG)}, " +
                "name ${report.count(MatchKind.NAME)}, new ${report.count(MatchKind.NEW)} | " +
                "conflicts ${report.conflicts.size}, rejected links ${report.rejected.size}",
        )
        report.conflicts.take(3).forEach { println("   conflict: $it") }
        report.rejected.take(3).forEach { println("   rejected: $it") }
    }

    // Track metadata comes from the most recent edition a song appeared in.
    val tracks = LinkedHashMap<String, SeedTrack>()
    for ((year, chart) in editions) {
        chart.positions.zip(canonicalByYear.getValue(year)).forEach { (p, canonical) ->
            tracks[canonical] = SeedTrack(
                id = canonical,
                npoIds = emptyList(),
                artist = p.track.artist.trim(),
                title = p.track.title.trim(),
                cover = p.track.coverUrl,
                preview = p.track.previewUrl,
                slug = EditionSlugs.historySlug(p.track.historyUrl),
                detail = p.track.detailUrl,
            )
        }
    }
    // Release years: NPO's charts have none. One request to Wikipedia's table of every song,
    // matched by placement (see ReleaseYears).
    val (releaseYears, revision) = ReleaseYears.fromApiResponse(cached("wikipedia/lijst-van-radio-2-top-2000s.json", ReleaseYears.API_URL))
    val placements = HashMap<String, MutableList<Pair<Int, Int>>>()
    canonicalByYear.forEach { (year, ids) ->
        ids.forEachIndexed { i, id -> placements.getOrPut(id) { mutableListOf() } += year to i + 1 }
    }
    val ambiguous = placements.filterValues(releaseYears::isAmbiguous).keys
    if (ambiguous.isNotEmpty()) problems += "${ambiguous.size} songs match more than one Wikipedia row (majority used): ${ambiguous.take(5)}"
    val missingEditions = canonicalByYear.keys - releaseYears.editions.toSet()
    if (missingEditions.isNotEmpty()) problems += "Wikipedia has no column yet for $missingEditions (rebuild once it does)"

    val npoIds = index.npoIdsByCanonical()
    val trackList = tracks.values.map {
        it.copy(npoIds = npoIds[it.id].orEmpty().sorted(), releaseYear = releaseYears.yearFor(placements[it.id].orEmpty()))
    }
    val trackIndex = trackList.withIndex().associate { (i, t) -> t.id to i }

    val seedEditions = editions.map { (year, chart) ->
        val times = chart.positions.map { (it.broadcastUnixTime ?: 0L) / 1000 }
        val start = times.filter { it > 0 }.minOrNull()
        SeedEdition(
            year = year,
            slug = chart.slug ?: slugs.first { it.first == year }.second,
            chartDate = chart.chartDate,
            tracks = canonicalByYear.getValue(year).map { trackIndex.getValue(it) },
            plannedStart = start,
            plannedOffsets = start?.let { s -> times.map { if (it > 0) (it - s).toInt() else -1 } },
        )
    }

    // The build date, or one more than the bundled version when rebuilt on the same day: the app
    // only re-imports when the number goes up.
    val versionFile = File(output.parentFile, "version.txt")
    val previousVersion = versionFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
    val seed = Seed(
        version = maxOf(LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE).toInt(), previousVersion + 1),
        generatedAt = Instant.now().toString(),
        editions = seedEditions,
        tracks = trackList,
    )
    output.parentFile.mkdirs()
    GZIPOutputStream(output.outputStream()).bufferedWriter().use { it.write(NpoJson.encodeToString(seed)) }
    // Tiny companion file so the app can skip decoding the seed when it is already imported.
    versionFile.writeText(seed.version.toString())

    // Sanity report
    val perEdition = seedEditions.map { e -> e.tracks.size - e.tracks.toSet().size }
    if (perEdition.any { it > 0 }) problems += "duplicate tracks within an edition: $perEdition"
    val bohemian = trackList.firstOrNull { it.slug == "queen/bohemian-rhapsody" }
    val bohemianCount = bohemian?.let { b -> seedEditions.count { e -> trackIndex.getValue(b.id) in e.tracks } }
    println()
    println("Tracks: ${trackList.size} (with >1 NPO id: ${trackList.count { it.npoIds.size > 1 }})")
    println(
        "Release years: ${trackList.count { it.releaseYear != null }} of ${trackList.size} songs " +
            "(Wikipedia \"${ReleaseYears.PAGE}\", revision $revision, CC BY-SA 4.0)",
    )
    println("Editions with schedule: ${seedEditions.filter { it.plannedStart != null }.map { it.year }}")
    println("Bohemian Rhapsody appears in $bohemianCount of ${seedEditions.size} editions")
    println("Wrote ${output.path} (${output.length() / 1024} KiB, seed version ${seed.version})")
    if (problems.isNotEmpty()) {
        println("PROBLEMS:"); problems.forEach { println(" - $it") }
    }
}

/** Returns the cached body for [name], fetching [url] politely on a cache miss. */
private fun cached(name: String, url: String): String {
    val file = File(cacheDir, name)
    if (file.exists()) return file.readText()
    val wait = lastRequestAt + REQUEST_INTERVAL_MS - System.currentTimeMillis()
    if (wait > 0) Thread.sleep(wait)
    lastRequestAt = System.currentTimeMillis()
    println("GET $url")
    val request = HttpRequest.newBuilder(URI(url))
        .header("User-Agent", "Top2000-Android-seedtool/0.1")
        .header("Accept-Encoding", "gzip")
        .timeout(Duration.ofSeconds(60))
        .build()
    val response = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
    val stream = if (response.headers().firstValue("Content-Encoding").orElse("") == "gzip") {
        GZIPInputStream(response.body())
    } else {
        response.body()
    }
    val body = stream.bufferedReader().use { it.readText() }
    check(response.statusCode() == 200) { "HTTP ${response.statusCode()} for $url" }
    file.parentFile.mkdirs()
    file.writeText(body)
    return body
}
