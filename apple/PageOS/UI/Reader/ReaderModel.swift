import Foundation
import Observation
import UIKit

/// Port of Android's ReaderViewModel. Talks to ReaderEngine and the database, never to Readium.
@MainActor @Observable
final class ReaderModel {
    enum Phase { case loading, ready, failed }
    enum Panel { case contents, aa, search }
    enum ContentsTab: String, CaseIterable { case chapters = "Chapters", bookmarks = "Bookmarks", highlights = "Highlights" }

    let bookId: String
    let engine: ReaderEngine
    private let db: AppDatabase
    private let prefsStore = ReaderPrefsStore.shared

    private(set) var phase = Phase.loading
    private(set) var title = ""
    private(set) var author: String?
    private(set) var location: BookLocation?
    private(set) var toc: [TocItem] = []
    private(set) var bookmarks: [Bookmark] = []
    private(set) var highlights: [Highlight] = []
    private(set) var minutesPerPage = fallbackMinutesPerPage
    private(set) var positionsLeft: Int?
    private(set) var chapterSpan = 0.001

    var panel: Panel?
    var contentsTab = ContentsTab.chapters
    /// Chrome shown by a click (stays) or by moving the pointer (fades after 2 s).
    private(set) var chromePinned = false
    private(set) var chromeHovered = false
    var chromeOverChrome = false { didSet { if !chromeOverChrome { hoverHide() } } }
    var chromeVisible: Bool { chromePinned || chromeHovered || chromeOverChrome || panel != nil }
    private(set) var pinchPercent: Int?
    var editingHighlight: Highlight?

    // Search
    var query = ""
    private(set) var hits: [SearchHit] = []
    private(set) var searching = false
    private var searchTask: Task<Void, Never>?
    private var hitIndex = -1

    var scene: UIWindowScene?
    var openLibrary: (() -> Void)?

    private var book: Book?
    private var tracker: SessionTracker
    private var saved: BookLocation?
    private var saveTask: Task<Void, Never>?
    private var hoverTask: Task<Void, Never>?
    private var pinchStart: Double?
    private var appliedPrefs = ReaderPrefs()
    private var observers: [Task<Void, Never>] = []

    var prefs: ReaderPrefs { prefsStore.prefs }

    init(bookId: String, db: AppDatabase = .shared, engine: ReaderEngine? = nil) {
        self.bookId = bookId
        self.db = db
        self.engine = engine ?? ReadiumEngine()
        tracker = SessionTracker(bookId: bookId)
        self.engine.delegate = self
    }

    // MARK: Lifecycle

    func open() async {
        guard phase == .loading, var b = try? await db.book(bookId) else { phase = .failed; return }
        b.lastOpenedAt = nowMs()
        b.status = openedStatus(b.status)
        try? await db.save(b)
        book = b
        title = b.title
        author = b.author
        let speedBook = (try? await db.recentSessions(bookId: bookId)) ?? []
        let speedAll = (try? await db.recentSessions(bookId: nil)) ?? []
        minutesPerPage = ReaderSpeed.minutes(book: speedBook, all: speedAll)
        let at = BookLocation.fromJSON(b.lastLocator)
        saved = at
        guard await engine.open(fileURL: URL(fileURLWithPath: b.filePath), at: at, prefs: prefs) else { phase = .failed; return }
        toc = engine.tableOfContents
        appliedPrefs = prefs
        phase = .ready
        tracker.start(nowMs())
        observers = [
            Task { [weak self, db, bookId] in
                do { for try await marks in db.observeBookmarks(bookId) { self?.bookmarks = marks } } catch {}
            },
            Task { [weak self, db, bookId] in
                do {
                    for try await hs in db.observeHighlights(bookId) {
                        guard let self else { return }
                        self.highlights = hs
                        self.engine.setHighlights(hs.compactMap { h in TextAnchor.fromJSON(h.locator).map { HighlightMark(id: h.id ?? 0, anchor: $0, color: h.color | Int32(bitPattern: 0xFF00_0000)) } })
                        if let e = self.editingHighlight, let fresh = hs.first(where: { $0.id == e.id }) { self.editingHighlight = fresh }
                    }
                } catch {}
            },
        ]
        observePrefs()
    }

