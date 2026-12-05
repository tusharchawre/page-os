package app.pageos.ui.reader

import app.pageos.data.db.HighlightEntity
import app.pageos.reader.BookLocation
import app.pageos.reader.TextAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightsTest {
    private val anchor = TextAnchor(BookLocation("ch1.xhtml", 0.2), "the sea", before = "to ", after = ".")

    @Test fun marksSkipUnparseableRows() {
        val rows = listOf(
            HighlightEntity(id = 1, bookId = "b", locator = anchor.toJson(), text = "the sea", color = 0x60F2C94C, createdAt = 0),
            HighlightEntity(id = 2, bookId = "b", locator = "not json", text = "x", color = DefaultHighlightColor, createdAt = 0),
        )
        val marks = rows.toMarks()
        assertEquals(1, marks.size)
        assertEquals(1L, marks[0].id)
        assertEquals(0xFF, marks[0].color ushr 24)
        assertEquals(anchor, marks[0].anchor)
    }

    @Test fun paletteIsOpaqueAndDistinct() {
        HighlightColors.forEach { assertEquals(0xFF, it ushr 24) }
        assertEquals(4, HighlightColors.map { it and 0xFFFFFF }.toSet().size)
    }

    @Test fun hueIgnoresAlpha() {
        assertTrue(sameHue(0x60F2C94C, 0xFFF2C94C.toInt()))
        assertFalse(sameHue(HighlightColors[0], HighlightColors[1]))
        assertEquals(0xFF, highlightSwatch(HighlightColors[2]).toArgbAlpha())
    }

    private fun androidx.compose.ui.graphics.Color.toArgbAlpha() = (alpha * 255).toInt()
}
