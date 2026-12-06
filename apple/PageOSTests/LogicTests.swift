@testable import PageOS
import XCTest

/// Ports of the Android unit tests (app/src/test/...) for the shared pure logic.
final class LogicTests: XCTestCase {
    private func book(_ id: String = "b", title: String = "T", author: String? = nil, progress: Double = 0,
                      status: ReadingStatus = .UNREAD, opened: Int64? = nil, added: Int64 = 0) -> Book {
        Book(id: id, title: title, author: author, filePath: "", coverPath: nil, fileHash: id, addedAt: added,
             lastOpenedAt: opened, progress: progress, lastLocator: nil, status: status, language: nil)
    }

    func testShelfLabels() {
        XCTAssertEqual(shelfLabel(book(progress: 0)), "New")
        XCTAssertEqual(shelfLabel(book(progress: 0.629, status: .READING)), "62%")
        XCTAssertEqual(shelfLabel(book(progress: 0.002, status: .READING)), "1%")
        XCTAssertEqual(shelfLabel(book(progress: 0.999, status: .READING)), "99%")
        XCTAssertEqual(shelfLabel(book(progress: 0.4, status: .FINISHED)), "Finished")
    }

    func testTitleSortKey() {
        XCTAssertEqual(titleSortKey("Theory"), "theory")
        XCTAssertEqual(titleSortKey("Andes"), "andes")
        XCTAssertEqual(titleSortKey("  The   Hobbit"), "hobbit")
    }

    func testQueryFiltersAndSorts() {
        let books = [book("r", title: "B", status: .READING), book("u", title: "A"), book("f", title: "C", status: .FINISHED)]
        XCTAssertEqual(shelfQuery(books, sort: .title, filter: .reading).map(\.id), ["r"])
        XCTAssertEqual(shelfQuery(books, sort: .title, filter: .unread).map(\.id), ["u"])
        XCTAssertEqual(shelfQuery(books, sort: .title, filter: .finished).map(\.id), ["f"])
        XCTAssertEqual(shelfQuery(books, sort: .title, filter: .all).map(\.id), ["u", "r", "f"])
        XCTAssertEqual(shelfQuery(books, sort: .title, filter: .all, search: "c").map(\.id), ["f"])
        let byAuthor = [book("1", title: "Z", author: nil), book("2", title: "B", author: "Bly"), book("3", title: "A", author: "Ames")]
        XCTAssertEqual(shelfQuery(byAuthor, sort: .author, filter: .all).map(\.id), ["3", "2", "1"])
        let recent = [book("old", opened: 1), book("never", added: 9), book("new", opened: 5)]
        XCTAssertEqual(shelfQuery(recent, sort: .recent, filter: .all).map(\.id), ["new", "old", "never"])
    }

    func testContinueReading() {
        let books = [book("a", status: .READING, opened: 1), book("reading-new", status: .READING, opened: 9), book("f", status: .FINISHED, opened: 20)]
        XCTAssertEqual(continueReading(books)?.id, "reading-new")
        XCTAssertNil(continueReading([book("a"), book("b", status: .READING)]))
    }

    func testImportHelpers() {
        XCTAssertEqual(fallbackTitle("Dune.epub"), "Dune")
        XCTAssertEqual(fallbackTitle("Mr. Robot.EPUB"), "Mr. Robot")
        XCTAssertEqual(fallbackTitle(nil), "Untitled")
        XCTAssertEqual(fallbackTitle(".epub"), "Untitled")
        XCTAssert(scaledSize(600, 900, maxSide: 1200) == (600, 900))
        XCTAssert(scaledSize(1600, 2400, maxSide: 1200) == (800, 1200))
        XCTAssert(scaledSize(3000, 1500, maxSide: 1200) == (1200, 600))
    }

    func testReaderLabels() {
        XCTAssertEqual(percentLabel(0.349), "34%")
        XCTAssertEqual(percentLabel(0), "0%")
        XCTAssertEqual(percentLabel(1.2), "100%")
        XCTAssertNil(percentLabel(nil))
        XCTAssertEqual(joinDot("Book I", "34%"), "Book I · 34%")
        XCTAssertEqual(joinDot(" ", "34%"), "34%")
        XCTAssertEqual(joinDot(nil, nil), "")
        XCTAssertEqual(textPercent(1.1), 100)
        XCTAssertEqual(textPercent(1.32), 120)
        XCTAssertEqual(timeLeftLabel(0.5), "Less than a minute left")
        XCTAssertEqual(timeLeftLabel(11.6, suffix: " in chapter"), "12 min left in chapter")
    }

