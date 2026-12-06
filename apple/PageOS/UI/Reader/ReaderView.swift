import SwiftUI
import UIKit

/// One window per book: the page full-bleed, a footer "chapter · %", and chrome (toolbar +
/// scrubber) that appears on pointer movement or a click in the middle of the page.
struct ReaderView: View {
    let bookId: String
    @State private var model: ReaderModel
    @Environment(\.openWindow) private var openWindow
    @Environment(LibraryModel.self) private var library
    @Environment(\.scenePhase) private var scenePhase
    @State private var scrubTarget: Double?
    @State private var sheetOffset: CGFloat = 0

    init(bookId: String) {
        self.bookId = bookId
        _model = State(initialValue: ReaderModel(bookId: bookId))
    }

    private var theme: PageTheme { model.prefs.theme }

    var body: some View {
        ZStack {
            theme.bg.ignoresSafeArea()
            switch model.phase {
            case .loading: ProgressView().tint(theme.quiet)
            case .failed: Text("This book can't be opened").font(.geist(14)).foregroundStyle(theme.quiet)
            case .ready:
                VStack(spacing: 0) {
                    // The window's traffic lights sit here (the phone's status bar).
                    Color.clear.frame(height: 28)
                    EngineHost(engine: model.engine)
                    footer
                }
                .ignoresSafeArea()
                chrome
                sheet
                if let p = model.pinchPercent { pill("Text \(p)%") }
            }
        }
        .background(WindowShaper(kind: .reader(twoPages: model.prefs.twoPages), title: model.title) { model.scene = $0 })
        .focusedSceneValue(\.reader, model)
        .sheet(item: $model.editingHighlight) { HighlightEditor(model: model, highlight: $0) }
        .task {
            model.openLibrary = { openWindow(id: "library") }
            await model.open()
        }
        // Finder "Open With" while this window is in front lands here, not in the library window.
        .onOpenURL { url in library.importFiles([url]) { openWindow(id: "reader", value: $0) } }
        .onChange(of: scenePhase) { _, p in model.setActive(p == .active) }
        .onDisappear { model.close() }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willTerminateNotification)) { _ in model.close() }
        .animation(.easeOut(duration: 0.18), value: model.chromeVisible)
        .animation(.easeOut(duration: 0.22), value: model.panel)
    }

    // MARK: Footer (always): time left in the chapter, % of the book (ReaderScreen.kt Footer)

    private var footer: some View {
        let style = theme.fg.opacity(0.45)
        let left = model.positionsLeft.map { timeLeftLabel(Double($0) * model.minutesPerPage, suffix: " in chapter") } ?? model.chapterTitle
        return HStack(spacing: 12) {
            Text(left ?? "").lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            if let p = model.percent { Text(p) }
        }
        .font(.geist(11)).foregroundStyle(style)
        .padding(.horizontal, 24)
        .frame(height: 28)
        .allowsHitTesting(false)
    }

    // MARK: Chrome: the phone's black bars (ReaderOverlay.kt), whatever the page theme

    private var bar: Chrome { .dark }

    @ViewBuilder private var chrome: some View {
        if model.chromeVisible {
            VStack(spacing: 0) {
                topBar
                Spacer()
                bottomBar
            }
            .ignoresSafeArea()
            .transition(.opacity)
        }
    }

    private var topBar: some View {
        VStack(spacing: 0) {
            // Under the window's traffic lights, like the phone's status bar.
            Color.clear.frame(height: 28)
            HStack(spacing: 0) {
                chromeButton(Image(systemName: "chevron.left"), "Library (⌘L)") { model.backToLibrary() }
                VStack(spacing: 0) {
                    Text(model.title).font(.geist(15, 600)).foregroundStyle(bar.fg).lineLimit(1)
                    if let a = model.author { Text(a).font(.geist(12)).foregroundStyle(bar.muted).lineLimit(1) }
                }
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 8)
                chromeButton(Image(systemName: model.bookmarked ? "bookmark.fill" : "bookmark"), "Bookmark (⌘D)") { model.toggleBookmark() }
            }
            .frame(height: 56)
            .padding(.horizontal, 6)
        }
        .background(bar.bg)
        .onHover { model.chromeOverChrome = $0 }
    }

    private var bottomBar: some View {
        let (left, right): (String?, String?) = (scrubTarget ?? model.pendingProgress).map { (chapterAt(model.toc, $0)?.title, percentLabel($0)) }
            ?? (joinDot(model.chapterTitle, model.timeLeft.map { $0.replacingOccurrences(of: " in chapter", with: "") }), model.percent)
        return VStack(spacing: 0) {
            HStack(spacing: 12) {
                Text(left ?? "").font(.geist(13)).foregroundStyle(bar.muted).lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if let right { Text(right).font(.geist(13)).foregroundStyle(bar.fg) }
            }
            .padding(.horizontal, 20)
            Scrubber(model: model, target: $scrubTarget).padding(.horizontal, 12)
            HStack(spacing: 0) {
                toolButton("Contents (⌥⌘S)") { Image(systemName: "list.bullet").font(.system(size: 19, weight: .light)) } action: {
                    model.contentsTab = .chapters; model.toggle(.contents)
                }
                toolButton("Text and display (⌘T)") { Text("Aa").font(.geist(19, 500)) } action: { model.toggle(.aa) }
                toolButton("Search in book (⌘F)") { Image(systemName: "magnifyingglass").font(.system(size: 19, weight: .light)) } action: { model.toggle(.search) }
                toolButton("Highlights") { Image(systemName: "pencil.tip").font(.system(size: 19, weight: .light)) } action: {
                    model.contentsTab = .highlights; model.toggle(.contents)
                }
            }
            .padding(.horizontal, 12).padding(.vertical, 4)
            .padding(.bottom, 8)
        }
        .padding(.top, 14)
        .background(bar.bg)
        .onHover { model.chromeOverChrome = $0 }
    }

    /// Down past 100 pt (or a quick flick) closes the sheet; less springs it back.
    private var sheetDrag: some Gesture {
        DragGesture(minimumDistance: 2, coordinateSpace: .global)
            .onChanged { sheetOffset = max(0, $0.translation.height) }
            .onEnded { g in
                if g.translation.height > 100 || g.predictedEndTranslation.height > 260 {
                    model.panel = nil
                    sheetOffset = 0
                } else {
                    withAnimation(.spring(duration: 0.25)) { sheetOffset = 0 }
                }
            }
    }

    // MARK: Sheets: the phone's bottom sheets (#161616, 24 pt top corners) over a dimmed page

    @ViewBuilder private var sheet: some View {
        if let panel = model.panel {
            GeometryReader { geo in
                ZStack(alignment: .bottom) {
                    Color.black.opacity(0.32).ignoresSafeArea()
                        .contentShape(Rectangle())
                        .onTapGesture { model.panel = nil }
                    VStack(spacing: 0) {
                        // The handle: drag the sheet down to close it, like the phone.
                        RoundedRectangle(cornerRadius: 2).fill(Color(hex: 0x3A3A3A)).frame(width: 36, height: 4)
                            .frame(maxWidth: .infinity).frame(height: 20)
                            .contentShape(Rectangle())
                            .gesture(sheetDrag)
                        switch panel {
                        case .aa: ScrollView { AaPanel(model: model) }.scrollIndicators(.never).frame(maxHeight: geo.size.height * 0.85).fixedSize(horizontal: false, vertical: true)
                        case .contents: ContentsPanel(model: model).frame(height: geo.size.height * 0.8)
                        case .search: SearchPanel(model: model).frame(height: geo.size.height * 0.8)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .background(Chrome.dark.surface, in: UnevenRoundedRectangle(topLeadingRadius: 24, topTrailingRadius: 24))
                    .offset(y: sheetOffset)
                    .environment(\.colorScheme, .dark)
                    .scrollContentBackground(.hidden)
                    .transition(.move(edge: .bottom))
                }
            }
            .ignoresSafeArea()
            .transition(.opacity)
        }
    }

    private func chromeButton(_ icon: Image, _ help: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            icon.font(.system(size: 19, weight: .light)).foregroundStyle(bar.fg).frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain).help(help)
    }

    /// One of the four tools, spread evenly like the phone's SpaceAround row.
    private func toolButton<L: View>(_ help: String, @ViewBuilder label: () -> L, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            label().foregroundStyle(bar.fg).frame(width: 52, height: 52).contentShape(Rectangle())
        }
        .buttonStyle(.plain).help(help)
        .frame(maxWidth: .infinity)
    }

    private func pill(_ s: String) -> some View {
        Text(s).font(.geist(13, 500)).foregroundStyle(Chrome.dark.fg)
            .padding(.horizontal, 14).padding(.vertical, 8)
            .background(Chrome.dark.surface.opacity(0.92), in: RoundedRectangle(cornerRadius: 10))
            .allowsHitTesting(false)
    }
}

