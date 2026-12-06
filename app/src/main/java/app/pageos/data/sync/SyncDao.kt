package app.pageos.data.sync

import androidx.room.Dao
import androidx.room.Query
import app.pageos.data.db.BookEntity
import app.pageos.data.db.BookmarkEntity
import app.pageos.data.db.HighlightEntity
import app.pageos.data.db.ReadingSessionEntity
import app.pageos.data.db.TombstoneEntity

data class BookmarkRow(
    val fileHash: String,
    val uid: String,
    val locator: String,
    val chapterTitle: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

data class HighlightRow(
    val fileHash: String,
    val uid: String,
    val locator: String,
    val text: String,
    val color: Int,
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

data class SessionRow(
    val fileHash: String,
    val uid: String,
    val startedAt: Long,
    val endedAt: Long,
    val pagesTurned: Int,
    val positionsRead: Int,
    val updatedAt: Long,
)

@Dao
interface SyncDao {
    // Changed since (this device's clock).
    @Query("SELECT * FROM books WHERE updatedAt >= :since")
    suspend fun booksSince(since: Long): List<BookEntity>

    @Query(
        "SELECT k.fileHash, m.uid, m.locator, m.chapterTitle, m.createdAt, m.updatedAt " +
            "FROM bookmarks m JOIN books k ON k.id = m.bookId WHERE m.updatedAt >= :since",
    )
    suspend fun bookmarksSince(since: Long): List<BookmarkRow>

    @Query(
        "SELECT k.fileHash, h.uid, h.locator, h.text, h.color, h.note, h.createdAt, h.updatedAt " +
            "FROM highlights h JOIN books k ON k.id = h.bookId WHERE h.updatedAt >= :since",
    )
    suspend fun highlightsSince(since: Long): List<HighlightRow>

    @Query(
        "SELECT k.fileHash, s.uid, s.startedAt, s.endedAt, s.pagesTurned, s.positionsRead, s.updatedAt " +
            "FROM reading_sessions s JOIN books k ON k.id = s.bookId WHERE s.updatedAt >= :since",
    )
    suspend fun sessionsSince(since: Long): List<SessionRow>

    @Query("SELECT * FROM sync_tombstones WHERE at >= :since")
    suspend fun tombstonesSince(since: Long): List<TombstoneEntity>

    @Query("SELECT fileHash FROM books")
    suspend fun hashes(): List<String>

    // Applying the other device's rows.
    @Query("UPDATE sync_flag SET applying = :applying")
    suspend fun setApplying(applying: Int)

    @Query("SELECT * FROM books WHERE fileHash = :hash")
    suspend fun book(hash: String): BookEntity?

    @Query("SELECT * FROM sync_tombstones WHERE kind = :kind AND `key` = :key")
    suspend fun tombstone(kind: String, key: String): TombstoneEntity?

    @Query("INSERT OR REPLACE INTO sync_tombstones (kind, `key`, bookHash, at) VALUES (:kind, :key, :bookHash, :at)")
    suspend fun putTombstone(kind: String, key: String, bookHash: String?, at: Long)

    @Query(
        "UPDATE books SET title = :title, author = :author, addedAt = :addedAt, lastOpenedAt = :lastOpenedAt, " +
            "progress = :progress, lastLocator = :lastLocator, status = :status, language = :language, " +
            "updatedAt = :updatedAt WHERE fileHash = :hash",
    )
    suspend fun updateBook(
        hash: String, title: String, author: String?, addedAt: Long, lastOpenedAt: Long?, progress: Double,
        lastLocator: String?, status: String, language: String?, updatedAt: Long,
    )

    @Query("DELETE FROM books WHERE fileHash = :hash")
    suspend fun deleteBook(hash: String)

    @Query("SELECT * FROM bookmarks WHERE uid = :uid")
    suspend fun bookmark(uid: String): BookmarkEntity?

    @Query(
        "INSERT OR REPLACE INTO bookmarks (id, bookId, locator, chapterTitle, createdAt, uid, updatedAt) " +
            "VALUES ((SELECT id FROM bookmarks WHERE uid = :uid), :bookId, :locator, :chapterTitle, :createdAt, :uid, :updatedAt)",
    )
    suspend fun putBookmark(uid: String, bookId: String, locator: String, chapterTitle: String?, createdAt: Long, updatedAt: Long)

    @Query("DELETE FROM bookmarks WHERE uid = :uid")
    suspend fun deleteBookmark(uid: String)

    @Query("SELECT * FROM highlights WHERE uid = :uid")
    suspend fun highlight(uid: String): HighlightEntity?

    @Query(
        "INSERT OR REPLACE INTO highlights (id, bookId, locator, text, color, note, createdAt, uid, updatedAt) " +
            "VALUES ((SELECT id FROM highlights WHERE uid = :uid), :bookId, :locator, :text, :color, :note, :createdAt, :uid, :updatedAt)",
    )
    suspend fun putHighlight(
        uid: String, bookId: String, locator: String, text: String, color: Int, note: String?, createdAt: Long, updatedAt: Long,
    )

    @Query("DELETE FROM highlights WHERE uid = :uid")
    suspend fun deleteHighlight(uid: String)

    @Query("SELECT * FROM reading_sessions WHERE uid = :uid")
    suspend fun session(uid: String): ReadingSessionEntity?

    @Query(
        "INSERT OR IGNORE INTO reading_sessions (bookId, startedAt, endedAt, pagesTurned, positionsRead, uid, updatedAt) " +
            "VALUES (:bookId, :startedAt, :endedAt, :pagesTurned, :positionsRead, :uid, :updatedAt)",
    )
    suspend fun putSession(bookId: String, startedAt: Long, endedAt: Long, pagesTurned: Int, positionsRead: Int, uid: String, updatedAt: Long)
}
