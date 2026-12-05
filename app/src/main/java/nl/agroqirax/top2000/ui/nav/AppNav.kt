package nl.agroqirax.top2000.ui.nav

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.links.DeepLink
import nl.agroqirax.top2000.core.links.DeepLinks
import nl.agroqirax.top2000.ui.artist.ArtistScreen
import nl.agroqirax.top2000.ui.compare.CompareScreen
import nl.agroqirax.top2000.ui.importer.ImportScreen
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.components.LocalBottomOverlay
import nl.agroqirax.top2000.ui.favorites.FavoritesScreen
import nl.agroqirax.top2000.ui.list.ListFilter
import nl.agroqirax.top2000.ui.list.TimelineScreen
import nl.agroqirax.top2000.ui.live.LiveScreen
import nl.agroqirax.top2000.ui.player.MiniPlayer
import nl.agroqirax.top2000.ui.player.NowPlayingSheet
import nl.agroqirax.top2000.ui.player.PlayerViewModel
import nl.agroqirax.top2000.ui.search.SearchScreen
import nl.agroqirax.top2000.ui.settings.SettingsScreen
import nl.agroqirax.top2000.ui.debug.DebugScreen
import nl.agroqirax.top2000.ui.song.SongScreen
import nl.agroqirax.top2000.ui.stats.StatsScreen
import nl.agroqirax.top2000.ui.votes.VoteListScreen

@Serializable data object LiveRoute : NavKey
@Serializable data object ListRoute : NavKey
@Serializable data object FavoritesRoute : NavKey
@Serializable data object StatsRoute : NavKey
@Serializable data object SettingsRoute : NavKey
@Serializable data class SearchRoute(val query: String = "") : NavKey
@Serializable data class SongRoute(val trackId: String) : NavKey
@Serializable data class ArtistRoute(val name: String) : NavKey
@Serializable data class CompareRoute(val trackIds: List<String>) : NavKey

/** One edition's list with a filter on, opened from a Stats tile (e.g. its re-entries). */
@Serializable data class FilteredListRoute(val year: Int, val filter: ListFilter) : NavKey

/** A vote list someone shared from npo.nl (see [DeepLink.Votes]). */
@Serializable data class VotesRoute(val round: String, val id: String) : NavKey
@Serializable data object ImportRoute : NavKey
@Serializable data object DebugRoute : NavKey

/** Something the app was opened for, e.g. from a notification or a link. */
sealed interface LaunchRequest {
    data class Song(val trackId: String) : LaunchRequest
    data object List : LaunchRequest
    /** A tapped nporadio2.nl [url]; [startedApp] when the app was opened just for it. */
    data class Link(val link: DeepLink, val url: String, val startedApp: Boolean) : LaunchRequest
}

private enum class Tab(val route: NavKey, @param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    LIVE(LiveRoute, R.drawable.ic_radio, R.string.nav_live),
    LIST(ListRoute, R.drawable.ic_list, R.string.nav_list),
    FAVORITES(FavoritesRoute, R.drawable.ic_favorite, R.string.nav_favorites),
    STATS(StatsRoute, R.drawable.ic_stats, R.string.nav_stats),
}

/** The tab whose root is deepest in the back stack (Live is always at the bottom). */
private fun NavBackStack<NavKey>.currentTab(): Tab =
    lastOrNull { key -> Tab.entries.any { it.route == key } }?.let { key -> Tab.entries.first { it.route == key } } ?: Tab.LIVE

/** Switch tabs: the stack becomes [Live] or [Live, tab]. */
private fun NavBackStack<NavKey>.selectTab(tab: Tab) {
    if (size > 1) subList(1, size).clear()
    if (isEmpty()) add(LiveRoute)
    if (tab != Tab.LIVE) add(tab.route)
}

