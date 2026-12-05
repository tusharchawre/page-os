package app.pageos.reader.readium

import app.pageos.ui.theme.PageTheme
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.html.HtmlDecorationTemplate
import org.readium.r2.navigator.html.HtmlDecorationTemplates
import org.readium.r2.navigator.epub.css.RsProperties
import org.readium.r2.navigator.epub.css.Color as CssColor
import java.util.Locale

/** Extras key telling the template which page theme the highlight sits on. */
internal const val EXTRA_DARK = "pageos.dark"

internal val PageTheme.isDark: Boolean get() = this == PageTheme.Dark || this == PageTheme.Black

/**
 * CSS for a highlight fill. The stored colour is opaque; the engine owns the alpha.
 * Light pages: soft translucent tint, multiplied into the paper. Dark pages: normal blending with the
 * tint lifted a little toward white, so it reads as colour rather than a muddy dark box.
 * Either way the box sits behind the text, which keeps its own colour.
 */
internal fun highlightCss(argb: Int, dark: Boolean): String {
    var r = (argb shr 16) and 0xFF
    var g = (argb shr 8) and 0xFF
    var b = argb and 0xFF
    val alpha = if (dark) 0.30 else 0.38
    if (dark) {
        fun lift(c: Int) = c + ((255 - c) * 0.2).toInt()
        r = lift(r); g = lift(g); b = lift(b)
    }
    val blend = if (dark) "normal" else "multiply"
    return String.format(Locale.US, "background-color: rgba(%d, %d, %d, %.2f) !important; mix-blend-mode: %s;", r, g, b, alpha, blend)
}

/** Readium's templates, with Highlight replaced by ours (theme-aware, behind the text, rounded). */
internal fun pageOsDecorationTemplates(): HtmlDecorationTemplates =
    HtmlDecorationTemplates.defaultTemplates().copy().apply {
        set(
            Decoration.Style.Highlight::class,
            HtmlDecorationTemplate(
                layout = HtmlDecorationTemplate.Layout.BOXES,
                width = HtmlDecorationTemplate.Width.WRAP,
                element = { decoration ->
                    val tint = (decoration.style as? Decoration.Style.Highlight)?.tint ?: 0xFFF2C94C.toInt()
                    val dark = decoration.extras[EXTRA_DARK] == true
                    """<div class="pageos-highlight" style="${highlightCss(tint, dark)}"/>"""
                },
                stylesheet = """
                    .pageos-highlight {
                        margin-left: -2px;
                        padding: 0 2px;
                        box-sizing: content-box;
                        border-radius: 3px;
                        z-index: -1;
                    }
                """.trimIndent(),
            ),
        )
    }

/**
 * Text-selection colours (ReadiumCSS `--RS__selection*`). Readium's CSS colour type only takes opaque
 * `#RRGGBB`, so each theme gets its tint pre-mixed over its own page colour:
 * White = #1A1A1A at 18%, Sepia = #3B2E22 at 20%, Dark = white at 22%, Black = white at 20%.
 * Fixed per navigator, so a theme change rebuilds it.
 */
internal fun selectionCss(theme: PageTheme): Pair<String, String> = when (theme) {
    PageTheme.White -> "#D6D6D6" to "#1A1A1A"
    PageTheme.Sepia -> "#CFC6B4" to "#3B2E22"
    PageTheme.Dark -> "#404040" to "#FFFFFF"
    PageTheme.Black -> "#333333" to "#FFFFFF"
}

internal fun RsProperties.withSelectionColours(theme: PageTheme): RsProperties {
    val (background, text) = selectionCss(theme)
    return copy(selectionBackgroundColor = CssColor.Hex(background), selectionTextColor = CssColor.Hex(text))
}
