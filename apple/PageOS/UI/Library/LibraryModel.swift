import Foundation
import Observation

/// The shelf: observed books, filters, imports and the "Added *Title*" toast.
@MainActor @Observable
final class LibraryModel {
    struct Toast: Equatable, Identifiable {
        let id = UUID()
        var text: String
        var bookId: String?
    }

    private(set) var books: [Book] = []
    var sort: ShelfSort = .recent
    var filter: ShelfFilter = .all
    var search = ""
    var showImporter = false
    var toast: Toast?
    private(set) var importing = false

    private let db: AppDatabase
    private var observeTask: Task<Void, Never>?
    private var importQueue: [URL] = []

    init(db: AppDatabase = .shared) {
        self.db = db
        observeTask = Task { [weak self] in
            do {
                for try await books in db.observeBooks() { self?.books = books }
            } catch {}
        }
    }

    var shelf: [Book] { shelfQuery(books, sort: sort, filter: filter, search: search) }
    var hero: Book? { filter == .all && search.isEmpty ? continueReading(books) : nil }
    func count(_ f: ShelfFilter) -> Int { books.filter { f.status == nil || $0.status == f.status }.count }

    /// One import at a time; each result shows a toast (the newest replaces the current one).
    /// `onAdded` fires for books added or already present (Finder "Open With" opens them).
    func importFiles(_ urls: [URL], open: ((String) -> Void)? = nil) {
        Task {
            for url in urls {
                importing = true
                let result = await BookImporter.importBook(url, db: db)
                importing = false
                switch result {
                case let .added(b):
                    show(Toast(text: "Added \(b.title)", bookId: b.id))
                    open?(b.id)
                case let .duplicate(b):
                    show(Toast(text: "Already on your shelf", bookId: b.id))
                    open?(b.id)
                case .invalid:
                    show(Toast(text: "Not a valid EPUB", bookId: nil))
                }
            }
        }
    }

    private func show(_ t: Toast) {
        toast = t
        Task {
            try? await Task.sleep(for: .seconds(t.bookId == nil ? 4 : 6))
            if toast?.id == t.id { toast = nil }
        }
    }

    func setStatus(_ book: Book, _ status: ReadingStatus) {
        var b = book
        b.status = status
        // Unread starts the book over: progress and position cleared.
        if status == .UNREAD { b.progress = 0; b.lastLocator = nil; b.lastOpenedAt = nil }
        Task { try? await db.save(b) }
    }

    func delete(_ book: Book) { Task { try? await db.deleteBook(book) } }
}
