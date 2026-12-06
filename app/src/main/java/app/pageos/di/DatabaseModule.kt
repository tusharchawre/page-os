package app.pageos.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import app.pageos.data.db.BookDao
import app.pageos.data.db.BookmarkDao
import app.pageos.data.db.HighlightDao
import app.pageos.data.db.PageOsDatabase
import app.pageos.data.db.ReadingSessionDao
import app.pageos.data.sync.SyncDao
import app.pageos.data.sync.SyncSql
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): PageOsDatabase =
        Room.databaseBuilder(context, PageOsDatabase::class.java, "pageos.db")
            .addMigrations(SyncSql.MIGRATION_1_2)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) = SyncSql.ensure(db)
            })
            .build()

    @Provides fun bookDao(db: PageOsDatabase): BookDao = db.books()
    @Provides fun bookmarkDao(db: PageOsDatabase): BookmarkDao = db.bookmarks()
    @Provides fun highlightDao(db: PageOsDatabase): HighlightDao = db.highlights()
    @Provides fun sessionDao(db: PageOsDatabase): ReadingSessionDao = db.sessions()
    @Provides fun syncDao(db: PageOsDatabase): SyncDao = db.sync()
}
