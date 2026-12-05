package app.pageos.reader.readium

import androidx.compose.ui.graphics.toArgb
import app.pageos.reader.BookLocation
import app.pageos.reader.PageMargins
import app.pageos.reader.ReaderFont
import app.pageos.reader.ReaderPrefs
import app.pageos.reader.TapZone
import app.pageos.reader.TextAnchor
import app.pageos.reader.SearchHit
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.epub.css.FontStyle
import org.readium.r2.navigator.epub.css.FontWeight
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.Spread
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.Url

private const val SNIPPET_MAX = 60

/** Thirds of the page width; an unmeasured view counts as the centre so a tap never turns a page by accident. */
internal fun classifyTap(x: Float, width: Int): TapZone = when {
    width <= 0 -> TapZone.Centre
    x < width / 3f -> TapZone.Left
    x > width * 2f / 3f -> TapZone.Right
    else -> TapZone.Centre
}

/** A few words at the position: the highlighted text, else what follows it, else what precedes it. */
internal fun snippetOf(highlight: String?, before: String?, after: String?): String? {
    fun clean(s: String?) = s?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
    clean(highlight)?.let { return it.take(SNIPPET_MAX).trimEnd() }
    clean(after)?.let { s ->
        if (s.length <= SNIPPET_MAX) return s
        val cut = s.take(SNIPPET_MAX)
        return cut.substringBeforeLast(' ', cut).trimEnd()
    }
    return clean(before)?.let { s ->
        if (s.length <= SNIPPET_MAX) s
        else s.takeLast(SNIPPET_MAX).let { tail -> tail.substringAfter(' ', tail) }.trimStart()
    }
}

internal fun bookLocationOf(
    href: String,
    progression: Double?,
    totalProgression: Double?,
    title: String?,
    highlight: String?,
    before: String?,
    after: String?,
) = BookLocation(
    href = href,
    progression = (progression ?: 0.0).coerceIn(0.0, 1.0),
    totalProgression = totalProgression?.coerceIn(0.0, 1.0),
    chapterTitle = title?.trim()?.takeIf { it.isNotEmpty() },
    textSnippet = snippetOf(highlight, before, after),
)

/** [chapterTitles] fills in when Readium has no title (it only matches TOC hrefs exactly, fragments included). */
internal fun Locator.toBookLocation(chapterTitles: Map<String, String> = emptyMap()) = bookLocationOf(
    href = href.toString(),
    progression = locations.progression,
    totalProgression = locations.totalProgression,
    title = title?.takeIf { it.isNotBlank() } ?: chapterTitles[withoutFragment(href.toString())],
    highlight = text.highlight,
    before = text.before,
    after = text.after,
)

/**
 * Href + progression only: Readium would search for a text snippet and could land on an earlier
 * occurrence of the same words. An href with a `#fragment` (TOC entries) goes to that element.
 */
internal fun BookLocation.toLocator(publication: Publication): Locator? {
    val url = Url(withoutFragment(href)) ?: return null
    val link = publication.linkWithHref(url) ?: return null
    val base = publication.locatorFromLink(link) ?: return null
    val fragment = href.substringAfter('#', "").takeIf { it.isNotEmpty() }
    return if (fragment != null) {
        base.copyWithLocations(fragments = listOf(fragment), progression = null, totalProgression = totalProgression)
    } else {
        base.copyWithLocations(progression = progression.coerceIn(0.0, 1.0), totalProgression = totalProgression)
    }
}

/** Multiplier on ReadiumCSS's 20px phone gutter: Normal ≈ 30dp ≈ 8% of a ~390dp-wide phone. */
internal fun PageMargins.readiumFactor(): Double = when (this) {
    PageMargins.Narrow -> 0.75
    PageMargins.Normal -> 1.5
    PageMargins.Wide -> 2.5
}

/** CSS family name the font is declared under (see [readerFontsConfiguration]). */
internal val ReaderFont.cssFamily: String
    get() = when (this) {
        ReaderFont.Literata -> "Literata"
        ReaderFont.SourceSerif -> "Source Serif 4"
        ReaderFont.Atkinson -> "Atkinson Hyperlegible"
    }

/** Bundled fonts served from `assets/fonts/` and declared to ReadiumCSS. */
internal fun readerFontsConfiguration() = EpubNavigatorFragment.Configuration().apply {
    servedAssets = servedAssets + "fonts/.*"
    // Variable fonts: one file covers every weight.
    for ((font, regular, italic) in listOf(
        Triple(ReaderFont.Literata, "fonts/literata.ttf", "fonts/literata-italic.ttf"),
        Triple(ReaderFont.SourceSerif, "fonts/source-serif-4.ttf", "fonts/source-serif-4-italic.ttf"),
    )) {
        addFontFamilyDeclaration(FontFamily(font.cssFamily)) {
            addFontFace { addSource(regular); setFontStyle(FontStyle.NORMAL); setFontWeight(200..900) }
            addFontFace { addSource(italic); setFontStyle(FontStyle.ITALIC); setFontWeight(200..900) }
        }
    }
    addFontFamilyDeclaration(FontFamily(ReaderFont.Atkinson.cssFamily)) {
        for ((file, style, weight) in listOf(
            Triple("regular", FontStyle.NORMAL, FontWeight.NORMAL),
            Triple("bold", FontStyle.NORMAL, FontWeight.BOLD),
            Triple("italic", FontStyle.ITALIC, FontWeight.NORMAL),
            Triple("bolditalic", FontStyle.ITALIC, FontWeight.BOLD),
        )) {
            addFontFace {
                addSource("fonts/atkinson-hyperlegible-$file.ttf")
                setFontStyle(style)
                setFontWeight(weight)
            }
        }
    }
}

