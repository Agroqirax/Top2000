package nl.agroqirax.top2000.ui.nav

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.ui.defaultPopTransitionSpec
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.container
import nl.agroqirax.top2000.core.links.DeepLink
import nl.agroqirax.top2000.core.links.DeepLinks
import nl.agroqirax.top2000.data.share.ShareTarget
import nl.agroqirax.top2000.ui.artist.ArtistScreen
import nl.agroqirax.top2000.ui.compare.CompareScreen
import nl.agroqirax.top2000.ui.components.LocalBottomOverlay
import nl.agroqirax.top2000.ui.components.blockFocusWhen
import nl.agroqirax.top2000.ui.components.isTv
import nl.agroqirax.top2000.ui.debug.DebugScreen
import nl.agroqirax.top2000.ui.importer.ImportScreen
import nl.agroqirax.top2000.ui.list.Filters
import nl.agroqirax.top2000.ui.list.ListRequest
import nl.agroqirax.top2000.ui.list.TimelineScreen
import nl.agroqirax.top2000.ui.player.LivingRoom
import nl.agroqirax.top2000.ui.player.LyricsScreen
import nl.agroqirax.top2000.ui.player.LyricsViewModel
import nl.agroqirax.top2000.ui.player.MiniPlayer
import nl.agroqirax.top2000.ui.player.PlayerActions
import nl.agroqirax.top2000.ui.player.PlayerCard
import nl.agroqirax.top2000.ui.player.PlayerTheme
import nl.agroqirax.top2000.ui.player.PlayerUi
import nl.agroqirax.top2000.ui.player.PlayerViewModel
import nl.agroqirax.top2000.ui.player.rememberVisualRadio
import nl.agroqirax.top2000.ui.search.SearchPreset
import nl.agroqirax.top2000.ui.search.SearchScreen
import nl.agroqirax.top2000.ui.settings.SettingsScreen
import nl.agroqirax.top2000.ui.share.ShareScreen
import nl.agroqirax.top2000.ui.song.SongScreen
import nl.agroqirax.top2000.ui.votes.VoteListScreen

/** The list with the player; always at the bottom of the back stack. */
@Serializable data object HomeRoute : NavKey
@Serializable data object SettingsRoute : NavKey
/** The search, starting with chips set for where it's opened from (see [SearchPreset]). */
@Serializable data class SearchRoute(
    val query: String = "",
    val year: Int? = null,
    val filters: Filters = Filters(),
    val inEdition: Boolean = false,
) : NavKey
@Serializable data class SongRoute(val trackId: String) : NavKey
@Serializable data class ArtistRoute(val name: String) : NavKey
@Serializable data class CompareRoute(val trackIds: List<String>) : NavKey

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
    /** The player, with the song on air in the list. */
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

/**
 * The app: on a TV only living-room mode, whatever it was opened for; elsewhere the list with the
 * player, and the pages opened from it.
 */
@Composable
fun AppNav(
    launchRequest: LaunchRequest? = null,
    onLaunchHandled: () -> Unit = {},
    /** A link the app claims but can't show: it should go to the browser. */
    onLinkNotInApp: (LaunchRequest.Link) -> Unit = {},
) {
    if (isTv()) {
        LaunchedEffect(launchRequest) { if (launchRequest != null) onLaunchHandled() }
        TvApp()
    } else {
        TouchApp(launchRequest, onLaunchHandled, onLinkNotInApp)
    }
}

@Composable
private fun TvApp() {
    val context = LocalContext.current
    val playerVm: PlayerViewModel = viewModel { PlayerViewModel(context.container) }
    val player by playerVm.state.collectAsStateWithLifecycle()
    val lyrics: LyricsViewModel = viewModel { LyricsViewModel(context.container) }
    val video = rememberVisualRadio(onHandOver = playerVm::play)
    val actions = remember(playerVm) {
        PlayerActions(toggle = playerVm::toggle, toggleFavorite = { playerVm.toggleFavorite() }, openSong = {}, openArtist = {}, playAudio = playerVm::play)
    }
    LivingRoom(state = player, now = playerVm::now, video = video, actions = actions, lyrics = lyrics)
}

/**
 * On a phone or an upright tablet the player is pinned over the list, and the other pages have a
 * mini player that leads back to it. In landscape the player stays on the left, with the list,
 * the lyrics and every other page to the right of it.
 */
