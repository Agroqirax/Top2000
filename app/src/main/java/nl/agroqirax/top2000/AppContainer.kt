package nl.agroqirax.top2000

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.data.AppClock
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.net.NpoClient
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import nl.agroqirax.top2000.data.repo.EditionRepository
import nl.agroqirax.top2000.data.repo.SeedImporter
import nl.agroqirax.top2000.sync.EditionSyncWorker
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Manual dependency container (no DI framework: fewer annotation processors, faster builds). */
class AppContainer(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val clock = AppClock()
    val settings = SettingsRepository(app)
    val db: AppDatabase = AppDatabase.build(app)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    val npo = NpoClient(http)
    private val seedImporter = SeedImporter(app, db, settings)
    val editions = EditionRepository(app, db, npo, settings, clock)

    private val _ready = MutableStateFlow(false)

    /** True once the bundled seed is in the database. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    suspend fun awaitReady() {
        ready.first { it }
    }

    fun start() {
        scope.launch {
            settings.settings.collect { clock.offsetSeconds = if (BuildConfig.DEBUG) it.timeTravelOffset else 0L }
        }
        scope.launch {
            val seeded = runCatching { seedImporter.importIfNeeded() }
                .onFailure { Log.e(TAG, "Seed import failed", it) }
            if (seeded.getOrNull() == true) {
                runCatching { editions.reimportStored() }.onFailure { Log.e(TAG, "Re-import failed", it) }
            }
            _ready.value = true
            // Without the seed the database is empty; don't let sync try to fill it from NPO.
            if (seeded.isSuccess) editions.syncIfStale()
        }
        EditionSyncWorker.schedule(app)
    }

    private companion object {
        const val TAG = "AppContainer"
        val USER_AGENT = "Top2000-Android/${BuildConfig.VERSION_NAME}"
    }
}
