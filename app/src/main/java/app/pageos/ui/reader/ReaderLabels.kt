package app.pageos.ui.reader

import app.pageos.data.db.BookmarkEntity
import app.pageos.reader.BookLocation
import app.pageos.reader.PageInfo
import app.pageos.reader.ReaderPrefs
import app.pageos.reader.TocItem
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Book progress for the footer and overlay, e.g. "34%". Null when the engine doesn't know it yet. */
fun percentLabel(totalProgression: Double?): String? =
    totalProgression?.let { "${floor(it.coerceIn(0.0, 1.0) * 100).toInt()}%" }

/** "Book II · 12 min left", dropping whichever part is missing. */
fun joinDot(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")

/** Pinch pill value: text size relative to the default, e.g. 120 for "Text 120%". */
fun textPercent(fontScale: Double): Int = (fontScale / ReaderPrefs.DEFAULT_FONT_SCALE * 100).roundToInt()

private fun String.withoutFragment() = substringBefore('#')

/** True when [mark] falls on the page currently shown at [at] (same chapter, same page slice). */
fun isOnPage(mark: BookLocation, at: BookLocation, page: PageInfo?): Boolean {
    if (mark.href.withoutFragment() != at.href.withoutFragment()) return false
    if (page == null || page.count <= 0) return abs(mark.progression - at.progression) < 1e-3
    return floor(mark.progression * page.count).toInt().coerceIn(0, page.count - 1) == page.index
}

fun bookmarksOnPage(marks: List<BookmarkEntity>, at: BookLocation?, page: PageInfo?): List<BookmarkEntity> =
    if (at == null) emptyList()
    else marks.filter { m -> BookLocation.fromJson(m.locator)?.let { isOnPage(it, at, page) } == true }

/**
 * Index of the TOC entry being read: the last entry starting at or before the position.
 * Falls back to the last entry in the same file when the engine has no book-wide progression.
 */
fun currentTocIndex(toc: List<TocItem>, at: BookLocation?): Int {
    if (at == null) return -1
    val p = at.totalProgression
    if (p != null && toc.any { it.totalProgression != null }) {
        return toc.indexOfLast { (it.totalProgression ?: Double.MAX_VALUE) <= p + 1e-9 }
    }
    return toc.indexOfLast { it.location.href.withoutFragment() == at.href.withoutFragment() }
}

/** Top-level chapter at book position [p], for the scrubber label. */
fun chapterAt(toc: List<TocItem>, p: Double): TocItem? =
    toc.lastOrNull { it.depth == 0 && (it.totalProgression ?: Double.MAX_VALUE) <= p + 1e-9 }
