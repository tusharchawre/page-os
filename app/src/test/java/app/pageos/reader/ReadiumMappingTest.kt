package app.pageos.reader

import app.pageos.reader.readium.bookLocationOf
import app.pageos.reader.readium.chapterTitles
import app.pageos.reader.readium.firstContentIndex
import app.pageos.reader.readium.looksLikeCoverOrBlank
import app.pageos.reader.readium.classifyTap
import app.pageos.reader.readium.snippetOf
import app.pageos.reader.readium.toEpubPreferences
import app.pageos.ui.theme.PageTheme
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.readium.r2.navigator.preferences.TextAlign

class ReadiumMappingTest {
    @Test fun tapThirds() {
        assertEquals(TapZone.Left, classifyTap(0f, 900))
        assertEquals(TapZone.Left, classifyTap(299f, 900))
        assertEquals(TapZone.Centre, classifyTap(300f, 900))
        assertEquals(TapZone.Centre, classifyTap(600f, 900))
        assertEquals(TapZone.Right, classifyTap(601f, 900))
        assertEquals(TapZone.Right, classifyTap(899f, 900))
    }

    @Test fun unmeasuredViewIsCentre() = assertEquals(TapZone.Centre, classifyTap(10f, 0))

    @Test fun snippetPrefersHighlightThenAfterThenBefore() {
        assertEquals("the highlight", snippetOf("  the\nhighlight ", "before", "after"))
        assertEquals("after text", snippetOf(null, "before", "after   text"))
        assertEquals("before", snippetOf(" ", "before", ""))
        assertNull(snippetOf(null, null, "  "))
    }

    @Test fun longSnippetsCutAtWordBoundary() {
        val words = (1..30).joinToString(" ") { "word$it" }
        val after = snippetOf(null, null, words)!!
        assertTrue(after.length <= 60)
        assertTrue(words.startsWith(after))
        assertTrue(Regex(".*word\\d+").matches(after))
        val before = snippetOf(null, words, null)!!
        assertTrue(before.length <= 60)
        assertTrue(words.endsWith(before))
        assertTrue(before.startsWith("word"))
    }

    @Test fun bookLocationClampsAndDefaults() {
        val loc = bookLocationOf("OEBPS/ch02.xhtml", null, 1.2, "  ", null, null, "It was")
        assertEquals("OEBPS/ch02.xhtml", loc.href)
        assertEquals(0.0, loc.progression, 0.0)
        assertEquals(1.0, loc.totalProgression!!, 0.0)
        assertNull(loc.chapterTitle)
        assertEquals("It was", loc.textSnippet)
    }

    @Test fun prefsUseExactThemeColours() {
        val p = ReaderPrefs(theme = PageTheme.Dark).toEpubPreferences()
        assertEquals(PageTheme.Dark.bg.toArgb(), p.backgroundColor!!.int)
        assertEquals(PageTheme.Dark.fg.toArgb(), p.textColor!!.int)
        assertEquals(false, p.publisherStyles)
        assertEquals(false, p.scroll)
        assertEquals(TextAlign.JUSTIFY, p.textAlign)
    }

    @Test fun coverAndBlankPages() {
        val head = "<html><head><title>The Meditations of Marcus Aurelius, a very long title</title><style>p{}</style></head>"
        assertTrue(looksLikeCoverOrBlank("$head<body><div><img src=\"cover.jpg\" alt=\"Cover\"/></div></body></html>"))
        assertTrue(looksLikeCoverOrBlank("$head<body><svg><image href=\"c.jpg\"/></svg></body></html>"))
        assertTrue(looksLikeCoverOrBlank("$head<body> &nbsp; <p></p></body></html>"))
        assertFalse(looksLikeCoverOrBlank("$head<body><p>Short</p></body></html>"))
        val prose = "From my grandfather Verus I learned good morals and the government of my temper."
        assertFalse(looksLikeCoverOrBlank("$head<body><img src=\"orn.png\"/><p>$prose</p></body></html>"))
    }

    @Test fun firstContentSkipsAtMostThreeLeadingCovers() {
        assertEquals(0, firstContentIndex(5) { false })
        assertEquals(1, firstContentIndex(5) { it == 0 })
        assertEquals(2, firstContentIndex(5) { it < 2 })
        assertEquals(3, firstContentIndex(10) { true })
        assertEquals(1, firstContentIndex(2) { true })
        assertEquals(0, firstContentIndex(1) { true })
        assertEquals(0, firstContentIndex(0) { true })
    }

    @Test fun chapterTitlesMatchFileThenCarryForward() {
        val order = listOf("cover.xhtml", "ch1.xhtml", "ch1b.xhtml", "ch2.xhtml")
        val toc = listOf(
            "ch1.xhtml#start" to "Book One",
            "ch1.xhtml#later" to "Book One, part 2",
            "ch2.xhtml" to "Book Two",
            "ch2.xhtml#x" to " ",
        )
        val titles = chapterTitles(order, toc)
        assertNull(titles["cover.xhtml"])
        assertEquals("Book One", titles["ch1.xhtml"])
        assertEquals("Book One", titles["ch1b.xhtml"])
        assertEquals("Book Two", titles["ch2.xhtml"])
    }
}
