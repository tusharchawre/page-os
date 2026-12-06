import Foundation
import GRDB

/// Same tables and columns as Android's Room schema v1 (`app/schemas/.../1.json`), so rows can sync.
enum ReadingStatus: String, Codable, Sendable, CaseIterable {
    case UNREAD, READING, FINISHED
}

struct Book: Codable, Sendable, Identifiable, Hashable, FetchableRecord, PersistableRecord {
    static let databaseTableName = "books"
    var id: String
    var title: String
    var author: String?
    var filePath: String
    var coverPath: String?
    /// SHA-256 of the file; blocks duplicate imports.
    var fileHash: String
    var addedAt: Int64
    var lastOpenedAt: Int64?
    /// Fraction of the whole book read, 0..1.
    var progress: Double = 0
    var lastLocator: String?
    var status: ReadingStatus = .UNREAD
    var language: String?
    /// When this row last changed on any device (ms); stamped by triggers (Sync/SyncSQL.swift).
    var updatedAt: Int64 = 0
}

struct Bookmark: Codable, Sendable, Identifiable, Hashable, FetchableRecord, MutablePersistableRecord {
    static let databaseTableName = "bookmarks"
    var id: Int64?
    var bookId: String
    var locator: String
    var chapterTitle: String?
    var createdAt: Int64
    /// Same row on every device (sync).
    var uid = UUID().uuidString.lowercased()
    var updatedAt: Int64 = 0
    mutating func didInsert(_ inserted: InsertionSuccess) { id = inserted.rowID }
}

struct Highlight: Codable, Sendable, Identifiable, Hashable, FetchableRecord, MutablePersistableRecord {
    static let databaseTableName = "highlights"
    var id: Int64?
    var bookId: String
    /// TextAnchor JSON: carries the text range.
    var locator: String
    var text: String
    /// Opaque ARGB, as on Android; the engine owns the alpha.
    var color: Int32
    var note: String?
    var createdAt: Int64
    var uid = UUID().uuidString.lowercased()
    var updatedAt: Int64 = 0
    mutating func didInsert(_ inserted: InsertionSuccess) { id = inserted.rowID }
}

struct ReadingSession: Codable, Sendable, Hashable, FetchableRecord, MutablePersistableRecord {
    static let databaseTableName = "reading_sessions"
    var id: Int64?
    var bookId: String
    var startedAt: Int64
    var endedAt: Int64
    /// Screen page turns.
    var pagesTurned: Int
    /// Readium positions (~1,024 characters ≈ a paperback page) advanced by forward turns. The unit
    /// for reading speed and, later, for pages sent to Focus Protocol (docs/MAC_PORT.md §9).
    var positionsRead: Int = 0
    mutating func didInsert(_ inserted: InsertionSuccess) { id = inserted.rowID }
}

// MARK: - Engine-neutral positions (same JSON as Android's ReaderEngine.kt)

struct BookLocation: Codable, Sendable, Hashable {
    /// Chapter resource inside the EPUB, e.g. "OEBPS/ch02.xhtml".
    var href: String
    /// 0..1 within the chapter.
    var progression: Double
    /// 0..1 within the whole book, when the engine knows it.
    var totalProgression: Double?
    var chapterTitle: String?
    /// A few words at the position, to re-find it if the chapter's layout changes.
    var textSnippet: String?

    func toJSON() -> String { encodeJSON(self) }
    static func fromJSON(_ s: String?) -> BookLocation? { decodeJSON(s) }
}

/// A span of text: where it is plus the quoted words (and context), so any engine can re-find it.
struct TextAnchor: Codable, Sendable, Hashable {
    var location: BookLocation
    var highlight: String
    var before: String?
    var after: String?

    func toJSON() -> String { encodeJSON(self) }
    static func fromJSON(_ s: String?) -> TextAnchor? { decodeJSON(s) }
}

private func encodeJSON<T: Encodable>(_ v: T) -> String {
    let e = JSONEncoder()
    e.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
    return (try? String(data: e.encode(v), encoding: .utf8)) ?? "{}"
}

private func decodeJSON<T: Decodable>(_ s: String?) -> T? {
    guard let data = s?.data(using: .utf8) else { return nil }
    return try? JSONDecoder().decode(T.self, from: data)
}

func nowMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
