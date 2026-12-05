package app.pageos.ui.reader

import app.pageos.reader.BookLocation
import app.pageos.reader.PageInfo
import app.pageos.reader.TocItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderLabelsTest {
    @Test fun percentFloorsAndClamps() {
        assertEquals("34%", percentLabel(0.349))
        assertEquals("0%", percentLabel(0.0))
        assertEquals("100%", percentLabel(1.0))
        assertEquals("100%", percentLabel(1.2))
        assertNull(percentLabel(null))
    }

    @Test fun joinDotSkipsMissingParts() {
        assertEquals("Book I · 34%", joinDot("Book I", "34%"))
        assertEquals("34%", joinDot(" ", "34%"))
        assertEquals("Book I", joinDot("Book I", null))
        assertEquals("", joinDot(null, null))
    }

    @Test fun textPercentIsRelativeToDefault() {
        assertEquals(100, textPercent(1.1))
        assertEquals(120, textPercent(1.32))
    }

    @Test fun bookmarkIsOnPageWhenInSamePageSlice() {
        val at = BookLocation("ch2.xhtml", 0.42)
        val page = PageInfo(index = 4, count = 10) // covers 0.4..0.5
        assertTrue(isOnPage(BookLocation("ch2.xhtml", 0.45), at, page))
        assertTrue(isOnPage(BookLocation("ch2.xhtml#s1", 0.40), at, page))
        assertFalse(isOnPage(BookLocation("ch2.xhtml", 0.5), at, page))
        assertFalse(isOnPage(BookLocation("ch3.xhtml", 0.45), at, page))
        assertTrue(isOnPage(BookLocation("ch2.xhtml", 0.42), at, null))
        assertFalse(isOnPage(BookLocation("ch2.xhtml", 0.45), at, null))
    }

    private fun toc(title: String, href: String, p: Double?, depth: Int = 0) =
        TocItem(title, BookLocation(href, 0.0), depth, p)

    @Test fun currentChapterIsLastStartedEntry() {
        val t = listOf(toc("I", "a", 0.0), toc("I.1", "a#x", 0.05, 1), toc("II", "b", 0.3), toc("III", "c", 0.7))
        assertEquals(1, currentTocIndex(t, BookLocation("a", 0.9, totalProgression = 0.2)))
        assertEquals(2, currentTocIndex(t, BookLocation("b", 0.0, totalProgression = 0.3)))
        assertEquals(3, currentTocIndex(t, BookLocation("c", 0.5, totalProgression = 0.9)))
        assertEquals(-1, currentTocIndex(t, null))
        // No book-wide progression: match by file.
        val noP = t.map { it.copy(totalProgression = null) }
        assertEquals(2, currentTocIndex(noP, BookLocation("b", 0.5)))
    }

    @Test fun scrubberChapterUsesTopLevelOnly() {
        val t = listOf(toc("I", "a", 0.0), toc("I.1", "a#x", 0.05, 1), toc("II", "b", 0.3))
        assertEquals("I", chapterAt(t, 0.1)?.title)
        assertEquals("II", chapterAt(t, 0.3)?.title)
        assertNull(chapterAt(emptyList(), 0.5))
    }
}