@Composable
fun AppNav(
    launchRequest: LaunchRequest? = null,
    onLaunchHandled: () -> Unit = {},
    /** A link the app claims but can't show: it should go to the browser. */
    onLinkNotInApp: (LaunchRequest.Link) -> Unit = {},
) {
    val context = LocalContext.current
    val ready by context.container.ready.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(LiveRoute)
    val current = backStack.currentTab()
    val playerVm: PlayerViewModel = viewModel { PlayerViewModel(context.container) }
    val player by playerVm.state.collectAsStateWithLifecycle()
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    /** Edition the Stats tab should show once (from a stijgers-en-dalers link). */
    var statsYear by rememberSaveable { mutableStateOf<Int?>(null) }
    NotificationPermissionPrompt()
    LaunchedEffect(launchRequest, ready) {
        if (launchRequest == null || !ready) return@LaunchedEffect
        fun push(route: NavKey) {
            if (backStack.lastOrNull()?.let { it::class } == route::class) backStack.removeAt(backStack.lastIndex)
            backStack.add(route)
        }
        when (launchRequest) {
            is LaunchRequest.Song -> push(SongRoute(launchRequest.trackId))
            LaunchRequest.List -> backStack.selectTab(Tab.LIST)
            is LaunchRequest.Link -> when (val link = launchRequest.link) {
                DeepLink.List -> backStack.selectTab(Tab.LIST)
                is DeepLink.Stats -> {
                    statsYear = link.year
                    backStack.selectTab(Tab.STATS)
                }
                // Unknown slugs (a song the seed doesn't know yet) fall back to a search.
                is DeepLink.Song -> push(
                    context.container.db.tracks().bySlug(link.slug)?.let { SongRoute(it.id) }
                        ?: SearchRoute(DeepLinks.slugWords(link.slug)),
                )
                is DeepLink.Artist -> push(
                    context.container.db.tracks().artistForSlug(link.slug)?.let { ArtistRoute(it) }
                        ?: SearchRoute(DeepLinks.slugWords(link.slug)),
                )
                // Every song on Radio 2 has such a page: ones never in the Top 2000 go to the browser.
                is DeepLink.NpoSong -> {
                    val trackId = context.container.db.tracks().trackIdForNpoId(link.npoId)
                    if (trackId == null) {
                        onLinkNotInApp(launchRequest)
                        onLaunchHandled()
                        return@LaunchedEffect
                    }
                    push(SongRoute(trackId))
                }
                is DeepLink.Votes -> push(VotesRoute(link.round, link.id))
            }
        }
        nowPlayingOpen = false
        onLaunchHandled()
    }

    NavigationSuiteScaffold(
        navigationItems = {
            Tab.entries.forEach { tab ->
                val selected = tab == current
                NavigationSuiteItem(
                    selected = selected,
                    onClick = { backStack.selectTab(tab) },
                    icon = {
                        AppIcon(
                            if (tab == Tab.FAVORITES && selected) R.drawable.ic_favorite_filled else tab.icon,
                            null,
                        )
                    },
                    label = { Text(stringResource(tab.label)) },
                )
            }
        },
    ) {
        if (!ready) {
            Preparing()
            return@NavigationSuiteScaffold
        }
        val openSong: (String) -> Unit = { id ->
            // Replace an open song instead of stacking songs endlessly next to a list.
            if (backStack.lastOrNull() is SongRoute) backStack.removeAt(backStack.lastIndex)
            backStack.add(SongRoute(id))
        }
        val openSearch: () -> Unit = { if (backStack.lastOrNull() !is SearchRoute) backStack.add(SearchRoute()) }
        val openArtist: (String) -> Unit = { name ->
            if (backStack.lastOrNull() != ArtistRoute(name)) backStack.add(ArtistRoute(name))
        }
        val openCompare: (List<String>) -> Unit = { ids ->
            if (backStack.lastOrNull() is CompareRoute) backStack.removeAt(backStack.lastIndex)
            backStack.add(CompareRoute(ids))
        }
        val openSettings: () -> Unit = { if (backStack.lastOrNull() != SettingsRoute) backStack.add(SettingsRoute) }
        val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
        val placeholder = ListDetailSceneStrategy.listPane(
            detailPlaceholder = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(R.drawable.ic_music_note, stringResource(R.string.detail_placeholder_title), stringResource(R.string.detail_placeholder_body))
                }
            },
        )

        // The mini player floats over the screens; they pad their content by its height so
        // lists scroll behind it but can still bring their last item above it.
        val density = LocalDensity.current
        var overlay by remember { mutableStateOf(0.dp) }
        Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomOverlay provides overlay) {
        NavDisplay(
            backStack = backStack,
            onBack = back,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                rememberViewModelStoreNavEntryDecorator<NavKey>(),
            ),
            sceneStrategies = listOf(rememberListDetailSceneStrategy<NavKey>()),
            entryProvider = entryProvider {
                entry<LiveRoute>(metadata = placeholder) {
                    LiveScreen(onOpenSong = openSong, onOpenSearch = openSearch, onOpenSettings = openSettings)
                }
                entry<ListRoute>(metadata = placeholder) {
                    TimelineScreen(onOpenSong = openSong)
                }
                entry<FavoritesRoute>(metadata = placeholder) {
                    FavoritesScreen(
                        onOpenSong = openSong,
                        onOpenSearch = openSearch,
                        onImport = { if (backStack.lastOrNull() != ImportRoute) backStack.add(ImportRoute) },
                    )
                }
                entry<StatsRoute>(metadata = placeholder) {
                    StatsScreen(
                        onOpenSong = openSong,
                        onOpenArtist = openArtist,
                        onOpenSearch = openSearch,
                        requestedYear = statsYear,
                        onRequestedYearShown = { statsYear = null },
                        onOpenList = { year, filter ->
                            val route = FilteredListRoute(year, filter)
                            if (backStack.lastOrNull() != route) backStack.add(route)
                        },
                    )
                }
                entry<VotesRoute>(metadata = placeholder) { route ->
                    VoteListScreen(DeepLink.Votes(route.round, route.id), onOpenSong = openSong, onBack = back)
                }
                entry<FilteredListRoute>(metadata = placeholder) { route ->
                    TimelineScreen(onOpenSong = openSong, initialYear = route.year, initialFilter = route.filter, onBack = back)
                }
                entry<SearchRoute>(metadata = placeholder) { route ->
                    SearchScreen(onOpenSong = openSong, onBack = back, initialQuery = route.query)
                }
                entry<ArtistRoute>(metadata = placeholder) { route ->
                    ArtistScreen(route.name, onOpenSong = openSong, onCompare = openCompare, onBack = back)
                }
                entry<CompareRoute>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                    CompareScreen(route.trackIds, onOpenSong = openSong, onBack = back)
                }
                entry<ImportRoute> {
                    ImportScreen(onBack = back)
                }
                entry<SettingsRoute> {
                    SettingsScreen(
                        onBack = back,
                        onOpenDebug = { if (backStack.lastOrNull() != DebugRoute) backStack.add(DebugRoute) },
                    )
                }
                entry<DebugRoute> {
                    DebugScreen(onBack = back)
                }
                entry<SongRoute>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                    SongScreen(
                        route.trackId,
                        onBack = back,
                        onOpenArtist = openArtist,
                        onCompare = { openCompare(listOf(route.trackId)) },
                    )
                }
            },
        )
        }
        Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
            MiniPlayer(
                state = player,
                now = playerVm::now,
                onToggle = playerVm::toggle,
                onOpen = { nowPlayingOpen = true },
                modifier = Modifier.onSizeChanged { overlay = with(density) { it.height.toDp() } },
            )
        }
        }
        if (nowPlayingOpen) {
            NowPlayingSheet(
                state = player,
                now = playerVm::now,
                onToggle = playerVm::toggle,
                onToggleFavorite = playerVm::toggleFavorite,
                onToggleRowFavorite = playerVm::toggleFavorite,
                onOpenSong = { nowPlayingOpen = false; openSong(it) },
                onDismiss = { nowPlayingOpen = false },
                onPlayAudio = playerVm::play,
            )
        }
    }
}

/**
 * Android 13+ asks before an app may notify. Ask once, at the moment it starts to matter: when
 * the first song is marked as favourite.
 */
@Composable
private fun NotificationPermissionPrompt() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val container = context.container
        if (container.settings.askedNotificationPermission()) return@LaunchedEffect
        container.db.favorites().observeCount().first { it > 0 }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            container.settings.setAskedNotificationPermission()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun Preparing() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LoadingIndicator()
            Text(stringResource(R.string.preparing), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
