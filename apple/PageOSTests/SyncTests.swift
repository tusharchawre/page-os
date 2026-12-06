@testable import PageOS
import GRDB
import XCTest

/// Sync bookkeeping (Sync/SyncSQL.swift triggers) and SyncStore's newer-wins apply.
final class SyncTests: XCTestCase {
    private let bookHash = String(repeating: "a", count: 64)

    private func makeLibrary() async throws -> (AppDatabase, SyncStore) {
        let db = try AppDatabase.inMemory()
        try await db.save(Book(id: "b", title: "Walden", author: nil, filePath: "/nope", coverPath: nil, fileHash: bookHash,
                               addedAt: 1, lastOpenedAt: nil, progress: 0.1, lastLocator: nil, status: .READING, language: nil))
        return (db, SyncStore(db: db))
    }

    func testLocalChangesAreStampedAndDeletesLeaveTombstones() async throws {
        let (db, store) = try await makeLibrary()
        let start = nowMs() - 5
        try await db.insert(Bookmark(id: nil, bookId: "b", locator: "{}", chapterTitle: "I", createdAt: 1))
        let marks = try await db.writer.read { try Bookmark.fetchAll($0) }
        XCTAssertGreaterThanOrEqual(marks[0].updatedAt, start)
        var changes = try await store.changes(since: start)
        XCTAssertEqual(changes.books?.first?.fileHash, bookHash)
        XCTAssertEqual(changes.bookmarks?.first?.uid, marks[0].uid)

        try await db.delete(marks[0])
        changes = try await store.changes(since: start)
        XCTAssertEqual(changes.bookmarks?.map(\.deleted), [1])
        XCTAssertEqual(changes.bookmarks?.first?.fileHash, bookHash)
    }

    func testNewerWinsAndKeepsTheOtherDevicesTime() async throws {
        let (db, store) = try await makeLibrary()
        let here = try await db.book("b")!.updatedAt
        // Older than the local row: ignored.
        _ = try await store.apply(SyncPayload(books: [SyncBook(fileHash: bookHash, progress: 0.05, updatedAt: here - 1)]))
        let kept = try await db.book("b")!
        XCTAssertEqual(kept.progress, 0.1)
        let newer = here + 1000
        let r = try await store.apply(SyncPayload(
            books: [SyncBook(fileHash: bookHash, title: "Walden", progress: 0.6, status: "READING", updatedAt: newer)],
            highlights: [SyncHighlight(uid: "h1", fileHash: bookHash, locator: "{}", text: "pond", color: 1, updatedAt: newer)],
            sessions: [SyncSession(uid: "s1", fileHash: bookHash, startedAt: 1, endedAt: 2, pagesTurned: 3, positionsRead: 4, updatedAt: 2)]))
        XCTAssertEqual(r.applied, 3)
        XCTAssertTrue(r.missing.isEmpty)
        let book = try await db.book("b")!
        XCTAssertEqual(book.progress, 0.6)
        XCTAssertEqual(book.updatedAt, newer)
        // Applied rows aren't this Mac's changes: nothing to send back.
        let echo = try await store.changes(since: newer + 1)
        XCTAssertTrue(echo.isEmpty)
        // The same rows again: nothing changes.
        let again = try await store.apply(SyncPayload(sessions: [SyncSession(uid: "s1", fileHash: bookHash, startedAt: 1, endedAt: 2)]))
        XCTAssertEqual(again.applied, 0)

        // A delete from the other device removes the highlight.
        _ = try await store.apply(SyncPayload(highlights: [SyncHighlight(uid: "h1", updatedAt: newer + 1, deleted: 1)]))
        let left = try await db.writer.read { try Highlight.fetchCount($0) }
        XCTAssertEqual(left, 0)
    }

    func testRowsOfABookNotHereYetAreMissing() async throws {
        let (_, store) = try await makeLibrary()
        let other = String(repeating: "b", count: 64)
        let r = try await store.apply(SyncPayload(
            books: [SyncBook(fileHash: other, title: "Dune", updatedAt: 5)],
            sessions: [SyncSession(uid: "s2", fileHash: other, startedAt: 1, endedAt: 2)]))
        XCTAssertEqual(r.missing, [other])
    }
}
