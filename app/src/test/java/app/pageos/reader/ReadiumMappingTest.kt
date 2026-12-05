package app.pageos.reader

import app.pageos.reader.readium.bookLocationOf
import app.pageos.reader.readium.classifyTap
import app.pageos.reader.readium.snippetOf
import app.pageos.reader.readium.toEpubPreferences
import app.pageos.ui.theme.PageTheme
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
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
}
