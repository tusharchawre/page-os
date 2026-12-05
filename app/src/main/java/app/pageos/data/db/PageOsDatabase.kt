package app.pageos.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [BookEntity::class, BookmarkEntity::class, HighlightEntity::class, ReadingSessionEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class PageOsDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun bookmarks(): BookmarkDao
    abstract fun highlights(): HighlightDao
    abstract fun sessions(): ReadingSessionDao
}
