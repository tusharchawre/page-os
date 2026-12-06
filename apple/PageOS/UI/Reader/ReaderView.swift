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
                EngineHost(engine: model.engine).ignoresSafeArea()
                footer
                chrome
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
    }

    // MARK: Footer (always)

    private var footer: some View {
        VStack {
            Spacer()
            Text(joinDot(model.chapterTitle, model.percent))
                .font(.geist(11)).foregroundStyle(theme.quiet).lineLimit(1)
                .padding(.horizontal, 24).padding(.bottom, 14)
                .opacity(model.chromeVisible ? 0 : 1)
        }
        .allowsHitTesting(false)
    }

    // MARK: Chrome

    @ViewBuilder private var chrome: some View {
        if model.chromeVisible {
            VStack(spacing: 0) {
                topBar
                Spacer()
                bottomBar
            }
            .transition(.opacity)
        }
    }

    private var topBar: some View {
        HStack(spacing: 4) {
            // Room for the window's traffic lights.
            Spacer().frame(width: 70)
            iconButton("chevron.left", "Library (⌘L)") { model.backToLibrary() }
            VStack(spacing: 1) {
                Text(model.title).font(.geist(13, 500)).lineLimit(1)
                if let a = model.author { Text(a).font(.geist(11)).foregroundStyle(theme.quiet).lineLimit(1) }
            }
            .frame(maxWidth: .infinity)
            iconButton(model.bookmarked ? "bookmark.fill" : "bookmark", "Bookmark (⌘D)") { model.toggleBookmark() }
        }
        .foregroundStyle(theme.fg)
        .padding(.horizontal, 10).padding(.top, 6).padding(.bottom, 8)
        .background(theme.bg.opacity(0.97))
        .overlay(alignment: .bottom) { theme.quiet.opacity(0.25).frame(height: 0.5) }
        .onHover { model.chromeOverChrome = $0 }
    }

    private var bottomBar: some View {
        VStack(spacing: 10) {
            HStack {
                Text(joinDot(model.chapterTitle, model.timeLeft)).lineLimit(1)
                Spacer()
                Text(model.percent ?? "")
            }
            .font(.geist(11)).foregroundStyle(theme.quiet)
            Scrubber(model: model, theme: theme)
            HStack {
                iconButton("list.bullet", "Contents (⌥⌘S)") { model.toggle(.contents) }
                    .popover(isPresented: panelBinding(.contents), arrowEdge: .bottom) { ContentsPanel(model: model).frame(width: 340, height: 520) }
                Spacer()
                iconButton("magnifyingglass", "Search (⌘F)") { model.toggle(.search) }
                    .popover(isPresented: panelBinding(.search), arrowEdge: .bottom) { SearchPanel(model: model).frame(width: 360, height: 520) }
                Spacer()
                textButton("Aa", "Text settings (⌘T)") { model.toggle(.aa) }
                    .popover(isPresented: panelBinding(.aa), arrowEdge: .bottom) { AaPanel(model: model).frame(width: 320) }
            }
            .padding(.horizontal, 24)
        }
        .foregroundStyle(theme.fg)
        .padding(.horizontal, 16).padding(.top, 10).padding(.bottom, 12)
        .background(theme.bg.opacity(0.97))
        .overlay(alignment: .top) { theme.quiet.opacity(0.25).frame(height: 0.5) }
        .onHover { model.chromeOverChrome = $0 }
    }

    private func panelBinding(_ p: ReaderModel.Panel) -> Binding<Bool> {
        Binding(get: { model.panel == p }, set: { if !$0, model.panel == p { model.panel = nil } })
    }

    private func iconButton(_ symbol: String, _ help: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 15, weight: .light)).frame(width: 34, height: 30).contentShape(Rectangle())
        }
        .buttonStyle(.plain).help(help)
    }

    private func textButton(_ label: String, _ help: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label).font(.geist(15, 500)).frame(width: 34, height: 30).contentShape(Rectangle())
        }
        .buttonStyle(.plain).help(help)
    }

    private func pill(_ s: String) -> some View {
        Text(s).font(.geist(13, 500)).foregroundStyle(Chrome.dark.fg)
            .padding(.horizontal, 14).padding(.vertical, 8)
            .background(Chrome.dark.surface.opacity(0.92), in: RoundedRectangle(cornerRadius: 10))
            .allowsHitTesting(false)
    }
}

/// Book scrubber with top-level chapter ticks; jumps on release, shows the chapter while dragging.
struct Scrubber: View {
    let model: ReaderModel
    let theme: PageTheme
    @State private var drag: Double?

    var body: some View {
        let value = drag ?? model.location?.totalProgression ?? 0
        GeometryReader { geo in
            let w = geo.size.width
            ZStack(alignment: .leading) {
                Capsule().fill(theme.quiet.opacity(0.3)).frame(height: 2)
                Capsule().fill(theme.fg).frame(width: max(0, w * value), height: 2)
                ForEach(model.toc.filter { $0.depth == 0 }) { item in
                    if let p = item.totalProgression, p > 0.001 {
                        Rectangle().fill(theme.quiet.opacity(0.7)).frame(width: 1, height: 6).offset(x: w * p)
                    }
                }
                Circle().fill(theme.fg).frame(width: 10, height: 10).offset(x: w * value - 5)
            }
            .frame(height: 16)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { drag = min(max($0.location.x / w, 0), 1) }
                .onEnded { _ in
                    if let d = drag { model.scrub(to: d) }
                    drag = nil
                })
            .overlay(alignment: .top) {
                if let d = drag, let ch = chapterAt(model.toc, d) {
                    Text(joinDot(ch.title, percentLabel(d))).font(.geist(11)).foregroundStyle(theme.fg)
                        .padding(.horizontal, 8).padding(.vertical, 4)
                        .background(theme.bg, in: RoundedRectangle(cornerRadius: 6))
                        .offset(y: -28)
                }
            }
        }
        .frame(height: 16)
    }
}

/// Places the engine's view controller full-bleed.
struct EngineHost: UIViewControllerRepresentable {
    let engine: ReaderEngine
    func makeUIViewController(context: Context) -> UIViewController { engine.viewController }
    func updateUIViewController(_ vc: UIViewController, context: Context) {}
}