/** Index of the last position starting at or before [progression] (0..1 in the whole book). */
internal fun positionIndexFor(totals: List<Double>, progression: Double): Int {
    if (totals.isEmpty()) return -1
    var lo = 0
    var hi = totals.lastIndex
    while (lo < hi) {
        val mid = (lo + hi + 1) / 2
        if (totals[mid] <= progression) lo = mid else hi = mid - 1
    }
    return lo
}

/**
 * Explicit colours rather than Readium's themes so the page matches our exact hexes.
 * Line height, justification and hyphenation only apply with publisher styles off.
 */
internal fun ReaderPrefs.toEpubPreferences() = EpubPreferences(
    backgroundColor = Color(theme.bg.toArgb()),
    textColor = Color(theme.fg.toArgb()),
    publisherStyles = false,
    fontFamily = FontFamily(font.cssFamily),
    fontSize = ReaderPrefs.clampScale(fontScale),
    lineHeight = lineSpacing.value,
    pageMargins = margins.readiumFactor(),
    textAlign = if (justify) TextAlign.JUSTIFY else TextAlign.START,
    hyphens = justify,
    scroll = false,
    columnCount = ColumnCount.ONE,
    spread = Spread.NEVER,
)

internal fun withoutFragment(href: String) = href.substringBefore('#')

/**
 * Chapter title for every reading-order href: the first TOC entry pointing into that file, else the
 * title carried over from the nearest earlier file. Files before any TOC entry get none.
 * [toc] is the flattened table of contents, in reading order, as (href, title).
 */
internal fun chapterTitles(readingOrder: List<String>, toc: List<Pair<String, String?>>): Map<String, String> {
    val firstTitleByFile = LinkedHashMap<String, String>()
    for ((href, title) in toc) {
        val t = title?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        firstTitleByFile.putIfAbsent(withoutFragment(href), t)
    }
    val result = HashMap<String, String>()
    var current: String? = null
    for (href in readingOrder.map(::withoutFragment)) {
        current = firstTitleByFile[href] ?: current
        current?.let { result[href] = it }
    }
    return result
}

internal const val MAX_LEADING_SKIPS = 3
private const val COVER_TEXT_MAX = 40
private val HEAD = Regex("(?is)<head\\b.*?</head>|<script\\b.*?</script>|<style\\b.*?</style>")
private val TAG = Regex("(?s)<[^>]*>")
private val ENTITY = Regex("&(nbsp|#160|#xa0);", RegexOption.IGNORE_CASE)
private val IMAGE = Regex("(?i)<(img|svg|image)\\b")

/** A page with no text, or just an image and a caption-sized scrap of text (a cover or title plate). */
internal fun looksLikeCoverOrBlank(html: String): Boolean {
    val text = TAG.replace(HEAD.replace(html, " "), " ").let { ENTITY.replace(it, " ") }
        .replace(Regex("\\s+"), " ").trim()
    return text.isEmpty() || (text.length < COVER_TEXT_MAX && IMAGE.containsMatchIn(html))
}

/**
 * Index of the first real content page: skips up to [MAX_LEADING_SKIPS] leading cover/blank items.
 * [isCoverOrBlank] is asked lazily, in order (inline so it can suspend).
 */
internal inline fun firstContentIndex(count: Int, isCoverOrBlank: (Int) -> Boolean): Int {
    var i = 0
    while (i < minOf(MAX_LEADING_SKIPS, count - 1) && isCoverOrBlank(i)) i++
    return i
}

/** Null when there's no quoted text to anchor on. The quote and context are kept verbatim so Readium can re-find them. */
internal fun anchorOf(location: BookLocation, highlight: String?, before: String?, after: String?): TextAnchor? =
    highlight?.takeIf { it.isNotBlank() }?.let { TextAnchor(location, it, before, after) }

internal fun Locator.toTextAnchor(chapterTitles: Map<String, String>): TextAnchor? =
    anchorOf(toBookLocation(chapterTitles), text.highlight, text.before, text.after)

/** A point inside a file, as a 0..1 position in the book, given the file's share of it. */
internal fun totalWithin(span: ClosedFloatingPointRange<Double>, progression: Double): Double =
    span.start + (span.endInclusive - span.start) * progression.coerceIn(0.0, 1.0)

internal fun Locator.toSearchHit(
    chapterTitles: Map<String, String>,
    resourceSpans: Map<String, ClosedFloatingPointRange<Double>>,
): SearchHit? {
    val anchor = toTextAnchor(chapterTitles) ?: return null
    val total = locations.totalProgression
        ?: resourceSpans[withoutFragment(href.toString())]?.let { totalWithin(it, locations.progression ?: 0.0) }
    return SearchHit(
        anchor = anchor.copy(location = anchor.location.copy(totalProgression = total)),
        chapterTitle = anchor.location.chapterTitle,
        totalProgression = total,
    )
}

/** Href + progression, plus the quoted text so Readium scrolls to (or decorates) that exact span. */
internal fun TextAnchor.toLocator(publication: Publication): Locator? =
    location.toLocator(publication)?.copy(text = Locator.Text(before = before, highlight = highlight, after = after))
