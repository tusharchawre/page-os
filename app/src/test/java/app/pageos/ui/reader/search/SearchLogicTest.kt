package app.pageos.ui.reader.search

import app.pageos.reader.BookLocation
import app.pageos.reader.SearchHit
import app.pageos.reader.TextAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchLogicTest {
    private fun hit(ch: String?, before: String? = null, match: String = "pond", after: String? = null) =
        SearchHit(TextAnchor(BookLocation("a.xhtml", 0.0), match, before, after), ch, 0.5)

    @Test fun groupsConsecutiveHitsByChapter() {
        val sections = groupByChapter(listOf(hit("One"), hit("One"), hit(" "), hit(null), hit("One")))
        assertEquals(listOf("One", null, "One"), sections.map { it.title })
        assertEquals(listOf(2, 2, 1), sections.map { it.hits.size })
    }

    @Test fun shortSnippetKeptWithCollapsedWhitespace() {
        val s = snippet(hit("c", before = "the\n  quiet ", match = "pond", after = " lies\tstill"))
        assertEquals(Snippet("the quiet ", "pond", " lies still"), s)
    }

    @Test fun longContextIsCutAtWordsWithEllipses() {
        val words = (1..60).joinToString(" ") { "word$it" }
        val s = snippet(hit("c", before = "$words ", after = " $words"))
        assert(s.before.startsWith("…word")) { s.before }
        assert(s.before.endsWith("word60 ")) { s.before }
        assert(s.before.length <= 61)
        assert(s.after.startsWith(" word1 ")) { s.after }
        assert(s.after.endsWith("…") && !s.after.endsWith(" …")) { s.after }
        assert(s.after.length <= 141)
    }

    @Test fun statusLine() {
        assertNull(searchStatus("a", 0, false))
        assertEquals("3 results", searchStatus("pond", 3, true))
        assertEquals("0 results", searchStatus("pond", 0, true))
        assertEquals("1 result", searchStatus("pond", 1, false))
        assertEquals("No results for “pond”", searchStatus("pond", 0, false))
    }
}
