package app.pageos.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ReadingStatus { UNREAD, READING, FINISHED }

/**
 * One imported EPUB. The file and cover live in app-private storage
 * (filesDir/books/<id>.epub, filesDir/covers/<id>.jpg).
 * [lastLocator] is an engine-neutral JSON position: chapter href, progression
 * within it and a short text snippet, so any ReaderEngine can find the spot.
 */
@Entity(tableName = "books", indices = [Index(value = ["fileHash"], unique = true)])
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val filePath: String,
    val coverPath: String?,
    /** SHA-256 of the file; blocks duplicate imports. */
    val fileHash: String,
    val addedAt: Long,
    val lastOpenedAt: Long? = null,
    /** Fraction of the whole book read, 0..1. */
    val progress: Double = 0.0,
    val lastLocator: String? = null,
    val status: ReadingStatus = ReadingStatus.UNREAD,
    val language: String? = null,
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val locator: String,
    val chapterTitle: String?,
    val createdAt: Long,
)

@Entity(
    tableName = "highlights",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")],
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    /** Carries the text range. */
    val locator: String,
    val text: String,
    /** ARGB colour. */
    val color: Int,
    val note: String? = null,
    val createdAt: Long,
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")],
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val startedAt: Long,
    val endedAt: Long,
    val pagesTurned: Int,
)
