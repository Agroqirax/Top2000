package nl.agroqirax.top2000.ui.nav

import nl.agroqirax.top2000.ui.search.SearchPreset
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.adaptive.layout.PaneExpansionState
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.navigation3.runtime.NavEntryDecorator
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
import nl.agroqirax.top2000.ui.player.LivingRoom
import nl.agroqirax.top2000.ui.player.MiniPlayer
import nl.agroqirax.top2000.ui.player.LyricsScreen
import nl.agroqirax.top2000.ui.player.LyricsViewModel
import nl.agroqirax.top2000.ui.player.PlayerActions
import nl.agroqirax.top2000.ui.player.rememberVisualRadio
import nl.agroqirax.top2000.ui.components.blockFocusWhen
import nl.agroqirax.top2000.ui.components.isTv
import nl.agroqirax.top2000.ui.player.PlayerViewModel
import nl.agroqirax.top2000.ui.search.SearchScreen
import nl.agroqirax.top2000.ui.settings.SettingsScreen
import nl.agroqirax.top2000.ui.debug.DebugScreen
import nl.agroqirax.top2000.ui.song.SongScreen
import nl.agroqirax.top2000.ui.stats.StatsScreen
import nl.agroqirax.top2000.ui.votes.VoteListScreen
import nl.agroqirax.top2000.ui.share.ShareScreen
import nl.agroqirax.top2000.data.share.ShareTarget

@Serializable data object LiveRoute : NavKey
@Serializable data object ListRoute : NavKey
@Serializable data object FavoritesRoute : NavKey
@Serializable data object StatsRoute : NavKey
@Serializable data object SettingsRoute : NavKey
/** The search, starting with chips set for where it's opened from (see [SearchPreset]). */
@Serializable data class SearchRoute(
    val query: String = "",
    val year: Int? = null,
    val filter: ListFilter = ListFilter.ALL,
    val inEdition: Boolean = false,
) : NavKey
@Serializable data class SongRoute(val trackId: String) : NavKey
@Serializable data class ArtistRoute(val name: String) : NavKey
@Serializable data class CompareRoute(val trackIds: List<String>) : NavKey

/** One edition's list with a filter on, opened from a Stats tile (e.g. its re-entries). */

/** A vote list someone shared from npo.nl (see [DeepLink.Votes]). */
@Serializable data class VotesRoute(val round: String, val id: String) : NavKey
/** The playlist import, reading [uri] (a file shared to the app) right away if given. */
@Serializable data class ImportRoute(val uri: String? = null) : NavKey

/** A song or artist shared to the app as a link or a line of text, being looked up (see ShareScreen). */
@Serializable data class ShareRoute(val text: String, val subject: String? = null) : NavKey
@Serializable data object DebugRoute : NavKey

