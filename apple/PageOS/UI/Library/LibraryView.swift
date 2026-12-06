import SwiftUI
import UIKit
import UniformTypeIdentifiers

struct LibraryView: View {
    @Environment(LibraryModel.self) private var model
    @Environment(\.openWindow) private var openWindow
    @Environment(\.colorScheme) private var scheme
    @State private var details: Book?
    @State private var confirmDelete: Book?
    @State private var dropTargeted = false

    private var c: Chrome { .of(scheme) }

    var body: some View {
        @Bindable var model = model
        NavigationSplitView {
            sidebar
                .navigationSplitViewColumnWidth(min: 180, ideal: 200, max: 260)
        } detail: {
            shelf
                .searchable(text: $model.search, prompt: "Search titles and authors")
                .toolbar {
                    ToolbarItem(placement: .primaryAction) {
                        Button { model.showImporter = true } label: { Image(systemName: "plus") }
                            .help("Add EPUBs (⌘O)")
                    }
                }
        }
        .tint(c.fg)
        .fileImporter(isPresented: $model.showImporter, allowedContentTypes: [.epub], allowsMultipleSelection: true) { result in
            if case let .success(urls) = result { model.importFiles(urls) }
        }
        .dropDestination(for: URL.self) { urls, _ in
            let epubs = urls.filter { $0.pathExtension.lowercased() == "epub" }
            model.importFiles(epubs)
            return !epubs.isEmpty
        } isTargeted: { dropTargeted = $0 }
        .onOpenURL { url in model.importFiles([url]) { open($0) } } // Finder "Open With PageOS"
        .overlay(alignment: .bottom) { toast }
        .overlay { if dropTargeted { RoundedRectangle(cornerRadius: 12).stroke(c.muted, style: StrokeStyle(lineWidth: 2, dash: [6])).padding(8).allowsHitTesting(false) } }
        .sheet(item: $details) { BookDetails(book: $0) }
        .confirmationDialog("Delete this book?", isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } }), presenting: confirmDelete) { b in
            Button("Delete “\(b.title)”", role: .destructive) { model.delete(b) }
        } message: { _ in Text("Its highlights, bookmarks and reading history go too.") }
    }

    private func open(_ id: String) { openWindow(id: "reader", value: id) }

    // MARK: Sidebar

    private var sidebar: some View {
        @Bindable var model = model
        return List {
            Section("Shelf") {
                ForEach(ShelfFilter.allCases) { f in
                    Button { model.filter = f } label: {
                        HStack {
                            Text(f.rawValue).font(.geist(14, model.filter == f ? 500 : 400))
                            Spacer()
                            Text("\(model.count(f))").font(.geist(12)).foregroundStyle(c.muted)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(model.filter == f ? c.selected : Color.clear)
                }
            }
            Section("Sort") {
                Picker("Sort", selection: $model.sort) {
                    ForEach(ShelfSort.allCases) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            }
        }
        .navigationTitle("PageOS")
    }

    // MARK: Shelf

    private var shelf: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 28) {
                if let hero = model.hero { continueReading(hero) }
                if model.books.isEmpty {
                    empty
                } else if model.shelf.isEmpty {
                    Text("Nothing here").font(.geist(14)).foregroundStyle(c.muted).frame(maxWidth: .infinity).padding(.top, 80)
                } else {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 130, maximum: 170), spacing: 24, alignment: .top)], alignment: .leading, spacing: 28) {
                        ForEach(model.shelf) { book in
                            Button { open(book.id) } label: { cell(book) }
                                .buttonStyle(.plain)
                                .contextMenu { menu(book) }
                        }
                    }
                }
            }
            .padding(24)
        }
        .background(c.bg)
    }

    private func cell(_ b: Book) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            CoverView(book: b).aspectRatio(2 / 3, contentMode: .fit)
            Text(b.title).font(.geist(13, 500)).foregroundStyle(c.fg).lineLimit(2)
            Text(shelfLabel(b)).font(.geist(12)).foregroundStyle(c.muted)
        }
        .contentShape(Rectangle())
    }

    private func continueReading(_ b: Book) -> some View {
        Button { open(b.id) } label: {
            HStack(alignment: .center, spacing: 18) {
                CoverView(book: b).frame(width: 84, height: 126)
                VStack(alignment: .leading, spacing: 6) {
                    Text("CONTINUE READING").font(.geist(11, 500)).tracking(1.2).foregroundStyle(c.muted)
                    Text(b.title).font(.geist(20, 500)).foregroundStyle(c.fg).lineLimit(2)
                    if let a = b.author { Text(a).font(.geist(13)).foregroundStyle(c.muted) }
                    ProgressView(value: b.progress).tint(c.fg).frame(maxWidth: 260).padding(.top, 6)
                    Text(shelfLabel(b)).font(.geist(12)).foregroundStyle(c.muted)
                }
                Spacer()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu { menu(b) }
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
        VStack(spacing: 10) {
            Text("Your shelf is empty").font(.geist(18, 500)).foregroundStyle(c.fg)
            Text("Drop EPUB files here, or press ⌘O").font(.geist(13)).foregroundStyle(c.muted)
            Button("Add EPUBs…") { model.showImporter = true }.padding(.top, 6)
        }
        .frame(maxWidth: .infinity).padding(.top, 120)
    }

    @ViewBuilder private var toast: some View {
        if let t = model.toast {
            HStack(spacing: 14) {
                Text(t.text).font(.geist(13)).lineLimit(1)
                if let id = t.bookId {
                    Button("Open") { model.toast = nil; open(id) }.font(.geist(13, 600)).buttonStyle(.plain)
                }
            }
            .foregroundStyle(Chrome.dark.fg)
            .padding(.horizontal, 16).padding(.vertical, 10)
            .background(Chrome.dark.surface, in: RoundedRectangle(cornerRadius: 10))
            .padding(.bottom, 20)
            .transition(.opacity)
            .id(t.id)
        }
    }
}

/// Cover image, or a typographic cover in the fallback palette.
struct CoverView: View {
    let book: Book

    var body: some View {
        GeometryReader { geo in
            Group {
                if let path = book.coverPath, let img = CoverCache.image(path) {
                    Image(uiImage: img).resizable().aspectRatio(contentMode: .fill)
                } else {
                    let bg = coverPalette[book.id.unicodeScalars.reduce(0) { $0 + Int($1.value) } % coverPalette.count]
                    ZStack(alignment: .topLeading) {
                        Color(hex: bg)
                        VStack(alignment: .leading, spacing: 6) {
                            Text(book.title).font(.custom("Literata", size: max(11, geo.size.width / 9))).lineLimit(5)
                            if let a = book.author { Text(a).font(.geist(max(9, geo.size.width / 14))).opacity(0.75).lineLimit(2) }
                        }
                        .foregroundStyle(coverInk)
                        .padding(geo.size.width / 10)
                    }
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
            .clipShape(RoundedRectangle(cornerRadius: 4))
        }
    }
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
