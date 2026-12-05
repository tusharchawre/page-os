package app.pageos.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookLocationTest {
    @Test fun roundTrips() {
        val loc = BookLocation("OEBPS/ch02.xhtml", 0.25, 0.34, "Book II", "Begin the morning")
        assertEquals(loc, BookLocation.fromJson(loc.toJson()))
    }
    @Test fun ignoresUnknownKeys() =
        assertEquals("a.xhtml", BookLocation.fromJson("""{"href":"a.xhtml","progression":0.0,"extra":1}""")?.href)
    @Test fun badJsonIsNull() = assertNull(BookLocation.fromJson("not json"))
    @Test fun nullIsNull() = assertNull(BookLocation.fromJson(null))
}

class TextAnchorTest {
    @Test fun roundTrips() {
        val a = TextAnchor(BookLocation("a.xhtml", 0.5), "the fiercest boars", "encounter ", ". At the")
        assertEquals(a, TextAnchor.fromJson(a.toJson()))
    }
    @Test fun badJsonIsNull() = assertNull(TextAnchor.fromJson("{"))
}
