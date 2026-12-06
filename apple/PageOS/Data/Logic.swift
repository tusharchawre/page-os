import Foundation

// Pure logic ported from Android (ShelfLabels, ShelfQuery, ReadingSpeed, ReaderLabels, SearchLogic,
// ReadingSessions). Android's unit tests are the spec; PageOSTests mirrors them.

// MARK: Shelf

/// The small line under a cover: "New", "62%" or "Finished".
func shelfLabel(_ b: Book) -> String {
    if b.status == .FINISHED { return "Finished" }
    if b.progress <= 0 { return "New" }
    return "\(min(max(Int(floor(b.progress * 100)), 1), 99))%"
}

enum ShelfSort: String, CaseIterable, Identifiable { case recent = "Recent", title = "Title", author = "Author"; var id: Self { self } }

enum ShelfFilter: String, CaseIterable, Identifiable {
    case all = "All", reading = "Reading", unread = "Unread", finished = "Finished"
    var id: Self { self }
    var status: ReadingStatus? {
        switch self { case .all: nil; case .reading: .READING; case .unread: .UNREAD; case .finished: .FINISHED }
    }
}

/// Title as it should sort: case-insensitive, ignoring a leading "The", "A" or "An".
func titleSortKey(_ title: String) -> String {
    title.trimmingCharacters(in: .whitespaces)
        .replacingOccurrences(of: #"^(the|a|an)\s+"#, with: "", options: [.regularExpression, .caseInsensitive])
        .lowercased()
}

func shelfQuery(_ books: [Book], sort: ShelfSort, filter: ShelfFilter, search: String = "") -> [Book] {
    let q = search.trimmingCharacters(in: .whitespaces).lowercased()
    let filtered = books.filter { b in
        (filter.status == nil || b.status == filter.status)
            && (q.isEmpty || b.title.lowercased().contains(q) || (b.author?.lowercased().contains(q) ?? false))
    }
    let byTitle: (Book, Book) -> Bool = { titleSortKey($0.title) < titleSortKey($1.title) }
    switch sort {
    case .recent:
        return filtered.sorted { a, b in
            switch (a.lastOpenedAt, b.lastOpenedAt) {
            case let (x?, y?) where x != y: return x > y
            case (.some, nil): return true
            case (nil, .some): return false
            default: return a.addedAt > b.addedAt
            }
        }
    case .title: return filtered.sorted(by: byTitle)
    case .author:
        return filtered.sorted { a, b in
            let x = a.author?.trimmingCharacters(in: .whitespaces).lowercased()
            let y = b.author?.trimmingCharacters(in: .whitespaces).lowercased()
            switch (x, y) {
            case let (x?, y?) where x != y: return x < y
            case (.some, nil): return true
            case (nil, .some): return false
            default: return byTitle(a, b)
            }
        }
    }
}

/// The Continue Reading hero: the most recently opened book still being read.
func continueReading(_ books: [Book]) -> Book? {
    books.filter { $0.status == .READING && $0.lastOpenedAt != nil }.max { $0.lastOpenedAt! < $1.lastOpenedAt! }
}

/// Unread becomes Reading on open; Reading and Finished stay.
func openedStatus(_ s: ReadingStatus) -> ReadingStatus { s == .UNREAD ? .READING : s }

/// File name without ".epub"; "Untitled" when nothing usable.
func fallbackTitle(_ name: String?) -> String {
    var n = name ?? ""
    for suffix in [".epub", ".EPUB"] where n.hasSuffix(suffix) { n.removeLast(suffix.count) }
    n = n.trimmingCharacters(in: .whitespaces)
    return n.isEmpty ? "Untitled" : n
}

/// Size that fits w×h inside a maxSide square, keeping aspect ratio; never upscales.
func scaledSize(_ w: Int, _ h: Int, maxSide: Int) -> (Int, Int) {
    let long = max(w, h)
    if long <= maxSide { return (w, h) }
    let s = Double(maxSide) / Double(long)
    return (max(1, Int((Double(w) * s).rounded())), max(1, Int((Double(h) * s).rounded())))
}

// MARK: Reading speed (minutes per position ≈ per paperback page)

let fallbackMinutesPerPage = 1.2

func minutesPerPage(book: [ReadingSession], all: [ReadingSession]) -> Double {
    func rate(_ s: [ReadingSession]) -> Double? {
        let pages = s.reduce(0) { $0 + $1.positionsRead }
        guard pages > 0 else { return nil }
        return Double(s.reduce(Int64(0)) { $0 + ($1.endedAt - $1.startedAt) }) / 60_000 / Double(pages)
    }
    return min(max(rate(book) ?? rate(all) ?? fallbackMinutesPerPage, 0.2), 5.0)
}

/// "12 min left" + suffix, or "Less than a minute left".
func timeLeftLabel(_ minutes: Double, suffix: String = "") -> String {
    minutes < 1 ? "Less than a minute left" : "\(Int(minutes.rounded())) min left\(suffix)"
}

// MARK: Reader labels

/// "34%"; nil when unknown.
func percentLabel(_ total: Double?) -> String? {
    total.map { "\(Int(floor(min(max($0, 0), 1) * 100)))%" }
}

/// "Book II · 12 min left", dropping missing parts.
func joinDot(_ parts: String?...) -> String {
    parts.compactMap { $0 }.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.joined(separator: " · ")
}

func withoutFragment(_ href: String) -> String { String(href.split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false).first ?? "") }

