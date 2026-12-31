package nl.agroqirax.top2000

import nl.agroqirax.top2000.data.live.LiveStreams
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
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import nl.agroqirax.top2000.data.AppClock
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import nl.agroqirax.top2000.core.text.ArtistCredits
import nl.agroqirax.top2000.data.live.NowPlayingRepository
import nl.agroqirax.top2000.notify.FavoriteAlarms
import nl.agroqirax.top2000.notify.Notifications
import nl.agroqirax.top2000.notify.VotingReminders
import nl.agroqirax.top2000.widget.WidgetUpdater
import nl.agroqirax.top2000.playback.AdMute
import nl.agroqirax.top2000.playback.PlayerConnection
import nl.agroqirax.top2000.data.covers.CoverRepository
import nl.agroqirax.top2000.data.db.AppDatabase
import nl.agroqirax.top2000.data.net.NpoClient
import nl.agroqirax.top2000.data.prefs.SettingsRepository
import nl.agroqirax.top2000.data.lyrics.LyricsRepository
import nl.agroqirax.top2000.data.repo.EditionRepository
import nl.agroqirax.top2000.data.repo.TrackDetailsRepository
import nl.agroqirax.top2000.data.repo.SeedImporter
import nl.agroqirax.top2000.data.repo.TrackLookup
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
            val request = chain.request()
            val agent = if (request.url.host in CONTACT_HOSTS) CONTACT_USER_AGENT else USER_AGENT
            chain.proceed(request.newBuilder().header("User-Agent", agent).build())
        }
        .build()

    val npo = NpoClient(http)
    val covers = CoverRepository(db, http, clock)
    private val seedImporter = SeedImporter(app, db, settings)
    val notifications = Notifications(app, clock, covers)
    val editions = EditionRepository(app, db, npo, settings, clock) { year ->
        notifications.newList(year, db.favorites().countIn(year))
    }
    val alarms = FavoriteAlarms(app, db, settings, clock, notifications)
    val voting = VotingReminders(app, npo, settings, clock, notifications)
    val nowPlaying = NowPlayingRepository(db, npo, covers, clock, scope, TrackLookup(db))
    val trackDetails = TrackDetailsRepository(db, npo, clock)

    /** Splits credits into their artists; rebuilt when a new edition brings new credits. */
    val artistCredits: Flow<ArtistCredits> = db.tracks().observeArtists()
        .distinctUntilChanged()
        .map(::ArtistCredits)
        .flowOn(Dispatchers.Default)
        .shareIn(scope, SharingStarted.WhileSubscribed(60_000), replay = 1)
    val lyrics = LyricsRepository(http)
    val liveStreams = LiveStreams(npo, clock)
    val adMute = AdMute(settings, scope, nowPlaying.plays)

    val player = PlayerConnection(app)
    val widgets = WidgetUpdater(app, db, settings, nowPlaying, clock)

    private val _ready = MutableStateFlow(false)

    /** True once the bundled seed is in the database. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    suspend fun awaitReady() {
        ready.first { it }
    }

    @OptIn(FlowPreview::class)
    fun start() {
        notifications.createChannels()
        scope.launch { if (settings.takeFavoritesTurnedOff()) notifications.turnOffFavorites() }
        scope.launch {
            settings.settings.collect { clock.offsetSeconds = it.timeTravelOffset }
        }
        scope.launch {
            val seeded = runCatching { seedImporter.importIfNeeded() }
                .onFailure { Log.e(TAG, "Seed import failed", it) }
            if (seeded.getOrNull() == true) {
                runCatching { editions.reimportStored() }.onFailure { Log.e(TAG, "Re-import failed", it) }
            }
            _ready.value = true
            // Re-plan favourite alerts whenever what they depend on changes.
            launch {
                combine(
                    db.favorites().observeIds(),
                    db.editions().observeLatest(),
                    settings.settings.map { it.leadMinutes to it.timeTravelOffset }.distinctUntilChanged(),
                ) { _, _, _ -> }
                    .debounce(1_000)
                    .collect { runCatching { alarms.reschedule() }.onFailure { Log.e(TAG, "Alarm scheduling failed", it) } }
            }
            launch { runCatching { widgets.publishPreviews() }.onFailure { Log.w(TAG, "Widget previews failed", it) } }
            // Without the seed the database is empty; don't let sync try to fill it from NPO.
            if (seeded.isSuccess) editions.syncIfStale()
        }
        EditionSyncWorker.schedule(app)
        widgets.start(scope)
        // Now-playing is only polled while something is visible (or the stream plays).
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                nowPlaying.foreground.value = true
            }

            override fun onStop(owner: LifecycleOwner) {
                nowPlaying.foreground.value = false
            }
        })
    }

    companion object {
        private const val TAG = "AppContainer"

        /** Generic on purpose: no device or user details. */
        const val USER_AGENT = "Top2000-Android/${BuildConfig.VERSION_NAME}"

        /** For open services that ask apps to say where to reach their makers (LRCLIB): the project page. */
        const val CONTACT_USER_AGENT = "$USER_AGENT ( https://github.com/Agroqirax/Top2000 )"
        private val CONTACT_HOSTS = setOf("lrclib.net")
    }
}
