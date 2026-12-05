package nl.agroqirax.top2000.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.agroqirax.top2000.core.npo.MiniplayerResponse
import nl.agroqirax.top2000.core.npo.NpoJson
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

sealed interface ChartFetch {
    data class Ok(val body: String, val etag: String?) : ChartFetch
    data object NotModified : ChartFetch
    data object NotFound : ChartFetch
}

/**
 * The few NPO endpoints we use. Request volume is kept tiny on purpose: finished editions
 * ship with the app, charts are fetched with ETags, and now-playing is only polled while
 * something is visible.
 */
class NpoClient(private val http: OkHttpClient) {

    suspend fun chart(slug: String, etag: String?): ChartFetch = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$BASE/api/charts/$slug")
            .apply { if (etag != null) header("If-None-Match", etag) }
            .build()
        http.newCall(request).execute().use { response ->
            when {
                response.code == 304 -> ChartFetch.NotModified
                // NPO answers unknown slugs with HTTP 500 {"error":true}.
                response.code == 404 || response.code == 500 -> ChartFetch.NotFound
                !response.isSuccessful -> throw IOException("HTTP ${response.code} for chart $slug")
                else -> ChartFetch.Ok(response.body.string(), response.header("ETag"))
            }
        }
    }

    /** The /top2000 page; its year dropdown lists every edition slug. */
    suspend fun top2000Page(): String = get("$BASE/top2000")

    /** An NPO song page (`/muziek/nummers/…`), or null when it no longer exists. */
    suspend fun songPage(path: String): String? = withContext(Dispatchers.IO) {
        require(path.startsWith("/muziek/nummers/")) { "Not a song page: $path" }
        http.newCall(Request.Builder().url(BASE + path).build()).execute().use { response ->
            when {
                response.code == 404 || response.code == 410 -> null
                !response.isSuccessful -> throw IOException("HTTP ${response.code} for $path")
                else -> response.body.string()
            }
        }
    }

    suspend fun miniplayer(): MiniplayerResponse =
        NpoJson.decodeFromString(get("$BASE/api/miniplayer/info?channel=npo-radio-2"))

    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            response.body.string()
        }
    }

    companion object {
        const val BASE = "https://www.nporadio2.nl"
    }
}
