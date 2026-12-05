package app.pageos.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderLabelsTest {
    @Test fun percentFloorsAndClamps() {
        assertEquals("34%", percentLabel(0.349))
        assertEquals("0%", percentLabel(0.0))
        assertEquals("100%", percentLabel(1.0))
        assertEquals("100%", percentLabel(1.2))
        assertNull(percentLabel(null))
    }

    @Test fun overlayFooterJoinsWhatIsKnown() {
        assertEquals("Book I · 34%", overlayFooterLabel("Book I", 0.34))
        assertEquals("34%", overlayFooterLabel(" ", 0.34))
        assertEquals("Book I", overlayFooterLabel("Book I", null))
        assertEquals("", overlayFooterLabel(null, null))
    }
}
