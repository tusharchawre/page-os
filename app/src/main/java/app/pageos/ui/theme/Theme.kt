package app.pageos.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.pageos.R

@OptIn(ExperimentalTextApi::class)
private fun geist(weight: Int) = Font(
    R.font.geist,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Geist = FontFamily(geist(400), geist(500), geist(600))

private val base = TextStyle(fontFamily = Geist)

private val PageOsType = Typography(
    headlineMedium = base.copy(fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
    titleLarge = base.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleMedium = base.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = base.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = base.copy(fontSize = 15.sp),
    bodyMedium = base.copy(fontSize = 14.sp),
    bodySmall = base.copy(fontSize = 13.sp),
    labelLarge = base.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    labelMedium = base.copy(fontSize = 12.sp),
)

/** App chrome follows the system light/dark setting; the reading page has its own [PageTheme]. */
@Composable
fun PageOsTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) DarkChrome else LightChrome
    val scheme = if (dark) {
        darkColorScheme(
            background = c.bg, onBackground = c.fg, surface = c.bg, onSurface = c.fg,
            surfaceContainer = c.surface, onSurfaceVariant = c.muted, primary = c.fg, onPrimary = c.bg,
            outline = c.line, outlineVariant = c.track,
        )
    } else {
        lightColorScheme(
            background = c.bg, onBackground = c.fg, surface = c.bg, onSurface = c.fg,
            surfaceContainer = c.surface, onSurfaceVariant = c.muted, primary = c.fg, onPrimary = c.bg,
            outline = c.line, outlineVariant = c.track,
        )
    }
    CompositionLocalProvider(LocalChrome provides c) {
        MaterialTheme(colorScheme = scheme, typography = PageOsType, content = content)
    }
}
