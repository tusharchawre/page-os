import SwiftUI
import UniformTypeIdentifiers

extension UTType {
    static let epub = UTType("org.idpf.epub-container") ?? .data
}

@main
struct PageOSApp: App {
    @State private var library = LibraryModel()

    init() {
        // Library sync with Focus Protocol on this Mac (and through it, the phone).
        Task { await SyncClient.shared.start() }
    }

    var body: some Scene {
        WindowGroup("PageOS", id: "library") {
            LibraryView()
                .environment(library)
                .background(WindowShaper(kind: .library, title: "PageOS"))
        }
        .commands { AppCommands(library: library) }

        WindowGroup("Reader", id: "reader", for: String.self) { $bookId in
            if let bookId {
                ReaderView(bookId: bookId).environment(library)
            }
        }
    }
}

/// Menu bar: File → Open…, and a Reader menu acting on the focused reader window.
struct AppCommands: Commands {
    let library: LibraryModel
    @FocusedValue(\.reader) private var reader
    @Environment(\.openWindow) private var openWindow

    var body: some Commands {
        CommandGroup(replacing: .newItem) {
            Button("Open…") {
                openWindow(id: "library")
                library.showImporter = true
            }
            .keyboardShortcut("o")
        }
        CommandMenu("Reader") {
            Button("Next Page") { reader?.engine.next() }.disabled(reader == nil)
            Button("Previous Page") { reader?.engine.prev() }.disabled(reader == nil)
            Divider()
            Button("Contents") { reader?.toggle(.contents) }.keyboardShortcut("s", modifiers: [.command, .option]).disabled(reader == nil)
            Button("Bookmark Page") { reader?.toggleBookmark() }.keyboardShortcut("d").disabled(reader == nil)
            Button("Highlight Selection") { reader?.highlightSelection() }.keyboardShortcut("h", modifiers: [.command, .shift]).disabled(reader == nil)
            Button("Search in Book") { reader?.toggle(.search) }.keyboardShortcut("f").disabled(reader == nil)
            Button("Next Search Result") { reader?.nextSearchHit() }.keyboardShortcut("g").disabled(reader == nil)
            Button("Text Settings") { reader?.toggle(.aa) }.keyboardShortcut("t").disabled(reader == nil)
            Divider()
            Button("Bigger Text") { reader?.stepFont(+0.1) }.keyboardShortcut("+").disabled(reader == nil)
            Button("Bigger Text ") { reader?.stepFont(+0.1) }.keyboardShortcut("=").disabled(reader == nil)
            Button("Smaller Text") { reader?.stepFont(-0.1) }.keyboardShortcut("-").disabled(reader == nil)
            Button("Default Text Size") { reader?.resetFont() }.keyboardShortcut("0").disabled(reader == nil)
            Divider()
            Button("Back to Library") { reader?.backToLibrary() }.keyboardShortcut("l").disabled(reader == nil)
            Button("Back to Library ") { reader?.backToLibrary() }.keyboardShortcut("[").disabled(reader == nil)
        }
    }
}

struct ReaderFocusKey: FocusedValueKey { typealias Value = ReaderModel }
extension FocusedValues {
    var reader: ReaderModel? {
        get { self[ReaderFocusKey.self] }
        set { self[ReaderFocusKey.self] = newValue }
    }
}