@Composable
private fun TouchApp(launchRequest: LaunchRequest?, onLaunchHandled: () -> Unit, onLinkNotInApp: (LaunchRequest.Link) -> Unit) {
    val context = LocalContext.current
    val ready by context.container.ready.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(HomeRoute)
    val playerVm: PlayerViewModel = viewModel { PlayerViewModel(context.container) }
    val player by playerVm.state.collectAsStateWithLifecycle()
    // It only loads while the lyrics are shown.
    val lyrics: LyricsViewModel = viewModel { LyricsViewModel(context.container) }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    /** What the list should go to once (see [ListRequest]). */
    var listRequest by rememberSaveable { mutableStateOf<Int?>(null) }

    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val windowWidth = with(density) { window.width.toDp() }
    val sideBySide = window.width > window.height && windowWidth >= SIDE_BY_SIDE_WIDTH
    val homeShown = backStack.lastOrNull() == HomeRoute

    // Shared by the player and the lyrics over it, so switching between them keeps the video.
    val video = rememberVisualRadio(onHandOver = playerVm::play)
    val videoShown = sideBySide || homeShown || lyricsOpen
    LaunchedEffect(videoShown) {
        // Leaving the player switches the visual radio back to the audio stream (if it played).
        if (!videoShown && video.on) video.switchToAudio(playerVm::play)
    }

    fun goHome(request: Int) {
        lyricsOpen = false
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        listRequest = request
    }
    NotificationPermissionPrompt()
    LaunchedEffect(launchRequest, ready) {
        if (launchRequest == LaunchRequest.Player) {
            // Needs no data, so it doesn't wait for [ready].
            goHome(ListRequest.NOW)
            onLaunchHandled()
            return@LaunchedEffect
        }
        if (launchRequest == null || !ready) return@LaunchedEffect
        fun push(route: NavKey) {
            if (backStack.size > 1 && backStack.last()::class == route::class) backStack.removeAt(backStack.lastIndex)
            backStack.add(route)
        }
        when (launchRequest) {
            is LaunchRequest.Song -> push(SongRoute(launchRequest.trackId))
            is LaunchRequest.Share -> push(ShareRoute(launchRequest.text, launchRequest.subject))
            is LaunchRequest.Import -> push(ImportRoute(launchRequest.uri))
            LaunchRequest.List -> goHome(ListRequest.NOW)
            LaunchRequest.Player -> Unit // handled above
            is LaunchRequest.Link -> when (val link = launchRequest.link) {
                DeepLink.List -> goHome(ListRequest.NOW)
                // The page of an edition's risers and fallers.
                is DeepLink.Stats -> goHome(link.year ?: ListRequest.NOW)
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
        lyricsOpen = false
        onLaunchHandled()
    }

    val openSong: (String) -> Unit = { id ->
        // Replace an open song instead of stacking songs endlessly.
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
                lyricsOpen = false
                openSong(id)
            },
            openArtist = { name ->
                lyricsOpen = false
                openArtist(name)
            },
            playAudio = playerVm::play,
        )
    }
    val ui = PlayerUi(
        state = player,
        now = playerVm::now,
        video = video,
        actions = actions,
        lyricsOpen = lyricsOpen,
        onLyrics = { lyricsOpen = !lyricsOpen },
        videoElsewhere = lyricsOpen && !sideBySide,
    )

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // The pages keep their place in the composition either way, and with it their state when
        // the screen is turned.
        Row(Modifier.fillMaxSize().blockFocusWhen(lyricsOpen && !sideBySide)) {
            if (sideBySide) {
                PlayerTheme(player.nowPlaying.coverUrl) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            // Not the keyboard: the player needn't make room for it.
                            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
                            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp)
                            .width((windowWidth * 0.38f).coerceIn(300.dp, 448.dp))
                            .fillMaxHeight(),
                    ) { PlayerCard(ui, Modifier.fillMaxSize(), showTimes = true) }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(if (sideBySide) WindowInsetsSides.End else WindowInsetsSides.Horizontal))
                    .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                    .clipToBounds(),
            ) {
                if (ready) {
                    // The mini player floats over the pages; they pad their content by its height so
                    // lists scroll behind it but can still bring their last item above it.
                    val miniShown = !sideBySide && !homeShown
                    var miniPlayerHeight by remember { mutableStateOf(0.dp) }
                    CompositionLocalProvider(LocalBottomOverlay provides if (miniShown) miniPlayerHeight else 0.dp) {
                        val search: (SearchRoute) -> Unit = { if (backStack.lastOrNull() !is SearchRoute) backStack.add(it) }
                        val openCompare: (List<String>) -> Unit = { ids ->
                            if (backStack.lastOrNull() is CompareRoute) backStack.removeAt(backStack.lastIndex)
                            backStack.add(CompareRoute(ids))
                        }
                        val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
                        NavDisplay(
                            backStack = backStack,
                            onBack = back,
                            modifier = Modifier.fillMaxSize().blockFocusWhen(lyricsOpen),
                            // The default for a back gesture only shrinks the page, without fading it: after a
                            // very short swipe it hangs over the page below before it vanishes.
                            predictivePopTransitionSpec = { defaultPopTransitionSpec<NavKey>().invoke(this) },
                            entryDecorators = listOf(
                                rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                                rememberViewModelStoreNavEntryDecorator<NavKey>(),
                            ),
                            entryProvider = entryProvider {
                                entry<HomeRoute> {
                                    TimelineScreen(
                                        player = ui.takeIf { !sideBySide },
                                        onOpenSong = openSong,
                                        onOpenSearch = { year, filters -> search(SearchRoute(year = year, filters = filters, inEdition = true)) },
                                        onOpenSettings = { if (backStack.lastOrNull() != SettingsRoute) backStack.add(SettingsRoute) },
                                        request = listRequest,
                                        onRequestShown = { listRequest = null },
                                    )
                                }
                                entry<VotesRoute> { route ->
                                    VoteListScreen(DeepLink.Votes(route.round, route.id), onOpenSong = openSong, onBack = back)
                                }
                                entry<SearchRoute> { route ->
                                    SearchScreen(onOpenSong = openSong, onOpenArtist = openArtist, onBack = back, preset = SearchPreset(route.query, route.year, route.filters, route.inEdition))
                                }
                                entry<ArtistRoute> { route ->
                                    ArtistScreen(route.name, onOpenSong = openSong, onCompare = openCompare, onBack = back)
                                }
                                entry<CompareRoute> { route ->
                                    CompareScreen(route.trackIds, onOpenSong = openSong, onBack = back)
                                }
                                entry<ImportRoute> { route ->
                                    ImportScreen(route.uri, onOpenSong = openSong, onBack = back)
                                }
                                entry<ShareRoute> { route ->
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
                                        onImport = { if (backStack.lastOrNull() !is ImportRoute) backStack.add(ImportRoute()) },
                                        onOpenDebug = { if (backStack.lastOrNull() != DebugRoute) backStack.add(DebugRoute) },
                                    )
                                }
                                entry<DebugRoute> {
                                    DebugScreen(onBack = back)
                                }
                                entry<SongRoute> { route ->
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
                    MiniPlayerSlot(miniShown, Modifier.align(Alignment.BottomCenter)) {
                        MiniPlayer(
                            state = player,
                            now = playerVm::now,
                            onToggle = playerVm::toggle,
                            onOpen = { goHome(ListRequest.NOW) },
                            modifier = Modifier.fillMaxWidth().onSizeChanged { miniPlayerHeight = with(density) { it.height.toDp() } },
                        )
                    }
                } else {
                    Preparing()
                }
                LyricsSlot(lyricsOpen && sideBySide) { LyricsScreen(ui, lyrics, besidePlayer = true, onClose = { lyricsOpen = false }) }
            }
        }
        LyricsSlot(lyricsOpen && !sideBySide) { LyricsScreen(ui, lyrics, besidePlayer = false, onClose = { lyricsOpen = false }) }
    }
}

/** From this width on a window in landscape has the player beside the pages: also a phone's. */
private val SIDE_BY_SIDE_WIDTH = 600.dp

@Composable
private fun MiniPlayerSlot(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
    ) { content() }
}

@Composable
private fun LyricsSlot(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it / 3 } + fadeIn(),
        exit = slideOutVertically { it / 3 } + fadeOut(),
    ) { content() }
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
            Text(
                stringResource(R.string.preparing),
                // No Surface around this one, so the text would default to black.
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
