package nl.agroqirax.top2000.ui.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.ui.components.AppIcon
import nl.agroqirax.top2000.ui.components.EmptyState
import nl.agroqirax.top2000.ui.favorites.FavoritesScreen
import nl.agroqirax.top2000.ui.list.TimelineScreen
import nl.agroqirax.top2000.ui.live.LiveScreen
import nl.agroqirax.top2000.ui.search.SearchScreen
import nl.agroqirax.top2000.ui.settings.SettingsScreen
import nl.agroqirax.top2000.ui.song.SongScreen
import nl.agroqirax.top2000.ui.stats.StatsScreen

@Serializable data object LiveRoute : NavKey
@Serializable data object ListRoute : NavKey
@Serializable data object FavoritesRoute : NavKey
@Serializable data object StatsRoute : NavKey
@Serializable data object SettingsRoute : NavKey
@Serializable data object SearchRoute : NavKey
@Serializable data class SongRoute(val trackId: String) : NavKey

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
fun AppNav() {
    val context = LocalContext.current
    val ready by context.container.ready.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(LiveRoute)
    val current = backStack.currentTab()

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
        val openSearch: () -> Unit = { if (backStack.lastOrNull() != SearchRoute) backStack.add(SearchRoute) }
        val openSettings: () -> Unit = { if (backStack.lastOrNull() != SettingsRoute) backStack.add(SettingsRoute) }
        val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
        val placeholder = ListDetailSceneStrategy.listPane(
            detailPlaceholder = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(R.drawable.ic_music_note, stringResource(R.string.detail_placeholder_title), stringResource(R.string.detail_placeholder_body))
                }
            },
        )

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
                    FavoritesScreen(onOpenSong = openSong, onOpenSearch = openSearch)
                }
                entry<StatsRoute>(metadata = placeholder) {
                    StatsScreen(onOpenSong = openSong, onOpenSearch = openSearch)
                }
                entry<SearchRoute>(metadata = placeholder) {
                    SearchScreen(onOpenSong = openSong, onBack = back)
                }
                entry<SettingsRoute> {
                    SettingsScreen(onBack = back)
                }
                entry<SongRoute>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                    SongScreen(route.trackId, onBack = back)
                }
            },
        )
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