struct TocItem: Hashable, Sendable, Identifiable {
    var id: Int
    var title: String
    var location: BookLocation
    var depth: Int
    var totalProgression: Double?
}

/// Index of the TOC entry being read: the last entry starting at or before the position.
func currentTocIndex(_ toc: [TocItem], at: BookLocation?) -> Int {
    guard let at else { return -1 }
    if let p = at.totalProgression, toc.contains(where: { $0.totalProgression != nil }) {
        return toc.lastIndex { ($0.totalProgression ?? .greatestFiniteMagnitude) <= p + 1e-9 } ?? -1
    }
    return toc.lastIndex { withoutFragment($0.location.href) == withoutFragment(at.href) } ?? -1
}

/// Top-level chapter at book position p, for the scrubber label.
func chapterAt(_ toc: [TocItem], _ p: Double) -> TocItem? {
    toc.last { $0.depth == 0 && ($0.totalProgression ?? .greatestFiniteMagnitude) <= p + 1e-9 }
}

/// Bookmarks on the page shown at `at` (same chapter, within half a position's worth of progression).
func bookmarksOnPage(_ marks: [Bookmark], at: BookLocation?, pageSpan: Double) -> [Bookmark] {
    guard let at else { return [] }
    return marks.filter { m in
        guard let l = BookLocation.fromJSON(m.locator), withoutFragment(l.href) == withoutFragment(at.href) else { return false }
        return l.progression >= at.progression - 1e-6 && l.progression < at.progression + max(pageSpan, 1e-3)
    }
}

/// Text size relative to the default, e.g. 120 for "Text 120%".
func textPercent(_ scale: Double) -> Int { Int((scale / ReaderPrefs.defaultFontScale * 100).rounded()) }

// MARK: Sessions

/// Kept only if the reader actually read: at least 5 s and one page turn.
func isSessionWorthKeeping(durationMs: Int64, pagesTurned: Int) -> Bool { durationMs >= 5_000 && pagesTurned >= 1 }

/// A position change counts as reading when it moves forward by at most this many positions;
/// bigger moves are jumps (TOC, scrubber, search) and aren't pages read.
let maxPositionsPerTurn = 4

/// Times one stretch of reading and counts page turns and positions read in it.
struct SessionTracker {
    let bookId: String
    private(set) var startedAt: Int64?
    private var pages = 0
    private var positions = 0
    private var last: (loc: BookLocation, position: Int?)?

    init(bookId: String) { self.bookId = bookId }

    mutating func start(_ now: Int64) {
        if startedAt == nil { startedAt = now; pages = 0; positions = 0 }
    }

    /// Every location the engine reports; the first one (the restored page) is not a turn.
    /// `jump` marks moves the reader didn't make by turning pages.
    mutating func onLocation(_ loc: BookLocation, position: Int?, jump: Bool) {
        defer { last = (loc, position) }
        guard startedAt != nil, let prev = last else { return }
        guard prev.loc.href != loc.href || prev.loc.progression != loc.progression else { return }
        if jump { return }
        pages += 1
        if let a = prev.position, let b = position, b > a, b - a <= maxPositionsPerTurn { positions += b - a }
    }

    mutating func end(_ now: Int64) -> ReadingSession? {
        guard let start = startedAt else { return nil }
        startedAt = nil
        guard isSessionWorthKeeping(durationMs: now - start, pagesTurned: pages) else { return nil }
        return ReadingSession(id: nil, bookId: bookId, startedAt: start, endedAt: now, pagesTurned: pages, positionsRead: positions)
    }
}

// MARK: Search

struct SearchHit: Hashable, Sendable, Identifiable {
    var id: Int
    var anchor: TextAnchor
    var chapterTitle: String?
    var totalProgression: Double?
}

