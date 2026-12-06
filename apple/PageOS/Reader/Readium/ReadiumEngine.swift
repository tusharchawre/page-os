@preconcurrency import ReadiumNavigator
@preconcurrency import ReadiumShared
@preconcurrency import ReadiumStreamer
import UIKit

/// The Readium implementation of ReaderEngine. One per open book.
@MainActor
final class ReadiumEngine: NSObject, ReaderEngine {
    weak var delegate: ReaderEngineDelegate?
    private(set) var tableOfContents: [TocItem] = []
    private(set) var positionsLeftInChapter: Int?
    private(set) var positionSpan: Double = 0.001

    private let host = EngineHostViewController()
    var viewController: UIViewController { host }

    private var publication: Publication?
    private var navigator: EPUBNavigatorViewController?
    private let adapter = DirectionalNavigationAdapter()
    private var prefs = ReaderPrefs()
    private var marks: [HighlightMark] = []
    private var titles: [String: String] = [:]
    private var positionsByOrder: [[Locator]] = []
    private var resourceSpans: [String: ClosedRange<Double>] = [:]
    /// The next reported location comes from a jump (TOC, scrubber, search), not a page turn.
    private var pendingJump = true

    var hasSelection: Bool { navigator?.currentSelection != nil }

    // MARK: Open

    func open(fileURL: URL, at: BookLocation?, prefs: ReaderPrefs) async -> Bool {
        self.prefs = prefs
        guard let pub = await Self.openPublication(fileURL) else { return false }
        publication = pub
        host.engine = self

        let order = pub.readingOrder.map { $0.href }
        let tocLinks = flatten((try? await pub.tableOfContents().get()) ?? pub.manifest.tableOfContents)
        titles = chapterTitles(readingOrder: order, toc: tocLinks.map { ($0.link.href, $0.link.title) })
        positionsByOrder = (try? await pub.positionsByReadingOrder().get()) ?? []
        let total = positionsByOrder.reduce(0) { $0 + $1.count }
        var seen = 0
        for (i, link) in pub.readingOrder.enumerated() where i < positionsByOrder.count {
            let n = positionsByOrder[i].count
            if total > 0 { resourceSpans[withoutFragment(link.href)] = Double(seen) / Double(total) ... Double(seen + n) / Double(total) }
            seen += n
        }
        var items: [TocItem] = []
        for (i, entry) in tocLinks.enumerated() {
            let loc = await pub.locate(entry.link)
            let bl = BookLocation(href: entry.link.href, progression: loc?.locations.progression ?? 0,
                                  totalProgression: loc?.locations.totalProgression ?? resourceSpans[withoutFragment(entry.link.href)]?.lowerBound,
                                  chapterTitle: entry.link.title)
            items.append(TocItem(id: i, title: entry.link.title?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "Untitled",
                                 location: bl, depth: entry.depth, totalProgression: bl.totalProgression))
        }
        tableOfContents = items

        let start: Locator?
        if let at { start = await locator(for: at) } else { start = await firstContentLocator(pub) }
        build(at: start)
        return true
    }

    private static func openPublication(_ url: URL) async -> Publication? {
        guard let file = FileURL(url: url) else { return nil }
        let http = DefaultHTTPClient()
        let retriever = AssetRetriever(httpClient: http)
        let opener = PublicationOpener(parser: DefaultPublicationParser(httpClient: http, assetRetriever: retriever, pdfFactory: DefaultPDFDocumentFactory()))
        guard case let .success(asset) = await retriever.retrieve(url: file),
              case let .success(pub) = await opener.open(asset: asset, allowUserInteraction: false) else { return nil }
        return pub
    }

    private func flatten(_ links: [Link], depth: Int = 0) -> [(link: Link, depth: Int)] {
        links.flatMap { [($0, depth)] + flatten($0.children, depth: depth + 1) }
    }

    /// New books skip up to 3 leading cover-only or blank items (as on Android).
    private func firstContentLocator(_ pub: Publication) async -> Locator? {
        var i = 0
        while i < min(3, pub.readingOrder.count - 1) {
            guard let res = pub.get(pub.readingOrder[i]), case let .success(html) = await res.readAsString(),
                  looksLikeCoverOrBlank(html) else { break }
            i += 1
        }
        return i == 0 ? nil : await pub.locate(pub.readingOrder[i])
    }

