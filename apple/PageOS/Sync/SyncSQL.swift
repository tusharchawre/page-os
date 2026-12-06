import GRDB

/// Sync bookkeeping kept by SQLite itself, same as Android's SyncSql.kt: local inserts and
/// updates stamp `updatedAt`, deletes leave tombstones. While sync applies the other device's
/// rows (`sync_flag.applying = 1`) the triggers stand aside, so those rows keep their times.
enum SyncSQL {
    private static let now = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"
    private static let local = "(SELECT applying FROM sync_flag) = 0"
    private static let uid = "lower(hex(randomblob(16)))"

    static let migrationV2 = """
    ALTER TABLE books ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0;
    UPDATE books SET updatedAt = COALESCE(lastOpenedAt, addedAt);
    ALTER TABLE bookmarks ADD COLUMN uid TEXT NOT NULL DEFAULT '';
    ALTER TABLE bookmarks ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0;
    UPDATE bookmarks SET uid = \(uid), updatedAt = createdAt;
    CREATE UNIQUE INDEX index_bookmarks_uid ON bookmarks (uid);
    ALTER TABLE highlights ADD COLUMN uid TEXT NOT NULL DEFAULT '';
    ALTER TABLE highlights ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0;
    UPDATE highlights SET uid = \(uid), updatedAt = createdAt;
    CREATE UNIQUE INDEX index_highlights_uid ON highlights (uid);
    ALTER TABLE reading_sessions ADD COLUMN uid TEXT NOT NULL DEFAULT '';
    ALTER TABLE reading_sessions ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0;
    UPDATE reading_sessions SET uid = \(uid), updatedAt = endedAt;
    CREATE UNIQUE INDEX index_reading_sessions_uid ON reading_sessions (uid);
    CREATE TABLE sync_tombstones (kind TEXT NOT NULL, key TEXT NOT NULL, bookHash TEXT, at INTEGER NOT NULL, PRIMARY KEY (kind, key));
    CREATE TABLE sync_flag (id INTEGER NOT NULL PRIMARY KEY, applying INTEGER NOT NULL);
    """

    private static func stamp(_ t: String) -> [String] {
        // Safe with recursive triggers on (as on Android): runs only while the time hasn't moved
        // forward, and always moves it forward, so it stops after one round.
        ["CREATE TRIGGER IF NOT EXISTS sync_\(t)_ins AFTER INSERT ON \(t) WHEN \(local) BEGIN UPDATE \(t) SET updatedAt = max(\(now), NEW.updatedAt + 1) WHERE rowid = NEW.rowid; END",
         "CREATE TRIGGER IF NOT EXISTS sync_\(t)_upd AFTER UPDATE ON \(t) WHEN \(local) AND NEW.updatedAt <= OLD.updatedAt BEGIN UPDATE \(t) SET updatedAt = max(\(now), OLD.updatedAt + 1) WHERE rowid = NEW.rowid; END"]
    }

    private static func tombstone(_ table: String, _ kind: String) -> String {
        "CREATE TRIGGER IF NOT EXISTS sync_\(table)_del AFTER DELETE ON \(table) WHEN \(local) BEGIN INSERT OR REPLACE INTO sync_tombstones (kind, key, bookHash, at) VALUES ('\(kind)', OLD.uid, (SELECT fileHash FROM books WHERE id = OLD.bookId), \(now)); END"
    }

    static let triggers: [String] = stamp("books") + stamp("bookmarks") + stamp("highlights") + [
        "CREATE TRIGGER IF NOT EXISTS sync_sessions_ins AFTER INSERT ON reading_sessions WHEN \(local) BEGIN UPDATE reading_sessions SET updatedAt = max(\(now), NEW.updatedAt + 1) WHERE rowid = NEW.rowid; END",
        // Importing a book again after deleting it brings it back everywhere.
        "CREATE TRIGGER IF NOT EXISTS sync_books_revive AFTER INSERT ON books WHEN \(local) BEGIN DELETE FROM sync_tombstones WHERE kind = 'book' AND key = NEW.fileHash; END",
        "CREATE TRIGGER IF NOT EXISTS sync_books_del AFTER DELETE ON books WHEN \(local) BEGIN INSERT OR REPLACE INTO sync_tombstones (kind, key, bookHash, at) VALUES ('book', OLD.fileHash, OLD.fileHash, \(now)); END",
        tombstone("bookmarks", "bookmark"),
        tombstone("highlights", "highlight"),
    ]

    /// On every open: the flag row (reset, so a crash mid-apply can't leave triggers off) and the triggers.
    static func ensure(_ db: Database) throws {
        try db.execute(sql: "INSERT OR IGNORE INTO sync_flag (id, applying) VALUES (0, 0)")
        try db.execute(sql: "UPDATE sync_flag SET applying = 0")
        for t in ["books", "bookmarks", "highlights"] {
            try db.execute(sql: "DROP TRIGGER IF EXISTS sync_\(t)_ins; DROP TRIGGER IF EXISTS sync_\(t)_upd")
        }
        try db.execute(sql: "DROP TRIGGER IF EXISTS sync_sessions_ins")
        for t in triggers { try db.execute(sql: t) }
    }
}
