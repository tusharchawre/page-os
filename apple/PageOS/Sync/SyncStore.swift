import Foundation
import GRDB

// The rows PageOS shares with Focus Protocol (FP), in the JSON of Android's SyncPayload.kt and
// FP's src/sync/reading.ts. `updatedAt`: when the row changed on the device that changed it (the
// newer wins); `deleted = 1` for deletes. Books match by file hash.

struct SyncBook: Codable, Sendable, Equatable {
    var fileHash: String
    var title: String?
    var author: String?
    var addedAt: Int64?
    var lastOpenedAt: Int64?
    var progress: Double?
    var lastLocator: String?
    var status: String?
    var language: String?
    var updatedAt: Int64
    var deleted: Int?
}

struct SyncBookmark: Codable, Sendable, Equatable {
    var uid: String
    var fileHash: String?
    var locator: String?
    var chapterTitle: String?
    var createdAt: Int64?
    var updatedAt: Int64
    var deleted: Int?
}

struct SyncHighlight: Codable, Sendable, Equatable {
    var uid: String
    var fileHash: String?
    var locator: String?
    var text: String?
    var color: Int32?
    var note: String?
    var createdAt: Int64?
    var updatedAt: Int64
    var deleted: Int?
}

struct SyncSession: Codable, Sendable, Equatable {
    var uid: String
    var fileHash: String
    var startedAt: Int64
    var endedAt: Int64
    var pagesTurned: Int?
    var positionsRead: Int?
    var updatedAt: Int64?
}

struct SyncPayload: Codable, Sendable, Equatable {
    var books: [SyncBook]? = []
    var bookmarks: [SyncBookmark]? = []
    var highlights: [SyncHighlight]? = []
    var sessions: [SyncSession]? = []

    var isEmpty: Bool {
        (books ?? []).isEmpty && (bookmarks ?? []).isEmpty && (highlights ?? []).isEmpty && (sessions ?? []).isEmpty
    }
}

/// PageOS's side of sync: what changed here, and taking in the other device's rows (newer wins).
/// A new book's file must be in `incoming` first.
struct SyncStore: Sendable {
    let db: AppDatabase

