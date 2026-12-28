package nl.agroqirax.top2000.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import nl.agroqirax.top2000.R

/** The cover at the top of a [CoverPage]; [song] to look one up when there's no [url]. */
data class PageCover(val url: String?, val song: CoverSong?)

/** The scrolling of a [CoverPage], and whether its title has gone under the top bar. */
@Stable
class CoverPageState(val list: LazyListState) {
    private var titleBottom by mutableFloatStateOf(Float.MAX_VALUE)
    private var barBottom by mutableFloatStateOf(0f)
    private var barHeight by mutableIntStateOf(0)

    /** The title in the header is out of sight, so the top bar shows it. */
    val collapsed by derivedStateOf { list.firstVisibleItemIndex > 0 || titleBottom <= barBottom }

    internal val title = Modifier.onGloballyPositioned { titleBottom = it.positionInRoot().y + it.size.height }
    internal val bar = Modifier.onGloballyPositioned {
        barBottom = it.positionInRoot().y + it.size.height
        barHeight = it.size.height
    }

    /** Scrolls the item with [key] to just below the top bar, if its top is above that. */
    suspend fun revealTop(key: Any) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        if (item.offset < barHeight) list.scrollToItem(item.index, -barHeight)
    }
}

@Composable
fun rememberCoverPageState(): CoverPageState {
    val list = rememberLazyListState()
    return remember(list) { CoverPageState(list) }
}

/** The cover takes at most this part of the page's height, so a low window has room for more than that. */
private const val MAX_COVER_PART = 0.6f

/**
 * A long page about a song or an artist. The [cover] fills the top, behind the status bar, and
 * fades into the page under the [header], as in the player. Once the header's title (which must
 * have the modifier it's given) scrolls away, the top bar shows it with a small cover.
 *
 * [actions] and the back button get a background colour, as they lie on the cover at first.
 * Without a [header] (still loading) there's only the bar. Nothing on the page is indented.
 */
@Composable
fun CoverPage(
    title: String,
    cover: PageCover?,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.(container: Color) -> Unit,
    header: (@Composable ColumnScope.(title: Modifier) -> Unit)?,
    state: CoverPageState = rememberCoverPageState(),
    /** A round small cover, as artists have elsewhere. */
    round: Boolean = false,
    spacing: Dp = 16.dp,
    content: LazyListScope.() -> Unit,
) {
    val page = MaterialTheme.colorScheme.background
    val collapsed = header != null && state.collapsed
    val barColor by animateColorAsState(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (collapsed) 1f else 0f), label = "bar")
    val buttonColor by animateColorAsState(page.copy(alpha = if (collapsed || cover == null) 0f else 0.7f), label = "bar buttons")
    Scaffold(
        containerColor = page,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedVisibility(collapsed, enter = fadeIn(), exit = fadeOut()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (cover != null) CoverImage(cover.url, 36.dp, corner = if (round) 18.dp else 8.dp, song = cover.song)
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack, colors = IconButtonDefaults.iconButtonColors(containerColor = buttonColor)) {
                            AppIcon(R.drawable.ic_back, stringResource(R.string.action_back))
                        }
                    }
                },
                actions = { actions(buttonColor) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor),
                modifier = state.bar,
            )
        },
    ) { padding ->
        // Not an empty list meanwhile: that would lose the scroll position it should come back to.
        if (header == null) return@Scaffold
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val art = if (cover != null) min(maxWidth, maxHeight * MAX_COVER_PART) else 0.dp
            val width = maxWidth
            LazyColumn(
                state = state.list,
                contentPadding = PaddingValues(bottom = padding.bottomWithOverlay(24.dp)),
                verticalArrangement = Arrangement.spacedBy(spacing),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "header") {
                    CoverHeader(cover, width, art, padding.calculateTopPadding()) { header(state.title) }
                }
                content()
            }
        }
    }
}

/** [content] over the lower part of the cover ([art] high), and below it as far as it doesn't fit. */
@Composable
private fun CoverHeader(cover: PageCover?, width: Dp, art: Dp, bar: Dp, content: @Composable ColumnScope.() -> Unit) {
    val page = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth()) {
        if (cover != null) {
            Box(Modifier.fillMaxWidth().height(art).clipToBounds()) {
                CoverImage(cover.url, width, Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true), corner = 0.dp, song = cover.song)
                // For the status bar's icons, which are in the theme's colour.
                Box(Modifier.fillMaxWidth().height(bar).background(Brush.verticalGradient(0f to page.copy(alpha = 0.6f), 1f to page.copy(alpha = 0f))))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to page.copy(alpha = 0f), 1f to page)))
            }
        }
        Box(
            Modifier.fillMaxWidth().padding(top = bar).heightIn(min = (art - bar).coerceAtLeast(0.dp)),
            contentAlignment = Alignment.BottomStart,
        ) {
            // Its own fade starts above the text, so that reads over any cover at any font size.
            val fade = if (cover == null) {
                Modifier.padding(top = 8.dp)
            } else {
                Modifier
                    .background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.28f to page.copy(alpha = 0.78f), 0.6f to page.copy(alpha = 0.94f), 1f to page))
                    .padding(top = 56.dp)
            }
            Column(Modifier.fillMaxWidth().then(fade).padding(horizontal = 16.dp), content = content)
        }
    }
}

/** The title of a section of a [CoverPage]. */
@Composable
fun PageSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier)
}
