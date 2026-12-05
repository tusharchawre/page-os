package app.pageos.data

import app.pageos.data.db.BookDao
import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeDao : BookDao {
        val updated = mutableListOf<BookEntity>()
        val deleted = mutableListOf<BookEntity>()
        override fun observeAll(): Flow<List<BookEntity>> = emptyFlow()
        override suspend fun get(id: String): BookEntity? = null
        override suspend fun findByHash(hash: String): BookEntity? = null
        override suspend fun insert(book: BookEntity) = Unit
        override suspend fun update(book: BookEntity) { updated += book }
        override suspend fun savePosition(id: String, locator: String, progress: Double, at: Long, status: ReadingStatus) = Unit
        override suspend fun delete(book: BookEntity) { deleted += book }
    }

    private val dao = FakeDao()
    private val repo = BookRepository(dao)
    private val reading = BookEntity(
        "id", "T", null, "f", null, "h", 0L,
        lastOpenedAt = 5, progress = 0.4, lastLocator = "{}", status = ReadingStatus.READING,
    )

    @Test fun deleteRemovesRowAndFiles() = runBlocking {
        val epub = tmp.newFile("id.epub")
        val cover = tmp.newFile("id.jpg")
        val book = reading.copy(filePath = epub.path, coverPath = cover.path)
        repo.delete(book)
        assertEquals(listOf(book), dao.deleted)
        assertFalse(epub.exists())
        assertFalse(cover.exists())
    }

    @Test fun markFinishedKeepsPosition() = runBlocking {
        repo.setStatus(reading, ReadingStatus.FINISHED)
        assertEquals(reading.copy(status = ReadingStatus.FINISHED), dao.updated.single())
    }

    @Test fun markUnreadStartsOver() = runBlocking {
        repo.setStatus(reading, ReadingStatus.UNREAD)
        val b = dao.updated.single()
        assertEquals(ReadingStatus.UNREAD, b.status)
        assertEquals(0.0, b.progress, 0.0)
        assertNull(b.lastLocator)
        assertNull(b.lastOpenedAt)
    }
}
