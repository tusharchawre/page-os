package app.pageos.reader

import app.pageos.reader.readium.anchorOf
import app.pageos.reader.readium.bookLocationOf
import app.pageos.reader.readium.highlightCss
import app.pageos.reader.readium.selectionCss
import app.pageos.reader.readium.isDark
import app.pageos.reader.readium.totalWithin
import app.pageos.reader.readium.chapterTitles
import app.pageos.reader.readium.firstContentIndex
import app.pageos.reader.readium.looksLikeCoverOrBlank
import app.pageos.reader.readium.positionIndexFor
import app.pageos.reader.readium.readiumFactor
import app.pageos.reader.readium.cssFamily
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

    @Test fun marginsAreOrderedAndNormalIsAboutEightPercent() {
        val (n, m, w) = PageMargins.entries.map { it.readiumFactor() }
        assertTrue(n < m && m < w)
        // 20px ReadiumCSS gutter on a ~390dp phone
        assertEquals(0.08, 20 * m / 390, 0.01)
    }

    @Test fun prefsMapping() {
        val p = ReaderPrefs(font = ReaderFont.Atkinson, fontScale = 9.0, lineSpacing = LineSpacing.Loose, justify = false)
            .toEpubPreferences()
        assertEquals(ReaderFont.Atkinson.cssFamily, p.fontFamily?.name)
        assertEquals(ReaderPrefs.MAX_FONT_SCALE, p.fontSize!!, 0.0)
        assertEquals(1.8, p.lineHeight!!, 0.0)
        assertEquals(TextAlign.START, p.textAlign)
        assertEquals(false, p.hyphens)
    }

    @Test fun progressionLookup() {
        val totals = listOf(0.0, 0.1, 0.25, 0.5, 0.9)
        assertEquals(-1, positionIndexFor(emptyList(), 0.3))
        assertEquals(0, positionIndexFor(totals, 0.0))
        assertEquals(0, positionIndexFor(totals, 0.05))
        assertEquals(2, positionIndexFor(totals, 0.25))
        assertEquals(3, positionIndexFor(totals, 0.89))
        assertEquals(4, positionIndexFor(totals, 1.0))
        assertEquals(0, positionIndexFor(listOf(0.2, 0.4), 0.1))
    }

    @Test fun anchorKeepsQuoteVerbatimAndNeedsText() {
        val loc = BookLocation("ch1.xhtml", 0.4)
        val a = anchorOf(loc, " the  monster ", "saw ", ", and")!!
        assertEquals(" the  monster ", a.highlight)
        assertEquals("saw ", a.before)
        assertEquals(", and", a.after)
        assertNull(anchorOf(loc, "  ", "x", "y"))
        assertNull(anchorOf(loc, null, "x", "y"))
        assertEquals(a, TextAnchor.fromJson(a.toJson()))
    }

    @Test fun hitProgressionInterpolatesWithinFile() {
        assertEquals(0.2, totalWithin(0.2..0.4, 0.0), 1e-9)
        assertEquals(0.3, totalWithin(0.2..0.4, 0.5), 1e-9)
        assertEquals(0.4, totalWithin(0.2..0.4, 1.5), 1e-9)
    }

    @Test fun highlightStylePerPageTheme() {
        val yellow = 0xFFF2C94C.toInt()
        assertEquals("background-color: rgba(242, 201, 76, 0.38) !important; mix-blend-mode: multiply;", highlightCss(yellow, dark = false))
        // Lifted 20% toward white, lower alpha, no multiply.
        assertEquals("background-color: rgba(244, 211, 111, 0.30) !important; mix-blend-mode: normal;", highlightCss(yellow, dark = true))
        assertTrue(PageTheme.Dark.isDark && PageTheme.Black.isDark)
        assertFalse(PageTheme.White.isDark || PageTheme.Sepia.isDark)
    }

    @Test fun selectionColoursAreOpaqueHexPerTheme() {
        for (t in PageTheme.entries) {
            val (bg, text) = selectionCss(t)
            assertTrue("$t bg $bg", Regex("^#[0-9A-F]{6}$").matches(bg))
            assertTrue("$t text $text", Regex("^#[0-9A-F]{6}$").matches(text))
        }
        assertEquals("#CFC6B4" to "#3B2E22", selectionCss(PageTheme.Sepia))
    }
}
