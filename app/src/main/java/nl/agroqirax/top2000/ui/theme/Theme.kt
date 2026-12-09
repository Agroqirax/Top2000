package nl.agroqirax.top2000.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.animateColorScheme
import nl.agroqirax.top2000.data.prefs.AppSettings
import nl.agroqirax.top2000.data.prefs.ColorSource
import nl.agroqirax.top2000.data.prefs.ThemeMode

/** NPO Radio 2 brand red, as used on nporadio2.nl. */
val NpoRed = Color(0xFFD9151B)

val DefaultSettings = AppSettings(ColorSource.SONG, ThemeMode.SYSTEM, pureBlack = false, timeTravelOffset = 0L)

val LocalAppSettings = compositionLocalOf { DefaultSettings }

/** Seed colour of the cover currently on air; set once now-playing is known. */
val LocalSongSeed = compositionLocalOf<Color?> { null }

private val AppTypography = Typography()

@Composable
fun isAppInDarkTheme(settings: AppSettings = LocalAppSettings.current): Boolean = when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * App theme: M3 Expressive with a colour scheme from the chosen [ColorSource]. Scheme changes
 * (e.g. a new song cover) animate smoothly.
 *
 * @param seedOverride forces a seed colour, used by song pages in [ColorSource.SONG] mode.
 */
@Composable
fun Top2000Theme(
    settings: AppSettings,
    seedOverride: Color? = null,
    content: @Composable () -> Unit,
) {
    val dark = isAppInDarkTheme(settings)
    val context = LocalContext.current
    val songSeed = LocalSongSeed.current
    val target = remember(settings.colorSource, settings.pureBlack, dark, songSeed, seedOverride) {
        colorSchemeFor(context, settings, dark, seedOverride ?: songSeed)
    }
    val movement = remember(dark) { movementColors(dark) }
    CompositionLocalProvider(LocalAppSettings provides settings, LocalMovementColors provides movement) {
        MaterialExpressiveTheme(
            colorScheme = animateColorScheme(target),
            motionScheme = MotionScheme.expressive(),
            typography = AppTypography,
            content = content,
        )
    }
}

/** Also used by widgets, which can't use composition locals. */
fun colorSchemeFor(context: Context, settings: AppSettings, dark: Boolean, songSeed: Color?): ColorScheme =
    when {
        settings.colorSource == ColorSource.DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (dark && settings.pureBlack) scheme.pureBlack() else scheme
        }
        settings.colorSource == ColorSource.SONG && songSeed != null -> seeded(songSeed, dark, settings.pureBlack)
        else -> seeded(NpoRed, dark, settings.pureBlack)
    }

private fun seeded(seed: Color, dark: Boolean, amoled: Boolean): ColorScheme =
    dynamicColorScheme(seedColor = seed, isDark = dark, isAmoled = amoled, style = PaletteStyle.Content)

private fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = surfaceContainerLowest,
    surfaceDim = Color.Black,
)
