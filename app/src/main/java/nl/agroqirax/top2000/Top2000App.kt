package nl.agroqirax.top2000

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade

class Top2000App : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start()
    }

    /**
     * Covers come straight from the URLs in NPO's chart data (mostly NPO's BunnyCDN, some Spotify
     * and Deezer). The disk cache keeps them across launches; the CDNs allow 30 days to 6 months.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http })) }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("covers"))
                    .maxSizeBytes(COVER_CACHE_BYTES)
                    .build()
            }
            .crossfade(true)
            .build()

    private companion object {
        /** ~2000 small covers at ~7 KB plus a few hundred large ones. */
        const val COVER_CACHE_BYTES = 100L * 1024 * 1024
    }
}

val Context.container: AppContainer get() = (applicationContext as Top2000App).container
