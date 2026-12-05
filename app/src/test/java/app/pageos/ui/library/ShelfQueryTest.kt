package app.pageos.ui.library

import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShelfQueryTest {
    private fun book(
        id: String,
        title: String = id,
        author: String? = null,
        addedAt: Long = 0,
        lastOpenedAt: Long? = null,
        status: ReadingStatus = ReadingStatus.UNREAD,
    ) = BookEntity(id, title, author, "f", null, "h$id", addedAt, lastOpenedAt = lastOpenedAt, status = status)

    private fun List<BookEntity>.ids() = map { it.id }

    @Test fun recentIsLastOpenedDescNullsLastThenAddedDesc() {
        val books = listOf(
            book("old-import", addedAt = 1),
            book("opened-early", addedAt = 2, lastOpenedAt = 10),
            book("new-import", addedAt = 5),
            book("opened-late", addedAt = 0, lastOpenedAt = 20),
        )
        assertEquals(
            listOf("opened-late", "opened-early", "new-import", "old-import"),
            books.query(ShelfSort.Recent, ShelfFilter.All).ids(),
        )
    }

    @Test fun titleIgnoresCaseAndLeadingArticles() {
        val books = listOf(book("1", "The Zebra"), book("2", "an apple"), book("3", "Middlemarch"), book("4", "A Bee"), book("5", "Theory"))
        assertEquals(listOf("2", "4", "3", "5", "1"), books.query(ShelfSort.Title, ShelfFilter.All).ids())
    }

    @Test fun articleOnlyStrippedAsWholeWord() {
        assertEquals("theory", titleSortKey("Theory"))
        assertEquals("andes", titleSortKey("Andes"))
        assertEquals("hobbit", titleSortKey("  The   Hobbit"))
    }

    @Test fun authorIsCaseInsensitiveNullsLastThenTitle() {
        val books = listOf(
            book("1", "Zed", author = null),
            book("2", "The Dispossessed", author = "ursula Le Guin"),
            book("3", "Persuasion", author = "Austen"),
            book("4", "A Wizard", author = "Ursula Le Guin"),
        )
        assertEquals(listOf("3", "2", "4", "1"), books.query(ShelfSort.Author, ShelfFilter.All).ids())
    }

    @Test fun filtersByStatus() {
        val books = listOf(
            book("u", status = ReadingStatus.UNREAD),
            book("r", status = ReadingStatus.READING),
            book("f", status = ReadingStatus.FINISHED),
        )
        assertEquals(listOf("r"), books.query(ShelfSort.Title, ShelfFilter.Reading).ids())
        assertEquals(listOf("u"), books.query(ShelfSort.Title, ShelfFilter.Unread).ids())
        assertEquals(listOf("f"), books.query(ShelfSort.Title, ShelfFilter.Finished).ids())
        assertEquals(3, books.query(ShelfSort.Title, ShelfFilter.All).size)
    }

    @Test fun heroIsMostRecentlyOpenedReadingBook() {
        val books = listOf(
            book("finished-latest", lastOpenedAt = 99, status = ReadingStatus.FINISHED),
            book("reading-old", lastOpenedAt = 10, status = ReadingStatus.READING),
            book("reading-new", lastOpenedAt = 20, status = ReadingStatus.READING),
            book("reading-never-opened", status = ReadingStatus.READING),
        )
        assertEquals("reading-new", books.continueReading()?.id)
    }

    @Test fun noHeroWithoutAnOpenedReadingBook() {
        assertNull(listOf(book("a"), book("b", status = ReadingStatus.READING)).continueReading())
    }
}
