package nl.agroqirax.top2000.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.focusGroup
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/*
 * Remote control (D-pad) support, for Android TV and keyboards.
 *
 * Compose makes clickables focusable only outside touch mode, so on phones and tablets none of
 * this shows: the ring appears once someone uses arrow keys (a TV remote, a keyboard). What only
 * a TV needs (the stronger focus in [RemoteFocusTheme]) is off elsewhere.
 */

/** Running on a TV (Android TV / Google TV), where the remote is the only input. */
@Composable
fun isTv(): Boolean {
    LocalConfiguration.current // re-read when the configuration changes
    val context = LocalContext.current
    return context.isTv()
}

/** [isTv], outside composition. */
fun Context.isTv(): Boolean =
    resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

/**
 * Keeps the remote out of what's underneath an overlay: while [covered], focus can't move into
 * this part of the screen. Put it on a container (it makes a focus group).
 */
fun Modifier.blockFocusWhen(covered: Boolean): Modifier = focusProperties {
    if (covered) onEnter = { cancelFocusChange() }
}.focusGroup()

/**
 * On a TV, where the remote's focus is all there is to go by: every Material control and ripple
 * shows focus as a clear tint instead of Material's faint one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteFocusTheme(content: @Composable () -> Unit) {
    if (!isTv()) return content()
    val ripple = RippleConfiguration(rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.3f, hoveredAlpha = 0.08f, pressedAlpha = 0.2f))
    CompositionLocalProvider(LocalRippleConfiguration provides ripple) {
        // An OK that nothing used (the repeats while it's held, say) would move focus into what's focused.
        Box(
            Modifier.onKeyEvent { it.key == Key.DirectionCenter || it.key == Key.Enter || it.key == Key.NumPadEnter },
            propagateMinConstraints = true,
        ) { content() }
    }
}
