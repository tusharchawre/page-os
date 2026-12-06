package app.pageos.data.sync

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Sync bookkeeping kept by SQLite itself, so no write path can forget it: every local insert or
 * update stamps the row's `updatedAt`, every delete leaves a tombstone. While sync applies the
 * other device's rows (`sync_flag.applying = 1`) the triggers stand aside: those rows keep the
 * other device's times.
 */
object SyncSql {
    private const val NOW = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"
    private const val LOCAL = "(SELECT applying FROM sync_flag) = 0"

    /**
     * Android's SQLite has recursive triggers on, so the stamp's own UPDATE fires the update
     * trigger again: it only runs while the time hasn't moved forward, and always moves it
     * forward (at least +1), so it stops after one round.
     */
    private fun stamp(table: String) = listOf(
        "CREATE TRIGGER IF NOT EXISTS sync_${table}_ins AFTER INSERT ON $table WHEN $LOCAL " +
            "BEGIN UPDATE $table SET updatedAt = max($NOW, NEW.updatedAt + 1) WHERE rowid = NEW.rowid; END",
        "CREATE TRIGGER IF NOT EXISTS sync_${table}_upd AFTER UPDATE ON $table WHEN $LOCAL AND NEW.updatedAt <= OLD.updatedAt " +
            "BEGIN UPDATE $table SET updatedAt = max($NOW, OLD.updatedAt + 1) WHERE rowid = NEW.rowid; END",
    )

    /** Triggers whose text changed since they first shipped: dropped and made again on open. */
    private val REPLACED = listOf("books", "bookmarks", "highlights").flatMap { listOf("sync_${it}_ins", "sync_${it}_upd") } +
        "sync_sessions_ins"

    val TRIGGERS: List<String> = stamp("books") + stamp("bookmarks") + stamp("highlights") + listOf(
        "CREATE TRIGGER IF NOT EXISTS sync_sessions_ins AFTER INSERT ON reading_sessions WHEN $LOCAL " +
            "BEGIN UPDATE reading_sessions SET updatedAt = max($NOW, NEW.updatedAt + 1) WHERE rowid = NEW.rowid; END",
        // Importing a book again after deleting it brings it back everywhere.
        "CREATE TRIGGER IF NOT EXISTS sync_books_revive AFTER INSERT ON books WHEN $LOCAL " +
            "BEGIN DELETE FROM sync_tombstones WHERE kind = 'book' AND `key` = NEW.fileHash; END",
        "CREATE TRIGGER IF NOT EXISTS sync_books_del AFTER DELETE ON books WHEN $LOCAL " +
            "BEGIN INSERT OR REPLACE INTO sync_tombstones (kind, `key`, bookHash, at) " +
            "VALUES ('book', OLD.fileHash, OLD.fileHash, $NOW); END",
        "CREATE TRIGGER IF NOT EXISTS sync_bookmarks_del AFTER DELETE ON bookmarks WHEN $LOCAL " +
            "BEGIN INSERT OR REPLACE INTO sync_tombstones (kind, `key`, bookHash, at) " +
            "VALUES ('bookmark', OLD.uid, (SELECT fileHash FROM books WHERE id = OLD.bookId), $NOW); END",
        "CREATE TRIGGER IF NOT EXISTS sync_highlights_del AFTER DELETE ON highlights WHEN $LOCAL " +
            "BEGIN INSERT OR REPLACE INTO sync_tombstones (kind, `key`, bookHash, at) " +
            "VALUES ('highlight', OLD.uid, (SELECT fileHash FROM books WHERE id = OLD.bookId), $NOW); END",
    )

    /** Runs on every open: the flag row and the triggers (fresh installs get them here). */
    fun ensure(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO sync_flag (id, applying) VALUES (0, 0)")
        // A crash mid-apply can't leave the triggers switched off.
        db.execSQL("UPDATE sync_flag SET applying = 0")
        REPLACED.forEach { db.execSQL("DROP TRIGGER IF EXISTS $it") }
        TRIGGERS.forEach(db::execSQL)
    }

    private const val UID = "lower(hex(randomblob(16)))"

    /** v2: uid and updatedAt for sync, positionsRead (pages for Focus Protocol), tombstones. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf(
                "ALTER TABLE books ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0",
                "UPDATE books SET updatedAt = COALESCE(lastOpenedAt, addedAt)",
                "ALTER TABLE bookmarks ADD COLUMN uid TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE bookmarks ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0",
                "UPDATE bookmarks SET uid = $UID, updatedAt = createdAt",
                "CREATE UNIQUE INDEX IF NOT EXISTS index_bookmarks_uid ON bookmarks (uid)",
                "ALTER TABLE highlights ADD COLUMN uid TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE highlights ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0",
                "UPDATE highlights SET uid = $UID, updatedAt = createdAt",
                "CREATE UNIQUE INDEX IF NOT EXISTS index_highlights_uid ON highlights (uid)",
                "ALTER TABLE reading_sessions ADD COLUMN positionsRead INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE reading_sessions ADD COLUMN uid TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE reading_sessions ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0",
                "UPDATE reading_sessions SET uid = $UID, updatedAt = endedAt",
                "CREATE UNIQUE INDEX IF NOT EXISTS index_reading_sessions_uid ON reading_sessions (uid)",
                "CREATE TABLE IF NOT EXISTS sync_tombstones (`kind` TEXT NOT NULL, `key` TEXT NOT NULL, " +
                    "`bookHash` TEXT, `at` INTEGER NOT NULL, PRIMARY KEY(`kind`, `key`))",
                "CREATE TABLE IF NOT EXISTS sync_flag (`id` INTEGER NOT NULL, `applying` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            ).forEach(db::execSQL)
        }
    }
}
