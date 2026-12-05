package app.pageos.reader.readium

import androidx.compose.ui.graphics.toArgb
import app.pageos.reader.BookLocation
import app.pageos.reader.ReaderPrefs
import app.pageos.reader.TapZone
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.ColumnCount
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
 * occurrence of the same words.
 */
internal fun BookLocation.toLocator(publication: Publication): Locator? {
    val url = Url(href) ?: return null
    val link = publication.linkWithHref(url) ?: return null
    return publication.locatorFromLink(link)?.copyWithLocations(
        progression = progression.coerceIn(0.0, 1.0),
        totalProgression = totalProgression,
    )
}

/**
 * Explicit colours rather than Readium's themes so the page matches our exact hexes.
 * Line height, justification and hyphenation only apply with publisher styles off.
 */
internal fun ReaderPrefs.toEpubPreferences() = EpubPreferences(
    backgroundColor = Color(theme.bg.toArgb()),
    textColor = Color(theme.fg.toArgb()),
    publisherStyles = false,
    fontSize = 1.1,
    lineHeight = 1.5,
    textAlign = TextAlign.JUSTIFY,
    hyphens = true,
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
