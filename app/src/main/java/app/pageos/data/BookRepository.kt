package app.pageos.data

import app.pageos.data.db.BookDao
import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BookRepository @Inject constructor(private val books: BookDao) {
    fun observeShelf(): Flow<List<BookEntity>> = books.observeAll()

    /** Unread starts the book over: progress and position are cleared. */
    suspend fun setStatus(book: BookEntity, status: ReadingStatus) = books.update(
        if (status == ReadingStatus.UNREAD) {
            book.copy(status = status, progress = 0.0, lastLocator = null, lastOpenedAt = null)
        } else {
            book.copy(status = status)
        },
    )

    /** Removes the row (bookmarks, highlights and sessions cascade), then the .epub and cover files. */
    suspend fun delete(book: BookEntity) = withContext(Dispatchers.IO) {
        books.delete(book)
        File(book.filePath).delete()
        book.coverPath?.let { File(it).delete() }
        Unit
    }
}
