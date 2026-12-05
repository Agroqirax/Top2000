package nl.agroqirax.top2000.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Height of what floats over the bottom of every screen (the mini player, with its margins). */
val LocalBottomOverlay = compositionLocalOf<Dp> { 0.dp }

/*
 * The mini player is deliberately not handed to Scaffold as a content inset: Scaffold subtracts
 * insets its ancestors consumed from contentWindowInsets, and on a phone with a navigation bar
 * that ate most of it (lists and FABs ended up behind the mini player). Screens add it themselves.
 */

/** Bottom padding for scrolling content: Scaffold's own plus the mini player, so the last item can scroll above it. */
@Composable
fun PaddingValues.bottomWithOverlay(extra: Dp = 0.dp): Dp = calculateBottomPadding() + LocalBottomOverlay.current + extra

/** Lifts a FAB or other bottom-pinned control fully above the mini player (and its play button). */
@Composable
fun Modifier.aboveMiniPlayer(): Modifier = padding(bottom = LocalBottomOverlay.current)
