package app.pageos.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import app.pageos.data.sync.SyncDao

@Database(
    entities = [
        BookEntity::class, BookmarkEntity::class, HighlightEntity::class, ReadingSessionEntity::class,
        TombstoneEntity::class, SyncFlagEntity::class,
    ],
    // v2: sync (uid, updatedAt, tombstones; data/sync/SyncSql.kt) and positionsRead.
    version = 2,
    exportSchema = true,
)
abstract class PageOsDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun bookmarks(): BookmarkDao
    abstract fun highlights(): HighlightDao
    abstract fun sessions(): ReadingSessionDao
    abstract fun sync(): SyncDao
}
