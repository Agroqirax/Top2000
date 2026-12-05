package nl.agroqirax.top2000.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.materialkolor.palettes.TonalPalette

/**
 * Line colours for comparing songs. Like [MovementColors] they don't follow the colour source:
 * five clearly different hues (violet, orange, teal, magenta, olive) at a tone that reads on the
 * current background.
 */
private val SERIES_HUES = doubleArrayOf(275.0, 55.0, 190.0, 335.0, 110.0)

const val MAX_SERIES = 5

fun seriesColors(dark: Boolean): List<Color> =
    SERIES_HUES.map { Color(TonalPalette.fromHueAndChroma(it, 60.0).tone(if (dark) 75 else 45)) }

@Composable
fun rememberSeriesColors(): List<Color> = seriesColors(MaterialTheme.colorScheme.surface.luminance() < 0.5f)