struct HitSection: Hashable, Identifiable {
    var id: Int
    var title: String?
    var hits: [SearchHit]
}

/// Consecutive hits under one chapter heading; order kept.
func groupByChapter(_ hits: [SearchHit]) -> [HitSection] {
    var out: [HitSection] = []
    for h in hits {
        let t = h.chapterTitle?.trimmingCharacters(in: .whitespaces)
        let title = (t?.isEmpty ?? true) ? nil : t
        if let last = out.last, last.title == title { out[out.count - 1].hits.append(h) }
        else { out.append(HitSection(id: out.count, title: title, hits: [h])) }
    }
    return out
}

struct Snippet: Equatable { var before: String, match: String, after: String }

/// Whitespace collapsed; context cut at word boundaries with "…" where text was dropped.
func snippet(_ hit: SearchHit) -> Snippet {
    let before = collapse(hit.anchor.before ?? ""), after = collapse(hit.anchor.after ?? "")
    var b = before
    if before.count > 60 {
        let cut = String(before.suffix(60))
        if let sp = cut.firstIndex(of: " "), sp < cut.index(before: cut.endIndex) { b = "…" + cut[cut.index(after: sp)...] } else { b = "…" + cut }
    }
    var f = after
    if after.count > 140 {
        let cut = String(after.prefix(140))
        if let sp = cut.lastIndex(of: " "), sp > cut.startIndex { f = String(cut[..<sp]).trimmingCharacters(in: .whitespaces) + "…" } else { f = cut + "…" }
    }
    return Snippet(before: b, match: collapse(hit.anchor.highlight), after: f)
}

func searchStatus(query: String, count: Int, running: Bool) -> String? {
    if query.count < 2 { return nil }
    if count == 0 && !running { return "No results for “\(query)”" }
    return count == 1 ? "1 result" : "\(count) results"
}

private func collapse(_ s: String) -> String {
    guard !s.isEmpty else { return s }
    let inner = s.split(whereSeparator: \.isWhitespace).joined(separator: " ")
    guard !inner.isEmpty else { return "" }
    return (s.first!.isWhitespace ? " " : "") + inner + (s.last!.isWhitespace ? " " : "")
}

// MARK: Readium-neutral helpers

/// A few words at the position: the highlighted text, else what follows, else what precedes.
func snippetOf(highlight: String?, before: String?, after: String?) -> String? {
    func clean(_ s: String?) -> String? {
        let c = s?.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        return (c?.isEmpty ?? true) ? nil : c
    }
    if let h = clean(highlight) { return String(h.prefix(60)).trimmingCharacters(in: .whitespaces) }
    if let a = clean(after) {
        if a.count <= 60 { return a }
        let cut = String(a.prefix(60))
        return cut.lastIndex(of: " ").map { String(cut[..<$0]) } ?? cut
    }
    if let b = clean(before) {
        if b.count <= 60 { return b }
        let tail = String(b.suffix(60))
        return tail.firstIndex(of: " ").map { String(tail[tail.index(after: $0)...]) } ?? tail
    }
    return nil
}

/// Chapter title for every reading-order href: the first TOC entry into that file, else carried over.
func chapterTitles(readingOrder: [String], toc: [(href: String, title: String?)]) -> [String: String] {
    var first: [String: String] = [:]
    for (href, title) in toc {
        guard let t = title?.trimmingCharacters(in: .whitespaces), !t.isEmpty else { continue }
        let key = withoutFragment(href)
        if first[key] == nil { first[key] = t }
    }
    var result: [String: String] = [:]
    var current: String?
    for href in readingOrder.map(withoutFragment) {
        current = first[href] ?? current
        if let current { result[href] = current }
    }
    return result
}

/// A page with no text, or an image with a caption-sized scrap of text (a cover or title plate).
func looksLikeCoverOrBlank(_ html: String) -> Bool {
    var t = html.replacingOccurrences(of: #"(?is)<head\b.*?</head>|<script\b.*?</script>|<style\b.*?</style>"#, with: " ", options: .regularExpression)
    t = t.replacingOccurrences(of: #"(?s)<[^>]*>"#, with: " ", options: .regularExpression)
    t = t.replacingOccurrences(of: #"(?i)&(nbsp|#160|#xa0);"#, with: " ", options: .regularExpression)
    t = t.split(whereSeparator: \.isWhitespace).joined(separator: " ")
    let hasImage = html.range(of: #"(?i)<(img|svg|image)\b"#, options: .regularExpression) != nil
    return t.isEmpty || (t.count < 40 && hasImage)
}
