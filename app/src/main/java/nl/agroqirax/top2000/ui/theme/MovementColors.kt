package nl.agroqirax.top2000.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.materialkolor.palettes.TonalPalette

/**
 * Colours for chart movement. Unlike the rest of the theme these have a **fixed hue**: green
 * means up and red means down whatever the colour source, so a wallpaper or NPO-red scheme can't
 * make a riser look like a faller. Tones follow the M3 container/accent roles so they sit well in
 * both light and dark schemes.
 */
@Immutable
data class MovementColors(
    val rise: Color,
    val riseContainer: Color,
    val onRiseContainer: Color,
    val fall: Color,
    val fallContainer: Color,
    val onFallContainer: Color,
)

/** HCT hues: green for climbing, red for dropping. */
private const val RISE_HUE = 145.0
private const val FALL_HUE = 25.0
private const val CHROMA = 48.0

fun movementColors(dark: Boolean): MovementColors {
    val green = TonalPalette.fromHueAndChroma(RISE_HUE, CHROMA)
    val red = TonalPalette.fromHueAndChroma(FALL_HUE, CHROMA)
    fun TonalPalette.at(tone: Int) = Color(tone(tone))
    return if (dark) {
        MovementColors(green.at(80), green.at(30), green.at(90), red.at(80), red.at(30), red.at(90))
    } else {
        MovementColors(green.at(40), green.at(90), green.at(10), red.at(40), red.at(90), red.at(10))
    }
}

val LocalMovementColors = staticCompositionLocalOf { movementColors(dark = false) }