/** Something the app was opened for, e.g. from a notification or a link. */
sealed interface LaunchRequest {
    data class Song(val trackId: String) : LaunchRequest
    data object List : LaunchRequest
    /** The player: the Live page, or living-room mode on a TV. */
    data object Player : LaunchRequest
    /**
     * A tapped nporadio2.nl [url]; [startedApp] when the app was opened just for it. [shared]
     * when it came through the share sheet rather than as a link the app opens.
     */
    data class Link(val link: DeepLink, val url: String, val startedApp: Boolean, val shared: Boolean = false) : LaunchRequest
    /** A song link or name shared to the app. */
    data class Share(val text: String, val subject: String?) : LaunchRequest
    /** A playlist file (a content URI) shared to the app, or opened with it. */
    data class Import(val uri: String) : LaunchRequest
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
    val tv = isTv()
    // One for the Live page, the full-screen lyrics and living-room mode; it only loads while shown.
    val lyrics: LyricsViewModel = viewModel { LyricsViewModel(context.container) }
    val wide = calculatePaneScaffoldDirective(currentWindowAdaptiveInfoV2()).maxHorizontalPartitions > 1
    // On a TV the app opens in living-room mode, which is its player there too: Back from it goes
    // to the rest of the app, and Back from there leaves (as from any TV app's start screen).
    var overlay by rememberSaveable { mutableStateOf(if (tv) Overlay.LIVING_ROOM else Overlay.NONE) }
    // The Live page is the player: on screen, there's no mini player. Beside a song it still is.
    val liveShown = if (wide) backStack.lastOrNull { !it.isDetail } == LiveRoute else backStack.lastOrNull() == LiveRoute
    val openPlayer: () -> Unit = {
        if (tv) {
            overlay = Overlay.LIVING_ROOM
        } else {
            overlay = Overlay.NONE
            backStack.selectTab(Tab.LIVE)
        }
    }
    // Shared by the Live page and what goes over it, so switching between them keeps the video.
    val video = rememberVisualRadio(onHandOver = playerVm::play)
    val videoShown = liveShown || overlay != Overlay.NONE
    LaunchedEffect(videoShown) {
        // Leaving the player switches the visual radio back to the audio stream (if it played).
        if (!videoShown && video.on) video.switchToAudio(playerVm::play)
    }
    /** Edition the Stats tab should show once (from a stijgers-en-dalers link). */
    var statsYear by rememberSaveable { mutableStateOf<Int?>(null) }
    NotificationPermissionPrompt()
    LaunchedEffect(launchRequest, ready) {
        if (launchRequest == LaunchRequest.Player) {
            // Needs no data, so it doesn't wait for [ready].
            openPlayer()
            onLaunchHandled()
            return@LaunchedEffect
        }
        if (launchRequest == null || !ready) return@LaunchedEffect
        fun push(route: NavKey) {
            if (backStack.lastOrNull()?.let { it::class } == route::class) backStack.removeAt(backStack.lastIndex)
            backStack.add(route)
        }
        when (launchRequest) {
            is LaunchRequest.Song -> push(SongRoute(launchRequest.trackId))
            is LaunchRequest.Share -> push(ShareRoute(launchRequest.text, launchRequest.subject))
            is LaunchRequest.Import -> push(ImportRoute(launchRequest.uri))
            LaunchRequest.List -> backStack.selectTab(Tab.LIST)
            LaunchRequest.Player -> Unit // handled above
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
        overlay = Overlay.NONE
        onLaunchHandled()
    }

    val openSong: (String) -> Unit = { id ->
        // Replace an open song instead of stacking songs endlessly next to a list.
        if (backStack.lastOrNull() is SongRoute) backStack.removeAt(backStack.lastIndex)
        backStack.add(SongRoute(id))
    }
    val openArtist: (String) -> Unit = { name ->
        if (backStack.lastOrNull() != ArtistRoute(name)) backStack.add(ArtistRoute(name))
    }
    val actions = remember(playerVm, backStack) {
        PlayerActions(
            toggle = playerVm::toggle,
            toggleFavorite = { playerVm.toggleFavorite() },
            openSong = { id ->
                overlay = Overlay.NONE
                openSong(id)
            },
            openArtist = { name ->
                overlay = Overlay.NONE
                openArtist(name)
            },
            playAudio = playerVm::play,
        )
    }

    // Wide windows show panes as cards on a tinted background, with a handle to resize them.
    val directive = calculatePaneScaffoldDirective(currentWindowAdaptiveInfoV2())
    val paneCard = Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface)
    val cardDecorator = remember(wide, paneCard) {
        NavEntryDecorator<NavKey> { entry ->
            Box(if (wide) paneCard else Modifier) { entry.Content() }
        }
    }
    val minPaneWidth = with(LocalDensity.current) { MIN_PANE_WIDTH.toPx() }
    val spacer = with(LocalDensity.current) { directive.horizontalPartitionSpacerSize.toPx() }
    val divider = remember { DividerLimits() }.apply { this.minPaneWidth = minPaneWidth; this.spacer = spacer }
    val paneExpansion = rememberPaneExpansionState(consumeDragDelta = divider::consume)
    val listDetail = rememberListDetailSceneStrategy<NavKey>(
        directive = directive,
        paneExpansionState = paneExpansion,
        paneExpansionDragHandle = { state ->
            val interaction = remember { MutableInteractionSource() }
            val resize = remember { PointerIcon(android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW) }
            // The whole gap between the panes drags, top to bottom, with a resize cursor for a mouse.
            // Only the gap: wider, it would take touches from the panes' edges (the fast scroller).
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(directive.horizontalPartitionSpacerSize)
                    .onGloballyPositioned { divider.placed(it, state) }
                    .paneExpansionDraggable(state, directive.horizontalPartitionSpacerSize, interaction)
                    .pointerHoverIcon(resize),
                contentAlignment = Alignment.Center,
            ) {
                // The handle itself keeps a full-size touch target, reaching over the panes' edges
                // as before; hidden from accessibility, which the gap already covers.
                VerticalDragHandle(
                    modifier = Modifier
                        .requiredWidth(LocalMinimumInteractiveComponentSize.current)
                        .paneExpansionDraggable(
                            state,
                            LocalMinimumInteractiveComponentSize.current,
                            interaction,
                            semanticsProperties = { hideFromAccessibility() },
                        )
                        .pointerHoverIcon(resize),
                    interactionSource = interaction,
                )
            }
        },
    )

    val appBackground = if (wide) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(appBackground)) {
    NavigationSuiteScaffold(
        modifier = Modifier
            .blockFocusWhen(overlay != Overlay.NONE),
        containerColor = appBackground,
        navigationSuiteColors = NavigationSuiteDefaults.colors(
            wideNavigationRailColors = WideNavigationRailDefaults.colors(containerColor = Color.Transparent),
            navigationRailContainerColor = Color.Transparent,
        ),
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
        val search: (SearchRoute) -> Unit = { if (backStack.lastOrNull() !is SearchRoute) backStack.add(it) }
        val openSearch: () -> Unit = { search(SearchRoute()) }
        val openCompare: (List<String>) -> Unit = { ids ->
            if (backStack.lastOrNull() is CompareRoute) backStack.removeAt(backStack.lastIndex)
            backStack.add(CompareRoute(ids))
        }
        val openSettings: () -> Unit = { if (backStack.lastOrNull() != SettingsRoute) backStack.add(SettingsRoute) }
        val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
        val placeholder = ListDetailSceneStrategy.listPane(
            detailPlaceholder = {
                Box(if (wide) paneCard else Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(R.drawable.ic_music_note, stringResource(R.string.detail_placeholder_title), stringResource(R.string.detail_placeholder_body))
                }
            },
        )

        // The mini player floats over the screens; they pad their content by its height so
        // lists scroll behind it but can still bring their last item above it.
        val density = LocalDensity.current
        var miniPlayerHeight by remember { mutableStateOf(0.dp) }
        Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomOverlay provides if (liveShown) 0.dp else miniPlayerHeight) {
        NavDisplay(
            backStack = backStack,
            onBack = back,
            // Cards get a margin; inside them, screens don't pad for the system bars again.
            modifier = if (wide) {
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                    .padding(top = 8.dp, bottom = 8.dp, end = 8.dp)
            } else {
                Modifier
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                rememberViewModelStoreNavEntryDecorator<NavKey>(),
                cardDecorator,
            ),
            sceneStrategies = listOf(listDetail),
            entryProvider = entryProvider {
                // On its own the player has the whole window; a song opens beside it.
                entry<LiveRoute>(metadata = if (backStack.lastOrNull() == LiveRoute) emptyMap<String, Any>() else placeholder) {
                    LiveScreen(
                        player = player,
                        now = playerVm::now,
                        video = video,
                        videoElsewhere = overlay != Overlay.NONE,
                        actions = actions,
                        lyrics = lyrics,
                        onOpenLyrics = { overlay = Overlay.LYRICS },
                        onLivingRoom = { overlay = Overlay.LIVING_ROOM },
                        onOpenList = { backStack.selectTab(Tab.LIST) },
                        onOpenSearch = openSearch,
                        onOpenSettings = openSettings,
                    )
                }
                entry<ListRoute>(metadata = placeholder) {
                    TimelineScreen(onOpenSong = openSong, onOpenSearch = { year, filter -> search(SearchRoute(year = year, filter = filter, inEdition = true)) })
                }
                entry<FavoritesRoute>(metadata = placeholder) {
                    FavoritesScreen(
                        onOpenSong = openSong,
                        onOpenSearch = { search(SearchRoute(filter = ListFilter.FAVORITES)) },
                        onImport = { if (backStack.lastOrNull() !is ImportRoute) backStack.add(ImportRoute()) },
                    )
                }
                entry<StatsRoute>(metadata = placeholder) {
                    StatsScreen(
                        onOpenSong = openSong,
                        onOpenArtist = openArtist,
                        onOpenSearch = openSearch,
                        requestedYear = statsYear,
                        onRequestedYearShown = { statsYear = null },
                        onOpenList = { year, filter -> search(SearchRoute(year = year, filter = filter, inEdition = true)) },
                    )
                }
                entry<VotesRoute>(metadata = placeholder) { route ->
                    VoteListScreen(DeepLink.Votes(route.round, route.id), onOpenSong = openSong, onBack = back)
                }
                entry<SearchRoute>(metadata = placeholder) { route ->
                    SearchScreen(onOpenSong = openSong, onBack = back, preset = SearchPreset(route.query, route.year, route.filter, route.inEdition))
                }
                entry<ArtistRoute>(metadata = placeholder) { route ->
                    ArtistScreen(route.name, onOpenSong = openSong, onCompare = openCompare, onBack = back)
                }
                entry<CompareRoute>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                    CompareScreen(route.trackIds, onOpenSong = openSong, onBack = back)
                }
                entry<ImportRoute>(metadata = placeholder) { route ->
                    ImportScreen(route.uri, onOpenSong = openSong, onBack = back)
                }
                entry<ShareRoute>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                    // Found, the song or search takes the lookup's place: Back skips it.
                    fun replaceWith(next: NavKey) {
                        if (backStack.lastOrNull() == route) backStack.removeAt(backStack.lastIndex)
                        backStack.add(next)
                    }
                    ShareScreen(
                        route.text,
                        route.subject,
                        onFound = { target ->
                            when (target) {
                                is ShareTarget.Song -> replaceWith(SongRoute(target.trackId))
                                is ShareTarget.Artist -> replaceWith(ArtistRoute(target.name))
                                is ShareTarget.Search -> replaceWith(SearchRoute(target.query))
                                else -> Unit
                            }
                        },
                        onImport = { replaceWith(ImportRoute()) },
                        onBack = back,
                    )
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
        // Wide: a compact card over the bottom of the list pane, instead of across both panes.
        AnimatedVisibility(
            visible = !liveShown,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(if (wide) Alignment.BottomStart else Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .then(if (wide) Modifier.padding(bottom = 8.dp) else Modifier),
        ) {
            MiniPlayer(
                state = player,
                now = playerVm::now,
                onToggle = playerVm::toggle,
                onOpen = openPlayer,
                modifier = Modifier
                    .then(if (wide) Modifier.width(directive.defaultPanePreferredWidth.coerceAtLeast(320.dp)) else Modifier.fillMaxWidth())
                    .onSizeChanged { miniPlayerHeight = with(density) { it.height.toDp() } },
            )
        }
        }
    }

    AnimatedVisibility(
        visible = overlay == Overlay.LYRICS,
        enter = slideInVertically { it / 3 } + fadeIn(),
        exit = slideOutVertically { it / 3 } + fadeOut(),
    ) {
        LyricsScreen(
            state = player,
            now = playerVm::now,
            video = video,
            actions = actions,
            lyrics = lyrics,
            onClose = { overlay = Overlay.NONE },
        )
    }
    AnimatedVisibility(visible = overlay == Overlay.LIVING_ROOM, enter = fadeIn(), exit = fadeOut()) {
        LivingRoom(
            state = player,
            now = playerVm::now,
            video = video,
            actions = actions,
            lyrics = lyrics,
            onExit = { overlay = Overlay.NONE },
        )
    }
    }
}

