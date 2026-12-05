package app.pageos.data

import app.pageos.data.db.BookDao
import app.pageos.data.db.BookEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BookRepository @Inject constructor(private val books: BookDao) {
    fun observeShelf(): Flow<List<BookEntity>> = books.observeAll()
}
