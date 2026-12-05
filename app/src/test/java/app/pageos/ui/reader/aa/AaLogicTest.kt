package app.pageos.ui.reader.aa

import app.pageos.reader.LineSpacing
import app.pageos.reader.PageMargins
import app.pageos.reader.ReaderPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

class AaLogicTest {
    @Test fun percentIsRelativeToDefaultScale() {
        assertEquals("100%", sizePercentLabel(ReaderPrefs.DEFAULT_FONT_SCALE))
        assertEquals("109%", sizePercentLabel(1.2))
        assertEquals("68%", sizePercentLabel(ReaderPrefs.MIN_FONT_SCALE))
        assertEquals("227%", sizePercentLabel(ReaderPrefs.MAX_FONT_SCALE))
    }

    @Test fun snapRoundsToSliderGridAndClamps() {
        assertEquals(1.15, snapScale(1.15f.toDouble()), 0.0)
        assertEquals(1.1, snapScale(1.12), 0.0)
        assertEquals(ReaderPrefs.MIN_FONT_SCALE, snapScale(0.1), 0.0)
        assertEquals(ReaderPrefs.MAX_FONT_SCALE, snapScale(9.0), 0.0)
    }

    @Test fun buttonStepsStayOnGridAndClamp() {
        assertEquals(1.2, stepScale(1.1, SCALE_BUTTON_STEP), 0.0)
        assertEquals(1.0, stepScale(1.1, -SCALE_BUTTON_STEP), 0.0)
        assertEquals(ReaderPrefs.MAX_FONT_SCALE, stepScale(2.45, SCALE_BUTTON_STEP), 0.0)
        assertEquals(ReaderPrefs.MIN_FONT_SCALE, stepScale(0.8, -SCALE_BUTTON_STEP), 0.0)
    }

    @Test fun sliderStepsCountInteriorStops() {
        assertEquals(34, sliderSteps(ReaderPrefs.MIN_FONT_SCALE, ReaderPrefs.MAX_FONT_SCALE, SCALE_SLIDER_STEP))
    }

    @Test fun segmentLabels() {
        assertEquals(listOf("1.35", "1.55", "1.8"), LineSpacing.entries.map { it.label() })
        assertEquals("Tight line spacing", LineSpacing.Tight.description())
        assertEquals(listOf("S", "M", "L"), PageMargins.entries.map { it.label() })
        assertEquals("Narrow margins", PageMargins.Narrow.description())
    }
}
