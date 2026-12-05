package app.pageos.data

import app.pageos.data.db.ReadingSessionEntity
import app.pageos.reader.PageInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingSpeedTest {
    private fun s(minutes: Double, pages: Int) =
        ReadingSessionEntity(bookId = "b", startedAt = 0, endedAt = (minutes * 60_000).toLong(), pagesTurned = pages)

    @Test fun bookSpeedWins() {
        assertEquals(1.5, minutesPerPage(listOf(s(10.0, 6), s(5.0, 4)), listOf(s(10.0, 100))), 1e-9)
    }

    @Test fun fallsBackToAllBooksThenDefault() {
        assertEquals(0.5, minutesPerPage(emptyList(), listOf(s(5.0, 10))), 1e-9)
        assertEquals(FALLBACK_MINUTES_PER_PAGE, minutesPerPage(emptyList(), emptyList()), 1e-9)
    }

    @Test fun speedIsClamped() {
        assertEquals(0.2, minutesPerPage(listOf(s(1.0, 100)), emptyList()), 1e-9)
        assertEquals(5.0, minutesPerPage(listOf(s(60.0, 1)), emptyList()), 1e-9)
    }

    @Test fun minutesLeftCountsPagesAfterThisOne() {
        assertEquals(12.0, minutesLeftInChapter(PageInfo(index = 2, count = 13), 1.2), 1e-9)
        assertEquals(0.0, minutesLeftInChapter(PageInfo(index = 9, count = 10), 1.2), 1e-9)
    }

    @Test fun labels() {
        assertEquals("12 min left in chapter", timeLeftLabel(12.0, " in chapter"))
        assertEquals("1 min left", timeLeftLabel(1.2))
        assertEquals("Less than a minute left", timeLeftLabel(0.6, " in chapter"))
    }
}
