package app.pageos.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** App chrome colours. Source of truth: the PageOS design canvas. */
@Immutable
data class ChromeColors(
    val bg: Color,
    val fg: Color,
    val muted: Color,
    val track: Color,
    val surface: Color,
    val selected: Color,
    val line: Color,
)

val DarkChrome = ChromeColors(
    bg = Color(0xFF0A0A0A),
    fg = Color(0xFFEDEDED),
    muted = Color(0xFF8A8A8A),
    track = Color(0xFF262626),
    surface = Color(0xFF161616),
    selected = Color(0xFF2E2E2E),
    line = Color(0xFF333333),
)

val LightChrome = ChromeColors(
    bg = Color(0xFFFFFFFF),
    fg = Color(0xFF0A0A0A),
    muted = Color(0xFF6E6E6E),
    track = Color(0xFFE8E8E8),
    surface = Color(0xFFF2F2F2),
    selected = Color(0xFFE0E0E0),
    line = Color(0xFFD6D6D6),
)

/** Reading-page themes, chosen in the Aa sheet. Independent of system dark mode. */
enum class PageTheme(val bg: Color, val fg: Color, val quiet: Color) {
    White(Color(0xFFFFFFFF), Color(0xFF1A1A1A), Color(0xFF6B6B6B)),
    Sepia(Color(0xFFF4ECD8), Color(0xFF3B2E22), Color(0xFF7A6650)),
    Dark(Color(0xFF0A0A0A), Color(0xFFD9D6CF), Color(0xFF8A8A8A)),
    Black(Color(0xFF000000), Color(0xFFB8B8B8), Color(0xFF7C7C7C)),
}

/** Fallback cover colours for books without an embedded cover. */
val CoverPalette = listOf(
    Color(0xFF2C3E36), Color(0xFF2B3547), Color(0xFF6B5A3E), Color(0xFF4A2A2A),
    Color(0xFF3A3A3A), Color(0xFF284040), Color(0xFF3E2E44),
)
val CoverInk = Color(0xFFE9E6DF)

val LocalChrome = staticCompositionLocalOf { DarkChrome }