    func testToc() {
        func item(_ i: Int, _ href: String, _ title: String, _ p: Double?, depth: Int = 0) -> TocItem {
            TocItem(id: i, title: title, location: BookLocation(href: href, progression: 0), depth: depth, totalProgression: p)
        }
        let t = [item(0, "a", "Intro", 0), item(1, "a#1", "I", 0.1), item(2, "b", "II", 0.3), item(3, "c", "III", 0.6)]
        XCTAssertEqual(currentTocIndex(t, at: BookLocation(href: "a", progression: 0.9, totalProgression: 0.2)), 1)
        XCTAssertEqual(currentTocIndex(t, at: BookLocation(href: "c", progression: 0.5, totalProgression: 0.9)), 3)
        XCTAssertEqual(currentTocIndex(t, at: nil), -1)
        let noP = t.map { var x = $0; x.totalProgression = nil; return x }
        XCTAssertEqual(currentTocIndex(noP, at: BookLocation(href: "b", progression: 0.5)), 2)
        XCTAssertEqual(chapterAt(t, 0.1)?.title, "I")
        XCTAssertEqual(chapterAt(t, 0.3)?.title, "II")
        XCTAssertNil(chapterAt([], 0.5))
    }

    func testSearchGroupingAndStatus() {
        func hit(_ i: Int, _ ch: String?) -> SearchHit {
            SearchHit(id: i, anchor: TextAnchor(location: BookLocation(href: "x", progression: 0), highlight: "pond", before: "the quiet ", after: " lies still"), chapterTitle: ch, totalProgression: nil)
        }
        let sections = groupByChapter([hit(0, "One"), hit(1, "One"), hit(2, nil), hit(3, " "), hit(4, "One")])
        XCTAssertEqual(sections.map(\.title), ["One", nil, "One"])
        XCTAssertEqual(sections.map(\.hits.count), [2, 2, 1])
        XCTAssertEqual(snippet(hit(0, nil)), Snippet(before: "the quiet ", match: "pond", after: " lies still"))
        XCTAssertNil(searchStatus(query: "a", count: 0, running: false))
        XCTAssertEqual(searchStatus(query: "pond", count: 3, running: true), "3 results")
        XCTAssertEqual(searchStatus(query: "pond", count: 1, running: false), "1 result")
        XCTAssertEqual(searchStatus(query: "pond", count: 0, running: false), "No results for “pond”")
    }

    func testCoverDetection() {
        XCTAssertTrue(looksLikeCoverOrBlank("<html><head><title>Cover</title></head><body><img src='c.jpg'/></body></html>"))
        XCTAssertTrue(looksLikeCoverOrBlank("<body>&nbsp;</body>"))
        XCTAssertFalse(looksLikeCoverOrBlank("<body><p>It was a dark and stormy night; the rain fell in torrents.</p></body>"))
    }

    func testChapterTitlesCarryOver() {
        let m = chapterTitles(readingOrder: ["cover.xhtml", "c1.xhtml", "c1b.xhtml", "c2.xhtml"],
                              toc: [("c1.xhtml#a", "One"), ("c1.xhtml#b", "One-b"), ("c2.xhtml", "Two")])
        XCTAssertNil(m["cover.xhtml"])
        XCTAssertEqual(m["c1.xhtml"], "One")
        XCTAssertEqual(m["c1b.xhtml"], "One")
        XCTAssertEqual(m["c2.xhtml"], "Two")
    }

    func testSessionCountsTurnsAndPositions() {
        var t = SessionTracker(bookId: "b")
        t.start(0)
        t.onLocation(BookLocation(href: "a", progression: 0), position: 10, jump: true) // restored page
        t.onLocation(BookLocation(href: "a", progression: 0.1), position: 11, jump: false)
        t.onLocation(BookLocation(href: "a", progression: 0.2), position: 13, jump: false)
        t.onLocation(BookLocation(href: "c", progression: 0.5), position: 80, jump: true) // TOC jump
        t.onLocation(BookLocation(href: "c", progression: 0.4), position: 79, jump: false) // back a page
        let s = t.end(60_000)
        XCTAssertEqual(s?.pagesTurned, 3)
        XCTAssertEqual(s?.positionsRead, 3)
        var short = SessionTracker(bookId: "b")
        short.start(0)
        XCTAssertNil(short.end(4_000))
    }

    func testReadingSpeed() {
        let s = ReadingSession(id: nil, bookId: "b", startedAt: 0, endedAt: 600_000, pagesTurned: 12, positionsRead: 5)
        XCTAssertEqual(minutesPerPage(book: [s], all: []), 2.0, accuracy: 1e-9)
        XCTAssertEqual(minutesPerPage(book: [], all: []), fallbackMinutesPerPage)
    }

    func testLocationJSONMatchesAndroid() {
        let json = #"{"href":"OEBPS/ch02.xhtml","progression":0.25,"totalProgression":0.1,"chapterTitle":"II"}"#
        let l = BookLocation.fromJSON(json)
        XCTAssertEqual(l?.href, "OEBPS/ch02.xhtml")
        XCTAssertEqual(l?.progression, 0.25)
        XCTAssertEqual(BookLocation.fromJSON(l!.toJSON()), l)
    }

    func testDatabaseCascadesOnDelete() async throws {
        let db = try AppDatabase.inMemory()
        try await db.save(book("x"))
        try await db.insert(Bookmark(id: nil, bookId: "x", locator: "{}", chapterTitle: nil, createdAt: 1))
        try await db.deleteBook(book("x"))
        let count = try await db.writer.read { try Bookmark.fetchCount($0) }
        XCTAssertEqual(count, 0)
    }
}