    /// Book files waiting for the next `apply`, named <hash>.epub.
    static var incoming: URL {
        let dir = Storage.root.appendingPathComponent("sync-in", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    /// Rows changed at or after `since` (this Mac's clock), tombstones as deleted rows.
    func changes(since: Int64) async throws -> SyncPayload {
        try await db.writer.read { db in
            var books = try Book.filter(Column("updatedAt") >= since).fetchAll(db).map {
                SyncBook(fileHash: $0.fileHash, title: $0.title, author: $0.author, addedAt: $0.addedAt,
                         lastOpenedAt: $0.lastOpenedAt, progress: $0.progress, lastLocator: $0.lastLocator,
                         status: $0.status.rawValue, language: $0.language, updatedAt: $0.updatedAt)
            }
            var bookmarks = try Row.fetchAll(db, sql: """
                SELECT k.fileHash, m.* FROM bookmarks m JOIN books k ON k.id = m.bookId WHERE m.updatedAt >= ?
                """, arguments: [since]).map {
                SyncBookmark(uid: $0["uid"], fileHash: $0["fileHash"], locator: $0["locator"], chapterTitle: $0["chapterTitle"],
                             createdAt: $0["createdAt"], updatedAt: $0["updatedAt"])
            }
            var highlights = try Row.fetchAll(db, sql: """
                SELECT k.fileHash, h.* FROM highlights h JOIN books k ON k.id = h.bookId WHERE h.updatedAt >= ?
                """, arguments: [since]).map {
                SyncHighlight(uid: $0["uid"], fileHash: $0["fileHash"], locator: $0["locator"], text: $0["text"],
                              color: $0["color"], note: $0["note"], createdAt: $0["createdAt"], updatedAt: $0["updatedAt"])
            }
            let sessions = try Row.fetchAll(db, sql: """
                SELECT k.fileHash, s.* FROM reading_sessions s JOIN books k ON k.id = s.bookId WHERE s.updatedAt >= ?
                """, arguments: [since]).map {
                SyncSession(uid: $0["uid"], fileHash: $0["fileHash"], startedAt: $0["startedAt"], endedAt: $0["endedAt"],
                            pagesTurned: $0["pagesTurned"], positionsRead: $0["positionsRead"], updatedAt: $0["updatedAt"])
            }
            for t in try Row.fetchAll(db, sql: "SELECT * FROM sync_tombstones WHERE at >= ?", arguments: [since]) {
                let key: String = t["key"], at: Int64 = t["at"], hash: String? = t["bookHash"]
                switch t["kind"] as String {
                case "book": books.append(SyncBook(fileHash: key, updatedAt: at, deleted: 1))
                case "bookmark": bookmarks.append(SyncBookmark(uid: key, fileHash: hash, updatedAt: at, deleted: 1))
                case "highlight": highlights.append(SyncHighlight(uid: key, fileHash: hash, updatedAt: at, deleted: 1))
                default: break
                }
            }
            return SyncPayload(books: books, bookmarks: bookmarks, highlights: highlights, sessions: sessions)
        }
    }

    func hashes() async throws -> [String] {
        try await db.writer.read { try String.fetchAll($0, sql: "SELECT fileHash FROM books") }
    }

    /// Takes in the other device's rows; returns how many changed here and the books whose file
    /// isn't here yet (their rows should come again).
    func apply(_ p: SyncPayload) async throws -> (applied: Int, missing: Set<String>) {
        var missing = Set<String>()
        var imported = Set<String>()
        // New books first, outside the write (parsing the file takes a while).
        for b in p.books ?? [] where b.deleted != 1 {
            let state = try await db.writer.read { db in
                (try Book.filter(Column("fileHash") == b.fileHash).fetchOne(db),
                 try Int64.fetchOne(db, sql: "SELECT at FROM sync_tombstones WHERE kind = 'book' AND key = ?", arguments: [b.fileHash]))
            }
            if state.0 != nil { continue }
            if let gone = state.1, gone >= b.updatedAt { continue }
            let file = Self.incoming.appendingPathComponent("\(b.fileHash).epub")
            guard FileManager.default.fileExists(atPath: file.path) else { missing.insert(b.fileHash); continue }
            switch await BookImporter.importBook(file, db: db) {
            case let .added(book) where book.fileHash == b.fileHash: imported.insert(b.fileHash)
            case .duplicate: imported.insert(b.fileHash)
            default: missing.insert(b.fileHash)
            }
            try? FileManager.default.removeItem(at: file)
        }

        let imports = imported
        let (applied, gaps, removed) = try await db.writer.write { db -> (Int, Set<String>, [String]) in
            try db.execute(sql: "UPDATE sync_flag SET applying = 1")
            defer { try? db.execute(sql: "UPDATE sync_flag SET applying = 0") }
            var applied = 0
            var gaps = Set<String>()
            var removed: [String] = []

            func tombstoneAt(_ kind: String, _ key: String) throws -> Int64? {
                try Int64.fetchOne(db, sql: "SELECT at FROM sync_tombstones WHERE kind = ? AND key = ?", arguments: [kind, key])
            }
            func putTombstone(_ kind: String, _ key: String, _ hash: String?, _ at: Int64) throws {
                if let old = try tombstoneAt(kind, key), old >= at { return }
                try db.execute(sql: "INSERT OR REPLACE INTO sync_tombstones (kind, key, bookHash, at) VALUES (?, ?, ?, ?)",
                               arguments: [kind, key, hash, at])
            }
            // A child's book: nil if it isn't here (missing, unless it was deleted here).
            func bookId(_ hash: String?) throws -> String? {
                guard let hash else { return nil }
                if let id = try String.fetchOne(db, sql: "SELECT id FROM books WHERE fileHash = ?", arguments: [hash]) { return id }
                if try tombstoneAt("book", hash) == nil { gaps.insert(hash) }
                return nil
            }
            func rowTime(_ table: String, _ uid: String) throws -> Int64? {
                try Int64.fetchOne(db, sql: "SELECT updatedAt FROM \(table) WHERE uid = ?", arguments: [uid])
            }

            for b in p.books ?? [] {
                let here = try Book.filter(Column("fileHash") == b.fileHash).fetchOne(db)
                if b.deleted == 1 {
                    if let here, here.updatedAt < b.updatedAt {
                        try db.execute(sql: "DELETE FROM books WHERE fileHash = ?", arguments: [b.fileHash])
                        removed.append(here.filePath)
                        if let c = here.coverPath { removed.append(c) }
                    }
                    if here == nil || here!.updatedAt < b.updatedAt {
                        try putTombstone("book", b.fileHash, b.fileHash, b.updatedAt)
                        applied += 1
                    }
                    continue
                }
                guard let here else { continue }
                if !imports.contains(b.fileHash), here.updatedAt >= b.updatedAt { continue }
                try db.execute(sql: """
                    UPDATE books SET title = ?, author = ?, addedAt = ?, lastOpenedAt = ?, progress = ?, lastLocator = ?,
                      status = ?, language = ?, updatedAt = ? WHERE fileHash = ?
                    """, arguments: [b.title ?? here.title, b.author, b.addedAt ?? here.addedAt, b.lastOpenedAt,
                                     b.progress ?? here.progress, b.lastLocator, b.status ?? here.status.rawValue,
                                     b.language, b.updatedAt, b.fileHash])
                applied += 1
            }

            for m in p.bookmarks ?? [] {
                let here = try rowTime("bookmarks", m.uid)
                if m.deleted == 1 {
                    if let here, here < m.updatedAt { try db.execute(sql: "DELETE FROM bookmarks WHERE uid = ?", arguments: [m.uid]) }
                    if here == nil || here! < m.updatedAt { try putTombstone("bookmark", m.uid, m.fileHash, m.updatedAt); applied += 1 }
                    continue
                }
                if let here, here >= m.updatedAt { continue }
                if here == nil, let gone = try tombstoneAt("bookmark", m.uid), gone >= m.updatedAt { continue }
                guard let id = try bookId(m.fileHash), let locator = m.locator else { continue }
                try db.execute(sql: """
                    INSERT OR REPLACE INTO bookmarks (id, bookId, locator, chapterTitle, createdAt, uid, updatedAt)
                    VALUES ((SELECT id FROM bookmarks WHERE uid = ?), ?, ?, ?, ?, ?, ?)
                    """, arguments: [m.uid, id, locator, m.chapterTitle, m.createdAt ?? m.updatedAt, m.uid, m.updatedAt])
                applied += 1
            }

            for h in p.highlights ?? [] {
                let here = try rowTime("highlights", h.uid)
                if h.deleted == 1 {
                    if let here, here < h.updatedAt { try db.execute(sql: "DELETE FROM highlights WHERE uid = ?", arguments: [h.uid]) }
                    if here == nil || here! < h.updatedAt { try putTombstone("highlight", h.uid, h.fileHash, h.updatedAt); applied += 1 }
                    continue
                }
                if let here, here >= h.updatedAt { continue }
                if here == nil, let gone = try tombstoneAt("highlight", h.uid), gone >= h.updatedAt { continue }
                guard let id = try bookId(h.fileHash), let locator = h.locator else { continue }
                try db.execute(sql: """
                    INSERT OR REPLACE INTO highlights (id, bookId, locator, text, color, note, createdAt, uid, updatedAt)
                    VALUES ((SELECT id FROM highlights WHERE uid = ?), ?, ?, ?, ?, ?, ?, ?, ?)
                    """, arguments: [h.uid, id, locator, h.text ?? "", h.color ?? 0, h.note, h.createdAt ?? h.updatedAt, h.uid, h.updatedAt])
                applied += 1
            }

            for s in p.sessions ?? [] {
                if try rowTime("reading_sessions", s.uid) != nil { continue }
                guard let id = try bookId(s.fileHash) else { continue }
                try db.execute(sql: """
                    INSERT OR IGNORE INTO reading_sessions (bookId, startedAt, endedAt, pagesTurned, positionsRead, uid, updatedAt)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, arguments: [id, s.startedAt, s.endedAt, s.pagesTurned ?? 0, s.positionsRead ?? 0, s.uid, s.updatedAt ?? s.endedAt])
                applied += 1
            }
            return (applied, gaps, removed)
        }
        for path in removed { try? FileManager.default.removeItem(atPath: path) }
        return (applied, missing.union(gaps))
    }
}
