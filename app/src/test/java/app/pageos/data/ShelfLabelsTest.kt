package app.pageos.data

import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfLabelsTest {
    private fun book(progress: Double, status: ReadingStatus = ReadingStatus.READING) =
        BookEntity("id", "T", null, "f", null, "h", 0L, progress = progress, status = status)

    @Test fun unopenedIsNew() = assertEquals("New", book(0.0, ReadingStatus.UNREAD).shelfLabel())
    @Test fun percentFloors() = assertEquals("62%", book(0.629).shelfLabel())
    @Test fun tinyProgressShowsOnePercent() = assertEquals("1%", book(0.002).shelfLabel())
    @Test fun nearlyDoneNeverShowsHundred() = assertEquals("99%", book(0.999).shelfLabel())
    @Test fun finishedWins() = assertEquals("Finished", book(0.4, ReadingStatus.FINISHED).shelfLabel())
}