    /// Re-applies prefs when they change anywhere (Aa in another window, ⌘+, pinch).
    private func observePrefs() {
        withObservationTracking { _ = prefsStore.prefs } onChange: { [weak self] in
            Task { @MainActor in
                guard let self else { return }
                let p = self.prefs
                if p != self.appliedPrefs { self.appliedPrefs = p; self.engine.applyPrefs(p) }
                self.observePrefs()
            }
        }
    }

    /// Window focus: sessions time only active reading.
    func setActive(_ active: Bool) {
        if active { tracker.start(nowMs()) } else { endSession(); flush(); SyncClient.shared.soon() }
    }

    func close() {
        endSession()
        flush()
        observers.forEach { $0.cancel() }
        searchTask?.cancel()
        engine.close()
        SyncClient.shared.soon()
    }

    private func endSession() {
        if let s = tracker.end(nowMs()) { Task { [db] in try? await db.insert(s) } }
    }

    /// Writes the newest position now (no-op if already saved).
    func flush() {
        guard let b = book, let loc = location, loc != saved else { return }
        saved = loc
        let progress = loc.totalProgression ?? b.progress
        try? db.writer.write { db in
            try db.execute(sql: "UPDATE books SET lastLocator = ?, progress = ?, lastOpenedAt = ? WHERE id = ?",
                           arguments: [loc.toJSON(), progress, nowMs(), b.id])
        }
    }

    // MARK: Chrome

    func toggleChrome() { chromePinned.toggle(); chromeHovered = false }

    private func hoverHide() {
        hoverTask?.cancel()
        hoverTask = Task {
            try? await Task.sleep(for: .seconds(2))
            if !Task.isCancelled { chromeHovered = false }
        }
    }

    func toggle(_ p: Panel) { panel = panel == p ? nil : p }

    // MARK: Navigation

    func goTo(_ l: BookLocation) { engine.goTo(l); panel = nil }
    func goTo(_ a: TextAnchor) { engine.goTo(a); panel = nil }
    /// Where the scrubber was let go, until the page there arrives: the knob stays put instead of
    /// springing back to the old page while the new one loads.
    private(set) var pendingProgress: Double?
    private var pendingTask: Task<Void, Never>?

    func scrub(to p: Double) {
        pendingProgress = p
        engine.goToProgression(p)
        pendingTask?.cancel()
        pendingTask = Task {
            try? await Task.sleep(for: .seconds(3))
            if !Task.isCancelled { pendingProgress = nil }
        }
    }

    func backToLibrary() {
        openLibrary?()
        if let s = scene { UIApplication.shared.requestSceneSessionDestruction(s.session, options: nil) }
    }

    // MARK: Text size

    func stepFont(_ d: Double) { prefsStore.update { $0.fontScale += d } }
    func resetFont() { prefsStore.update { $0.fontScale = ReaderPrefs.defaultFontScale } }
    func updatePrefs(_ change: (inout ReaderPrefs) -> Void) { prefsStore.update(change) }

    // MARK: Bookmarks

    var bookmarked: Bool { !bookmarksOnPage(bookmarks, at: location, pageSpan: chapterSpan).isEmpty }

    /// Removes every bookmark on the visible page, or adds one here.
    func toggleBookmark() {
        guard let loc = location else { return }
        let onPage = bookmarksOnPage(bookmarks, at: loc, pageSpan: chapterSpan)
        Task { [db, bookId] in
            if onPage.isEmpty {
                try? await db.insert(Bookmark(id: nil, bookId: bookId, locator: loc.toJSON(), chapterTitle: loc.chapterTitle, createdAt: nowMs()))
            } else {
                for m in onPage { try? await db.delete(m) }
            }
        }
    }