    /// (Re)creates the navigator. Selection colours are fixed per navigator, so a theme change rebuilds it.
    private func build(at start: Locator?) {
        guard let pub = publication else { return }
        if let old = navigator {
            old.willMove(toParent: nil)
            old.view.removeFromSuperview()
            old.removeFromParent()
        }
        let (selBg, selFg) = prefs.theme.selection
        let config = EPUBNavigatorViewController.Configuration(
            preferences: epubPreferences(prefs),
            editingActions: [.copy, .lookup, EditingAction(title: "Highlight", action: #selector(EngineHostViewController.pageosHighlight))],
            decorationTemplates: decorationTemplates(),
            fontFamilyDeclarations: fontDeclarations(),
            readiumCSSRSProperties: CSSRSProperties(selectionTextColor: CSSHexColor(selFg), selectionBackgroundColor: CSSHexColor(selBg))
        )
        guard let nav = try? EPUBNavigatorViewController(publication: pub, initialLocation: start, config: config) else { return }
        nav.delegate = self
        host.install(nav)
        host.view.backgroundColor = UIColor(hex: prefs.theme.bgHex)
        adapter.bind(to: nav)
        nav.addObserver(.tap { [weak self] _ in
            self?.delegate?.engineDidTapCentre()
            return true
        })
        nav.observeDecorationInteractions(inGroup: "highlights") { [weak self] event in
            if let id = Int64(event.decoration.id) { self?.delegate?.engine(didTapHighlight: id) }
        }
        navigator = nav
        pendingJump = true
        applyDecorations()
    }

    // MARK: Navigation

    func goTo(_ location: BookLocation) {
        Task {
            guard let l = await locator(for: location) else { return }
            pendingJump = true
            _ = await navigator?.go(to: l, options: .init(animated: false))
        }
    }

    func goTo(_ anchor: TextAnchor) {
        Task {
            guard var l = await locator(for: anchor.location) else { return }
            l = l.copy(text: { $0 = .init(after: anchor.after, before: anchor.before, highlight: anchor.highlight) })
            pendingJump = true
            _ = await navigator?.go(to: l, options: .init(animated: false))
        }
    }

    func goToProgression(_ total: Double) {
        Task {
            guard let l = await publication?.locate(progression: min(max(total, 0), 1)) else { return }
            pendingJump = true
            _ = await navigator?.go(to: l, options: .init(animated: false))
        }
    }

    func next() { Task { _ = await navigator?.goForward(options: .init(animated: false)) } }
    func prev() { Task { _ = await navigator?.goBackward(options: .init(animated: false)) } }

    /// Href + progression only (a snippet search could land on an earlier occurrence); a #fragment goes to that element.
    private func locator(for at: BookLocation) async -> Locator? {
        guard let pub = publication, let url = AnyURL(string: withoutFragment(at.href)),
              let link = pub.linkWithHREF(url), let base = await pub.locate(link) else { return nil }
        let parts = at.href.split(separator: "#", maxSplits: 1)
        if parts.count == 2 {
            return base.copy(locations: { $0 = .init(fragments: [String(parts[1])], totalProgression: at.totalProgression) })
        }
        return base.copy(locations: { $0 = .init(progression: min(max(at.progression, 0), 1), totalProgression: at.totalProgression) })
    }

    // MARK: Prefs

    func applyPrefs(_ next: ReaderPrefs) {
        let themeChanged = next.theme != prefs.theme
        prefs = next
        host.view.backgroundColor = UIColor(hex: next.theme.bgHex)
        if themeChanged {
            build(at: navigator?.currentLocation)
        } else {
            navigator?.submitPreferences(epubPreferences(next))
        }
    }

    /// Explicit colours rather than Readium's themes so the page matches our hexes. Line height,
    /// justification and hyphens only apply with publisher styles off.
    private func epubPreferences(_ p: ReaderPrefs) -> EPUBPreferences {
        EPUBPreferences(
            backgroundColor: ReadiumNavigator.Color(hex: String(format: "#%06X", p.theme.bgHex)),
            columnCount: p.twoPages ? .two : .one,
            fontFamily: FontFamily(rawValue: p.font.cssFamily),
            fontSize: ReaderPrefs.clampScale(p.fontScale),
            hyphens: p.justify,
            lineHeight: p.lineSpacing.value,
            pageMargins: p.margins.readiumFactor,
            publisherStyles: false,
            scroll: false,
            spread: .never,
            textAlign: p.justify ? .justify : .start,
            textColor: ReadiumNavigator.Color(hex: String(format: "#%06X", p.theme.fgHex))
        )
    }

    private func fontDeclarations() -> [AnyHTMLFontFamilyDeclaration] {
        guard let res = Bundle.main.resourceURL.flatMap(FileURL.init(url:)) else { return [] }
        func face(_ file: String, _ style: CSSFontStyle, _ weight: CSSFontWeight) -> CSSFontFace {
            CSSFontFace(file: res.appendingPath(file, isDirectory: false), style: style, weight: weight)
        }
        return [
            CSSFontFamilyDeclaration(fontFamily: FontFamily(rawValue: ReaderFont.literata.cssFamily), fontFaces: [
                face("literata.ttf", .normal, .variable(200 ... 900)), face("literata-italic.ttf", .italic, .variable(200 ... 900)),
            ]).eraseToAnyHTMLFontFamilyDeclaration(),
            CSSFontFamilyDeclaration(fontFamily: FontFamily(rawValue: ReaderFont.sourceSerif.cssFamily), fontFaces: [
                face("source-serif-4.ttf", .normal, .variable(200 ... 900)), face("source-serif-4-italic.ttf", .italic, .variable(200 ... 900)),
            ]).eraseToAnyHTMLFontFamilyDeclaration(),
            CSSFontFamilyDeclaration(fontFamily: FontFamily(rawValue: ReaderFont.atkinson.cssFamily), fontFaces: [
                face("atkinson-hyperlegible-regular.ttf", .normal, .standard(.normal)),
                face("atkinson-hyperlegible-bold.ttf", .normal, .standard(.bold)),
                face("atkinson-hyperlegible-italic.ttf", .italic, .standard(.normal)),
                face("atkinson-hyperlegible-bolditalic.ttf", .italic, .standard(.bold)),
            ]).eraseToAnyHTMLFontFamilyDeclaration(),
        ]
    }

    // MARK: Highlights

    func setHighlights(_ marks: [HighlightMark]) {
        self.marks = marks
        applyDecorations()
    }

    private func applyDecorations() {
        guard let nav = navigator else { return }
        Task {
            var decorations: [Decoration] = []
            for m in marks {
                guard let base = await locator(for: m.anchor.location) else { continue }
                let l = base.copy(text: { $0 = .init(after: m.anchor.after, before: m.anchor.before, highlight: m.anchor.highlight) })
                decorations.append(Decoration(id: String(m.id), locator: l, style: .highlight(tint: UIColor(hex: UInt32(bitPattern: m.color) & 0xFFFFFF)),
                                              userInfo: ["dark": prefs.theme.isDark]))
            }
            nav.apply(decorations: decorations, in: "highlights")
        }
    }

    /// Our highlight: theme-aware, behind the text, multiplied into light paper; lifted tint on dark pages.
    private func decorationTemplates() -> [Decoration.Style.Id: HTMLDecorationTemplate] {
        var t = HTMLDecorationTemplate.defaultTemplates()
        t[.highlight] = HTMLDecorationTemplate(
            layout: .boxes, width: .wrap,
            element: { d in
                let tint = (d.style.config as? Decoration.Style.HighlightConfig)?.tint ?? UIColor(hex: 0xF2C94C)
                let dark = d.userInfo["dark"] as? Bool ?? false
                var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
                tint.getRed(&r, green: &g, blue: &b, alpha: &a)
                func c(_ v: CGFloat) -> Int { let i = Int(v * 255); return dark ? i + Int(Double(255 - i) * 0.2) : i }
                let css = String(format: "background-color: rgba(%d, %d, %d, %.2f) !important; mix-blend-mode: %@;",
                                 c(r), c(g), c(b), dark ? 0.30 : 0.38, dark ? "normal" : "multiply")
                return "<div class=\"pageos-highlight\" style=\"\(css)\"/>"
            },
            stylesheet: ".pageos-highlight { margin-left: -2px; padding: 0 2px; box-sizing: content-box; border-radius: 3px; z-index: -1; }"
        )
        return t
    }

    func highlightSelection() -> Bool {
        guard let sel = navigator?.currentSelection, let anchor = textAnchor(sel.locator) else { return false }
        delegate?.engine(didRequest: .highlight, anchor: anchor)
        clearSelection()
        return true
    }

    func clearSelection() { navigator?.clearSelection() }

    // MARK: Search

    func search(_ query: String, onUpdate: @escaping @MainActor ([SearchHit], Bool) -> Void) -> Task<Void, Never> {
        Task { [weak self] in
            guard let pub = self?.publication, case let .success(it) = await pub.search(query: query) else { onUpdate([], true); return }
            var hits: [SearchHit] = []
            while !Task.isCancelled, case let .success(page?) = await it.next() {
                guard let self else { return }
                for l in page.locators {
                    guard let anchor = self.textAnchor(l) else { continue }
                    let total = l.locations.totalProgression ?? self.resourceSpans[withoutFragment(l.href.string)].map {
                        $0.lowerBound + ($0.upperBound - $0.lowerBound) * (l.locations.progression ?? 0)
                    }
                    var a = anchor
                    a.location.totalProgression = total
                    hits.append(SearchHit(id: hits.count, anchor: a, chapterTitle: a.location.chapterTitle, totalProgression: total))
                }
                onUpdate(hits, false)
            }
            it.close()
            if !Task.isCancelled { onUpdate(hits, true) }
        }
    }

    func close() {
        navigator = nil
        publication?.close()
        publication = nil
    }

    // MARK: Mapping

    private func bookLocation(_ l: Locator) -> BookLocation {
        let href = l.href.string
        let title = l.title.flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 } ?? titles[withoutFragment(href)]
        return BookLocation(href: href, progression: min(max(l.locations.progression ?? 0, 0), 1),
                            totalProgression: l.locations.totalProgression.map { min(max($0, 0), 1) },
                            chapterTitle: title, textSnippet: snippetOf(highlight: l.text.highlight, before: l.text.before, after: l.text.after))
    }

    private func textAnchor(_ l: Locator) -> TextAnchor? {
        guard let h = l.text.highlight, !h.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return TextAnchor(location: bookLocation(l), highlight: h, before: l.text.before, after: l.text.after)
    }

    fileprivate func pinched(_ scale: Double, ended: Bool) { delegate?.engine(didPinch: scale, ended: ended) }
    fileprivate func hovered() { delegate?.engineDidHover() }
}

extension ReadiumEngine: EPUBNavigatorDelegate {
    func navigator(_ navigator: Navigator, locationDidChange locator: Locator) {
        let jump = pendingJump
        pendingJump = false
        if let pos = locator.locations.position,
           let idx = publication?.readingOrder.firstIndex(where: { withoutFragment($0.href) == withoutFragment(locator.href.string) }),
           idx < positionsByOrder.count, let last = positionsByOrder[idx].last?.locations.position {
            positionsLeftInChapter = max(0, last - pos)
            positionSpan = 1 / Double(max(positionsByOrder[idx].count, 1))
        } else {
            positionsLeftInChapter = nil
        }
        delegate?.engine(didMoveTo: bookLocation(locator), position: locator.locations.position, jump: jump)
    }

