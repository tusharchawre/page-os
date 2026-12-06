package app.pageos.data.db

import androidx.room.ColumnInfo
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
    /** When this row last changed on any device (ms); set by triggers, see data/sync/SyncSql. */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index(value = ["uid"], unique = true)],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val locator: String,
    val chapterTitle: String?,
    val createdAt: Long,
    /** Same row on every device (sync). */
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(
    tableName = "highlights",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index(value = ["uid"], unique = true)],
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
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index(value = ["uid"], unique = true)],
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val startedAt: Long,
    val endedAt: Long,
    val pagesTurned: Int,
    /**
     * Readium positions read going forward (about 1,024 characters, a paperback page, each):
     * the pages Focus Protocol counts. Font size and spread don't change it.
     */
    @ColumnInfo(defaultValue = "0") val positionsRead: Int = 0,
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

/**
 * A row deleted here, so the delete reaches the other device: [kind] is book (key: file hash),
 * bookmark or highlight (key: uid). Written by triggers.
 */
@Entity(tableName = "sync_tombstones", primaryKeys = ["kind", "key"])
data class TombstoneEntity(
    val kind: String,
    val key: String,
    /** The deleted bookmark's or highlight's book, when known. */
    val bookHash: String?,
    val at: Long,
)

/** One row: 1 while sync applies the other device's rows, so the triggers leave them alone. */
@Entity(tableName = "sync_flag")
data class SyncFlagEntity(@PrimaryKey val id: Int = 0, val applying: Int = 0)

fun newUid(): String = java.util.UUID.randomUUID().toString()
