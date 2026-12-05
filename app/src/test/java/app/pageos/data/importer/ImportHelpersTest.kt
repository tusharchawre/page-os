package app.pageos.data.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportHelpersTest {
    @Test fun titleDropsExtension() = assertEquals("Dune", fallbackTitle("Dune.epub"))
    @Test fun titleKeepsInnerDots() = assertEquals("Mr. Robot", fallbackTitle("Mr. Robot.EPUB"))
    @Test fun titleFallsBackToUntitled() {
        assertEquals("Untitled", fallbackTitle(null))
        assertEquals("Untitled", fallbackTitle(".epub"))
    }

    @Test fun smallCoverIsNotUpscaled() = assertEquals(600 to 900, scaledSize(600, 900, 1200))
    @Test fun tallCoverFitsLongSide() = assertEquals(800 to 1200, scaledSize(1600, 2400, 1200))
    @Test fun wideCoverFitsLongSide() = assertEquals(1200 to 600, scaledSize(3000, 1500, 1200))
}
