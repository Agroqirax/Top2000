package nl.agroqirax.top2000.ui.components

import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/*
 * Remote control (D-pad) support. Only living-room mode is built for the remote so far; these
 * helpers are meant to be reused when the rest of the app gets TV layouts.
 *
 * Compose makes clickables focusable only outside touch mode, so on phones and tablets none of
 * this shows: the ring appears once someone uses arrow keys (a TV remote, a keyboard).
 */

/** Running on a TV (Android TV / Google TV), where the remote is the only input. */
@Composable
fun isTv(): Boolean {
    val uiMode = LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK
    val context = LocalContext.current
    return uiMode == Configuration.UI_MODE_TYPE_TELEVISION ||
        remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }
}

/**
 * Shows which control the remote is on: it grows a little and gets a ring. Put it before the
 * control's own clickable (e.g. in a button's modifier).
 */
fun Modifier.remoteFocusRing(shape: Shape, ring: Color? = null, grow: Float = 1.1f): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) grow else 1f, label = "focusScale")
    val color = ring ?: MaterialTheme.colorScheme.onSurface
    this
        .onFocusChanged { focused = it.isFocused || it.hasFocus }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .border(3.dp, if (focused) color else Color.Transparent, shape)
}

/**
 * Keeps the remote out of what's underneath an overlay: while [covered], focus can't move into
 * this part of the screen. Put it on a container (it makes a focus group).
 */
fun Modifier.blockFocusWhen(covered: Boolean): Modifier = focusProperties {
    if (covered) onEnter = { cancelFocusChange() }
}.focusGroup()