/** What covers the app, if anything: the full-screen lyrics or living-room mode. */
private enum class Overlay { NONE, LYRICS, LIVING_ROOM }

/** Shows in the detail pane, beside the page it was opened from, when the window is wide. */
private val NavKey.isDetail get() = this is SongRoute || this is CompareRoute || this is ShareRoute

/** Neither pane can be dragged narrower than this: as wide as the mini player over the list pane. */
private val MIN_PANE_WIDTH = 320.dp

/**
 * Keeps the divider between the panes from going closer than [minPaneWidth] to either side: drags
 * and flings stop there. The scaffold doesn't say where the divider is, but the drag handle sits
 * on it, so [placed] reads it from the handle's position (in px from the scaffold's left).
 */
private class DividerLimits {
    var minPaneWidth = 0f
    /** The gap between the panes; the divider is its middle. */
    var spacer = 0f
    private var center = Float.NaN
    private var width = 0

    private val lowest get() = minPaneWidth + spacer / 2
    private val highest get() = width - minPaneWidth - spacer / 2

    /**
     * How much of a drag's [delta] to apply. The scaffold applies each to where it last laid the
     * divider out, not to the deltas before it in the same frame: so does this. Already past a
     * limit (a window just made smaller), it may only move back.
     */
    fun consume(delta: Float): Float {
        if (center.isNaN() || lowest > highest) return delta
        return if (delta < 0) maxOf(delta, minOf(0f, lowest - center)) else minOf(delta, maxOf(0f, highest - center))
    }

    /** The handle was laid out; when the window got narrower, the panes are made to fit again. */
    fun placed(handle: LayoutCoordinates, state: PaneExpansionState) {
        val parent = handle.parentLayoutCoordinates ?: return
        val resized = width != 0 && width != parent.size.width
        width = parent.size.width
        center = handle.positionInParent().x + handle.size.width / 2f
        if (!resized || lowest > highest || center in lowest..highest) return
        val fixed = center.coerceIn(lowest, highest)
        // The scaffold lays panes out left to right whatever the language: the first is the left one.
        state.setFirstPaneWidth((fixed - spacer / 2).roundToInt())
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
