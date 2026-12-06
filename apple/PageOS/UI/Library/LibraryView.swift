import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// The phone's Library screen (ui/library/LibraryScreen.kt), copied: same sizes (dp = pt), type and
/// colours, in a phone-shaped window with no title bar.
struct LibraryView: View {
    @Environment(LibraryModel.self) private var model
    @Environment(\.openWindow) private var openWindow
    @Environment(\.colorScheme) private var scheme
    @State private var details: Book?
    @State private var confirmDelete: Book?
    @State private var dropTargeted = false
    @State private var searching = false
    @FocusState private var searchFocused: Bool

    private var c: Chrome { .of(scheme) }

    var body: some View {
        @Bindable var model = model
        ZStack(alignment: .bottom) {
            c.bg.ignoresSafeArea()
            VStack(alignment: .leading, spacing: 0) {
                header
                if let m = SyncStatus.shared.message { syncing(m) }
                if model.books.isEmpty {
                    empty
                } else {
                    shelf
                }
            }
            .padding(.horizontal, 20)
            // Below the window's traffic lights (the title bar is hidden).
            .padding(.top, 34)
            toast
        }
        .fileImporter(isPresented: $model.showImporter, allowedContentTypes: [.epub], allowsMultipleSelection: true) { result in
            if case let .success(urls) = result { model.importFiles(urls) }
        }
        .dropDestination(for: URL.self) { urls, _ in
            let epubs = urls.filter { $0.pathExtension.lowercased() == "epub" }
            model.importFiles(epubs)
            return !epubs.isEmpty
        } isTargeted: { dropTargeted = $0 }
        .onOpenURL { url in model.importFiles([url]) { open($0) } } // Finder "Open With PageOS"
        .overlay { if dropTargeted { RoundedRectangle(cornerRadius: 12).stroke(c.muted, style: StrokeStyle(lineWidth: 2, dash: [6])).padding(8).allowsHitTesting(false) } }
        .sheet(item: $details) { BookDetails(book: $0) }
        .confirmationDialog("Delete this book?", isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } }), presenting: confirmDelete) { b in
            Button("Delete “\(b.title)”", role: .destructive) { model.delete(b) }
        } message: { _ in Text("Its highlights, bookmarks and reading history go too.") }
    }

    private func open(_ id: String) { openWindow(id: "reader", value: id) }

    // MARK: Header: "Library", search, +

    private var header: some View {
        @Bindable var model = model
        return HStack(spacing: 0) {
            if searching {
                TextField("Search titles and authors", text: $model.search)
                    .textFieldStyle(.plain)
                    .font(.geist(17))
                    .foregroundStyle(c.fg)
                    .focused($searchFocused)
                    .onKeyPress(.escape) { closeSearch(); return .handled }
                    .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                iconButton("xmark", "Close search") { closeSearch() }
            } else {
                Text("Library").font(.geist(28, 600)).tracking(-0.6).foregroundStyle(c.fg)
                    .frame(maxWidth: .infinity, alignment: .leading)
                iconButton("magnifyingglass", "Search (⌘F)") {
                    searching = true
                    searchFocused = true
                }
                .keyboardShortcut("f", modifiers: .command)
                iconButton("plus", "Add EPUBs (⌘O)") { model.showImporter = true }
            }
        }
        .offset(x: 10)
    }

    /// A book on its way from the phone: small spinner and what's happening.
    private func syncing(_ text: String) -> some View {
        HStack(spacing: 8) {
            ProgressView().controlSize(.small).scaleEffect(0.8).tint(c.muted).frame(width: 14, height: 14)
            Text(text).font(.geist(13)).foregroundStyle(c.muted).lineLimit(1)
        }
        .padding(.top, 4)
        .transition(.opacity)
    }

    private func closeSearch() {
        model.search = ""
        searching = false
    }

    private func iconButton(_ symbol: String, _ help: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 19, weight: .light)).foregroundStyle(c.fg)
                .frame(width: 48, height: 48).contentShape(Rectangle())
        }
        .buttonStyle(.plain).help(help)
    }

    // MARK: Shelf: continue reading, controls, 3-column grid

    private var shelf: some View {
        ScrollView {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 14, alignment: .top), count: 3), alignment: .leading, spacing: 20) {
                if let hero = model.hero {
                    Section { EmptyView() } header: { continueReading(hero) }
                }
                Section {
                    ForEach(model.shelf) { book in
                        Button { open(book.id) } label: { cell(book) }
                            .buttonStyle(.plain)
                            .contextMenu { menu(book) }
                    }
                } header: {
                    VStack(alignment: .leading, spacing: 20) {
                        controls
                        if model.shelf.isEmpty {
                            Text(model.search.isEmpty ? "No \(model.filter.rawValue.lowercased()) books" : "No books match “\(model.search)”")
                                .font(.geist(14)).foregroundStyle(c.muted)
                        }
                    }
                }
            }
            .padding(.top, 22).padding(.bottom, 24)
        }
        .scrollIndicators(.never)
    }

    private func continueReading(_ b: Book) -> some View {
        Button { open(b.id) } label: {
            HStack(alignment: .top, spacing: 16) {
                CoverView(book: b).frame(width: 88, height: 132)
                VStack(alignment: .leading, spacing: 0) {
                    Text("Continue reading").font(.geist(13)).foregroundStyle(c.muted)
                    Text(b.title).font(.geist(19, 600)).tracking(-0.3).foregroundStyle(c.fg).lineLimit(2)
                        .padding(.top, 6)
                    if let a = b.author {
                        Text(a).font(.geist(14)).foregroundStyle(c.muted).lineLimit(1).padding(.top, 2)
                    }
                    Spacer(minLength: 0)
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Rectangle().fill(c.track)
                            Rectangle().fill(c.fg).frame(width: geo.size.width * min(max(b.progress, 0), 1))
                        }
                    }
                    .frame(height: 2)
                    Text("\(Int((min(max(b.progress, 0), 1) * 100).rounded(.down)))%").font(.geist(13)).foregroundStyle(c.muted)
                        .padding(.top, 8)
                }
                .frame(height: 132)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu { menu(b) }
    }

    /// Filters on the left, the sort menu on the right; muted text, the selected one in fg.
    private var controls: some View {
        @Bindable var model = model
        return HStack(spacing: 0) {
            ForEach(ShelfFilter.allCases) { f in
                Button { model.filter = f } label: {
                    Text(f.rawValue).font(.geist(13, 500)).foregroundStyle(f == model.filter ? c.fg : c.muted)
                        .padding(.trailing, 12)
                        .frame(minWidth: 44, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            Spacer()
            Menu {
                ForEach(ShelfSort.allCases) { s in
                    Button { model.sort = s } label: {
                        if s == model.sort { Label(s.rawValue, systemImage: "checkmark") } else { Text(s.rawValue) }
                    }
                }
            } label: {
                HStack(spacing: 2) {
                    Text(model.sort.rawValue).font(.geist(13, 500))
                    Image(systemName: "chevron.down").font(.system(size: 11, weight: .regular))
                }
                .foregroundStyle(c.muted)
                .frame(minHeight: 44)
                .padding(.leading, 8)
                .contentShape(Rectangle())
            }
            .menuStyle(.button)
            .buttonStyle(.plain)
            .menuIndicator(.hidden)
            .fixedSize()
        }
    }

    private func cell(_ b: Book) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            CoverView(book: b).aspectRatio(2 / 3, contentMode: .fit)
            Text(b.title).font(.geist(13, 500)).foregroundStyle(c.fg).lineLimit(1).padding(.top, 8)
            Text(shelfLabel(b)).font(.geist(12)).foregroundStyle(c.muted)
        }
        .contentShape(Rectangle())
    }

    @ViewBuilder private func menu(_ b: Book) -> some View {
        Button("Open") { open(b.id) }
        Button("Details") { details = b }
        if b.status == .FINISHED {
            Button("Mark as Unread") { model.setStatus(b, .UNREAD) }
        } else {
            Button("Mark as Finished") { model.setStatus(b, .FINISHED) }
            if b.status == .READING { Button("Mark as Unread") { model.setStatus(b, .UNREAD) } }
        }
        Divider()
        Button("Delete…", role: .destructive) { confirmDelete = b }
    }

    private var empty: some View {
        VStack(spacing: 6) {
            Text("Your shelf is empty").font(.geist(17, 600)).foregroundStyle(c.fg)
            Text("Click + or drop an EPUB here").font(.geist(14)).foregroundStyle(c.muted).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    /// The phone's snackbar: surface, 1 pt line, 8 pt corners, an Open action after an import.
    @ViewBuilder private var toast: some View {
        if let t = model.toast {
            HStack(spacing: 0) {
                Text(t.text).font(.geist(14)).foregroundStyle(c.fg).lineLimit(2)
                    .padding(.vertical, 12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if let id = t.bookId {
                    Button { model.toast = nil; open(id) } label: {
                        Text("Open").font(.geist(13, 500)).foregroundStyle(c.fg).padding(.horizontal, 12).frame(minHeight: 40)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.leading, 16).padding(.trailing, 4)
            .frame(minHeight: 48)
            .background(c.surface, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(c.line, lineWidth: 1))
            .padding(.horizontal, 20).padding(.vertical, 12)
            .transition(.opacity)
            .id(t.id)
        }
    }
}

/// Cover image, or the phone's typographic cover (TypographicCover in LibraryScreen.kt).
struct CoverView: View {
    let book: Book

    var body: some View {
        GeometryReader { geo in
            Group {
                if let path = book.coverPath, let img = CoverCache.image(path) {
                    Image(uiImage: img).resizable().aspectRatio(contentMode: .fill)
                } else {
                    VStack(alignment: .leading, spacing: 0) {
                        Text(book.title).font(.geist(11.5, 600)).lineSpacing(2.5)
                        Spacer(minLength: 0)
                        if let a = book.author { Text(a).font(.geist(8.5)).opacity(0.7) }
                    }
                    .foregroundStyle(coverInk)
                    .padding(.horizontal, 9).padding(.vertical, 10)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .background(Color(hex: coverPalette[Int(kotlinHash(book.id).magnitude % UInt32(coverPalette.count))]))
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
            .background(Chrome.dark.surface)
            .clipShape(RoundedRectangle(cornerRadius: 6))
        }
    }
}

/// Kotlin's String.hashCode, so a book gets the same fallback colour as on the phone.
func kotlinHash(_ s: String) -> Int32 {
    s.utf16.reduce(Int32(0)) { $0 &* 31 &+ Int32($1) }
}

@MainActor
enum CoverCache {
    private static var cache: [String: UIImage] = [:]
    static func image(_ path: String) -> UIImage? {
        if let i = cache[path] { return i }
        let i = UIImage(contentsOfFile: path)
        cache[path] = i
        return i
    }
}

struct BookDetails: View {
    let book: Book
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 16) {
                CoverView(book: book).frame(width: 90, height: 135)
                VStack(alignment: .leading, spacing: 4) {
                    Text(book.title).font(.geist(17, 600))
                    if let a = book.author { Text(a).font(.geist(13)).foregroundStyle(.secondary) }
                }
            }
            Grid(alignment: .leading, verticalSpacing: 6) {
                row("Progress", shelfLabel(book))
                row("Language", book.language ?? "—")
                row("Added", Date(timeIntervalSince1970: Double(book.addedAt) / 1000).formatted(date: .abbreviated, time: .omitted))
                row("Last opened", book.lastOpenedAt.map { Date(timeIntervalSince1970: Double($0) / 1000).formatted(date: .abbreviated, time: .shortened) } ?? "Never")
                row("File size", (try? FileManager.default.attributesOfItem(atPath: book.filePath)[.size] as? Int).flatMap { $0 }.map { ByteCountFormatter.string(fromByteCount: Int64($0), countStyle: .file) } ?? "—")
            }
            HStack { Spacer(); Button("Done") { dismiss() }.keyboardShortcut(.defaultAction) }
        }
        .padding(24)
        .frame(width: 400)
    }

    private func row(_ k: String, _ v: String) -> some View {
        GridRow {
            Text(k).font(.geist(12)).foregroundStyle(.secondary)
            Text(v).font(.geist(13))
        }
    }
}
