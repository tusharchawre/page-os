package app.pageos.data

import app.pageos.data.db.ReadingStatus
import app.pageos.reader.BookLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingSessionsTest {
    private fun at(p: Double, href: String = "ch1.xhtml") = BookLocation(href, p)

    @Test fun keepsOnlyRealReading() {
        assertTrue(isSessionWorthKeeping(5_000, 1))
        assertFalse(isSessionWorthKeeping(4_999, 3))
        assertFalse(isSessionWorthKeeping(60_000, 0))
    }

    @Test fun countsTurnsButNotTheRestoredPage() {
        val t = ReadingSessionTracker("b")
        t.start(1_000)
        t.onLocation(at(0.1)) // restored page
        t.onLocation(at(0.2))
        t.onLocation(at(0.2, "ch1.xhtml").copy(totalProgression = 0.5)) // same spot, richer data
        t.onLocation(at(0.0, "ch2.xhtml"))
        val s = t.end(9_000)!!
        assertEquals(2, s.pagesTurned)
        assertEquals(1_000, s.startedAt)
        assertEquals(9_000, s.endedAt)
        assertEquals("b", s.bookId)
    }

    @Test fun shortOrIdleSessionsAreDropped() {
        val t = ReadingSessionTracker("b")
        t.onLocation(at(0.1))
        t.start(0)
        assertNull(t.end(60_000)) // no turns
        t.start(100_000)
        t.onLocation(at(0.2))
        assertNull(t.end(103_000)) // too short
        assertNull(t.end(200_000)) // nothing running
    }

    @Test fun turnsWhilePausedDontCount() {
        val t = ReadingSessionTracker("b")
        t.onLocation(at(0.1))
        t.onLocation(at(0.2))
        t.start(0)
        t.onLocation(at(0.3))
        assertEquals(1, t.end(10_000)!!.pagesTurned)
    }

    @Test fun countsPositionsReadGoingForwardOnly() {
        val t = ReadingSessionTracker("b")
        t.start(0)
        t.onLocation(at(0.0), 10) // restored page
        t.onLocation(at(0.1), 11)
        t.onLocation(at(0.2), 13) // two positions on one screen
        t.onLocation(at(0.5, "ch3.xhtml"), 80) // contents jump
        t.onLocation(at(0.4, "ch3.xhtml"), 79) // back a page
        t.onLocation(at(0.5, "ch3.xhtml"), null) // engine without positions
        val s = t.end(60_000)!!
        assertEquals(5, s.pagesTurned)
        assertEquals(3, s.positionsRead)
    }

    @Test fun openingMovesUnreadToReadingOnly() {
        assertEquals(ReadingStatus.READING, openedStatus(ReadingStatus.UNREAD))
        assertEquals(ReadingStatus.READING, openedStatus(ReadingStatus.READING))
        assertEquals(ReadingStatus.FINISHED, openedStatus(ReadingStatus.FINISHED))
    }
}