/// The phone's scrubber: 2 pt track, fill to the position, 16 pt knob, ticks at top-level
/// chapters. Dragging previews (the bar's labels show the chapter); the jump happens on release.
struct Scrubber: View {
    let model: ReaderModel
    @Binding var target: Double?
    private let r: CGFloat = 8

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width - 2 * r
            let shown = min(max(target ?? model.pendingProgress ?? model.location?.totalProgression ?? 0, 0), 1)
            ZStack(alignment: .leading) {
                Rectangle().fill(Color(hex: 0x2A2A2A)).frame(width: w, height: 2).offset(x: r)
                Rectangle().fill(Chrome.dark.fg).frame(width: w * shown, height: 2).offset(x: r)
                ForEach(model.toc.filter { $0.depth == 0 }) { item in
                    if let p = item.totalProgression {
                        Capsule().fill(Chrome.dark.muted.opacity(0.6)).frame(width: 1, height: 6).offset(x: r + w * p - 0.5)
                    }
                }
                Circle().fill(Chrome.dark.fg).frame(width: 2 * r, height: 2 * r).offset(x: w * shown)
            }
            .frame(width: geo.size.width, height: 36)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { target = min(max(($0.location.x - r) / w, 0), 1) }
                .onEnded { _ in
                    if let t = target { model.scrub(to: t) }
                    target = nil
                })
        }
        .frame(height: 36)
    }
}

/// Places the engine's view controller full-bleed.
struct EngineHost: UIViewControllerRepresentable {
    let engine: ReaderEngine
    func makeUIViewController(context: Context) -> UIViewController { engine.viewController }
    func updateUIViewController(_ vc: UIViewController, context: Context) {}
}