    func navigator(_ navigator: Navigator, presentError error: NavigatorError) {}
}

/// Hosts the navigator; receives the selection menu's Highlight action through the responder
/// chain, trackpad pinches and pointer hovers.
@MainActor
final class EngineHostViewController: UIViewController, UIGestureRecognizerDelegate {
    weak var engine: ReadiumEngine?

    override func viewDidLoad() {
        super.viewDidLoad()
        let hover = UIHoverGestureRecognizer(target: self, action: #selector(onHover))
        let pinch = UIPinchGestureRecognizer(target: self, action: #selector(onPinch(_:)))
        for g in [hover, pinch] as [UIGestureRecognizer] { g.delegate = self; view.addGestureRecognizer(g) }
    }

    func install(_ child: UIViewController) {
        addChild(child)
        child.view.frame = view.bounds
        child.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(child.view)
        child.didMove(toParent: self)
    }

    @objc func pageosHighlight() { _ = engine?.highlightSelection() }
    @objc private func onHover() { engine?.hovered() }
    @objc private func onPinch(_ g: UIPinchGestureRecognizer) {
        switch g.state {
        case .changed: engine?.pinched(g.scale, ended: false)
        case .ended, .cancelled: engine?.pinched(g.scale, ended: true)
        default: break
        }
    }

    nonisolated func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
}
