import Foundation
import GRDB

/// Where the library lives: ~/Library/Application Support/PageOS/{pageos.sqlite, books/, covers/}.
enum Storage {
    static let root: URL = {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let dir = base.appendingPathComponent("PageOS", isDirectory: true)
        for sub in ["books", "covers"] {
            try? FileManager.default.createDirectory(at: dir.appendingPathComponent(sub), withIntermediateDirectories: true)
        }
        return dir
    }()
    static var books: URL { root.appendingPathComponent("books", isDirectory: true) }
    static var covers: URL { root.appendingPathComponent("covers", isDirectory: true) }
}

/// SQLite via GRDB. The schema matches Android's Room v2 column for column (v2: sync). Foreign keys cascade on book delete, like Room.
final class AppDatabase: Sendable {
    let writer: any DatabaseWriter

    init(_ writer: any DatabaseWriter) throws {
        self.writer = writer
        try Self.migrator.migrate(writer)
        try writer.write { try SyncSQL.ensure($0) }
    }

    static let shared: AppDatabase = {
        let path = Storage.root.appendingPathComponent("pageos.sqlite").path
        do { return try AppDatabase(DatabasePool(path: path)) } catch { fatalError("Database: \(error)") }
    }()

    static func inMemory() throws -> AppDatabase { try AppDatabase(DatabaseQueue()) }

    private static var migrator: DatabaseMigrator {
        var m = DatabaseMigrator()
        m.registerMigration("v1") { db in
            try db.execute(sql: """
            CREATE TABLE books (
              id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT, filePath TEXT NOT NULL,
              coverPath TEXT, fileHash TEXT NOT NULL, addedAt INTEGER NOT NULL, lastOpenedAt INTEGER,
              progress REAL NOT NULL DEFAULT 0, lastLocator TEXT, status TEXT NOT NULL DEFAULT 'UNREAD', language TEXT);
            CREATE UNIQUE INDEX index_books_fileHash ON books (fileHash);
            CREATE TABLE bookmarks (
              id INTEGER PRIMARY KEY AUTOINCREMENT, bookId TEXT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
              locator TEXT NOT NULL, chapterTitle TEXT, createdAt INTEGER NOT NULL);
            CREATE INDEX index_bookmarks_bookId ON bookmarks (bookId);
            CREATE TABLE highlights (
              id INTEGER PRIMARY KEY AUTOINCREMENT, bookId TEXT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
              locator TEXT NOT NULL, text TEXT NOT NULL, color INTEGER NOT NULL, note TEXT, createdAt INTEGER NOT NULL);
            CREATE INDEX index_highlights_bookId ON highlights (bookId);
            CREATE TABLE reading_sessions (
              id INTEGER PRIMARY KEY AUTOINCREMENT, bookId TEXT NOT NULL REFERENCES books(id) ON DELETE CASCADE,
              startedAt INTEGER NOT NULL, endedAt INTEGER NOT NULL, pagesTurned INTEGER NOT NULL,
              positionsRead INTEGER NOT NULL DEFAULT 0);
            CREATE INDEX index_reading_sessions_bookId ON reading_sessions (bookId);
            """)
        }
        m.registerMigration("v2-sync") { db in try db.execute(sql: SyncSQL.migrationV2) }
        return m
    }
}

// MARK: - Queries used by the screens

extension AppDatabase {
    func observeBooks() -> AsyncValueObservation<[Book]> {
        ValueObservation.tracking { db in try Book.fetchAll(db) }.values(in: writer)
    }

    func observeBookmarks(_ bookId: String) -> AsyncValueObservation<[Bookmark]> {
        ValueObservation.tracking { db in
            try Bookmark.filter(Column("bookId") == bookId).order(Column("createdAt").desc).fetchAll(db)
        }.values(in: writer)
    }

    func observeHighlights(_ bookId: String) -> AsyncValueObservation<[Highlight]> {
        ValueObservation.tracking { db in
            try Highlight.filter(Column("bookId") == bookId).order(Column("createdAt").desc).fetchAll(db)
        }.values(in: writer)
    }

    func book(_ id: String) async throws -> Book? { try await writer.read { try Book.fetchOne($0, key: id) } }
    func book(hash: String) async throws -> Book? {
        try await writer.read { try Book.filter(Column("fileHash") == hash).fetchOne($0) }
    }
    func save(_ book: Book) async throws { try await writer.write { try book.save($0) } }

    func savePosition(bookId: String, locator: String, progress: Double, at: Int64) async throws {
        try await writer.write {
            try $0.execute(sql: "UPDATE books SET lastLocator = ?, progress = ?, lastOpenedAt = ? WHERE id = ?",
                           arguments: [locator, progress, at, bookId])
        }
    }

    func deleteBook(_ book: Book) async throws {
        _ = try await writer.write { try book.delete($0) }
        try? FileManager.default.removeItem(atPath: book.filePath)
        if let c = book.coverPath { try? FileManager.default.removeItem(atPath: c) }
    }

    func insert(_ bookmark: Bookmark) async throws { try await writer.write { var b = bookmark; try b.insert($0) } }
    func delete(_ bookmark: Bookmark) async throws { _ = try await writer.write { try bookmark.delete($0) } }
    func insert(_ highlight: Highlight) async throws { try await writer.write { var h = highlight; try h.insert($0) } }
    func update(_ highlight: Highlight) async throws { try await writer.write { try highlight.update($0) } }
    func delete(_ highlight: Highlight) async throws { _ = try await writer.write { try highlight.delete($0) } }
    func insert(_ session: ReadingSession) async throws { try await writer.write { var s = session; try s.insert($0) } }

    /// Recent sessions for reading speed: this book's and all books'.
    func recentSessions(bookId: String?) async throws -> [ReadingSession] {
        try await writer.read { db in
            var q = ReadingSession.order(Column("endedAt").desc).limit(50)
            if let bookId { q = q.filter(Column("bookId") == bookId) }
            return try q.fetchAll(db)
        }
    }
}