    func delete(_ b: Bookmark) { Task { [db] in try? await db.delete(b) } }

    // MARK: Highlights

    func highlightSelection() { _ = engine.highlightSelection() }
    func setColor(_ h: Highlight, _ c: Int32) { var x = h; x.color = c; Task { [db] in try? await db.update(x) } }
    func setNote(_ h: Highlight, _ n: String) {
        var x = h
        let t = n.trimmingCharacters(in: .whitespacesAndNewlines)
        x.note = t.isEmpty ? nil : t
        Task { [db] in try? await db.update(x) }
    }
    func delete(_ h: Highlight) { editingHighlight = nil; Task { [db] in try? await db.delete(h) } }

    // MARK: Search

    func runSearch() {
        searchTask?.cancel()
        hits = []
        hitIndex = -1
        let q = query.trimmingCharacters(in: .whitespaces)
        guard q.count >= 2 else { searching = false; return }
        searching = true
        searchTask = engine.search(q) { [weak self] hits, done in
            self?.hits = hits
            if done { self?.searching = false }
        }
    }

    func open(_ hit: SearchHit) {
        hitIndex = hits.firstIndex(of: hit) ?? -1
        goTo(hit.anchor)
    }

    /// ⌘G: the next hit after the last one opened, wrapping around.
    func nextSearchHit() {
        guard !hits.isEmpty else { panel = .search; return }
        hitIndex = (hitIndex + 1) % hits.count
        engine.goTo(hits[hitIndex].anchor)
    }

    // MARK: Labels

    var chapterTitle: String? { location?.chapterTitle }
    var percent: String? { percentLabel(location?.totalProgression) }
    var timeLeft: String? { positionsLeft.map { timeLeftLabel(Double($0) * minutesPerPage, suffix: " in chapter") } }
}

enum ReaderSpeed {
    static func minutes(book: [ReadingSession], all: [ReadingSession]) -> Double { minutesPerPage(book: book, all: all) }
}

extension ReaderModel: ReaderEngineDelegate {
    func engine(didMoveTo loc: BookLocation, position: Int?, jump: Bool) {
        // The scrub has landed when a location near its target arrives (not an in-between one).
        if let p = pendingProgress, let t = loc.totalProgression, abs(t - p) < 0.03 {
            pendingProgress = nil
            pendingTask?.cancel()
        }
        location = loc
        positionsLeft = engine.positionsLeftInChapter
        chapterSpan = engine.positionSpan
        tracker.onLocation(loc, position: position, jump: jump)
        saveTask?.cancel()
        saveTask = Task {
            try? await Task.sleep(for: .milliseconds(500))
            if !Task.isCancelled { flush() }
        }
    }

    func engineDidTapCentre() {
        if panel != nil { panel = nil } else { toggleChrome() }
    }

    func engine(didRequest action: SelectionAction, anchor: TextAnchor) {
        Task { [db, bookId] in
            try? await db.insert(Highlight(id: nil, bookId: bookId, locator: anchor.toJSON(), text: anchor.highlight, color: highlightColors[0], note: nil, createdAt: nowMs()))
        }
    }

    func engine(didTapHighlight id: Int64) { editingHighlight = highlights.first { $0.id == id } }

    /// The pill follows the fingers; the size is applied once, on release (re-pagination is costly).
    func engine(didPinch scale: Double, ended: Bool) {
        let start = pinchStart ?? prefs.fontScale
        pinchStart = start
        let target = ReaderPrefs.snapScale(start * scale)
        pinchPercent = textPercent(target)
        if ended {
            pinchStart = nil
            prefsStore.update { $0.fontScale = target }
            Task {
                try? await Task.sleep(for: .milliseconds(700))
                if pinchStart == nil { pinchPercent = nil }
            }
        }
    }

    func engineDidHover() {
        chromeHovered = true
        hoverHide()
    }
}
