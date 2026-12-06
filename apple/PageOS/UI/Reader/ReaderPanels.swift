import SwiftUI
import UIKit

// Popovers and sheets over the reader: Aa, Contents (chapters / bookmarks / highlights),
// Search, and the highlight editor. They use the app chrome colours, not the page theme.

/// The phone's Display sheet (ui/reader/aa/AaSheet.kt), always dark chrome: font, size, line
/// spacing and margins, justify, page theme. (No brightness on a Mac; "Two pages" is Mac-only.)
struct AaPanel: View {
    let model: ReaderModel
    private let c = Chrome.dark
    private var p: ReaderPrefs { model.prefs }
    /// The size slider shows a local value while dragging; it's written once on release (re-pagination).
    @State private var dragScale: Double?

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            header
            group("Font") {
                segmented(ReaderFont.allCases, selected: p.font, height: 40) { f, col in
                    Text(f.label).font(.custom(fontName(f), size: 15)).foregroundStyle(col).lineLimit(1)
                } pick: { f in model.updatePrefs { $0.font = f } }
            }
            size
            HStack(alignment: .top, spacing: 12) {
                group("Line spacing") {
                    segmented(LineSpacing.allCases, selected: p.lineSpacing, height: 36) { v, col in
                        Text(String(v.value)).font(.geist(13)).foregroundStyle(col)
                    } pick: { v in model.updatePrefs { $0.lineSpacing = v } }
                }
                group("Margins") {
                    segmented(PageMargins.allCases, selected: p.margins, height: 36) { v, col in
                        Text(v.label).font(.geist(13)).foregroundStyle(col)
                    } pick: { v in model.updatePrefs { $0.margins = v } }
                }
            }
            switchRow("Justify", on: p.justify) { v in model.updatePrefs { $0.justify = v } }
            switchRow("Two pages", on: p.twoPages) { v in model.updatePrefs { $0.twoPages = v } }
            group("Page") {
                HStack {
                    ForEach(PageTheme.allCases) { t in
                        Spacer(minLength: 0)
                        swatch(t)
                        Spacer(minLength: 0)
                    }
                }
            }
        }
        .foregroundStyle(c.fg)
        .padding(.horizontal, 20).padding(.bottom, 28)
    }

    private var header: some View {
        VStack(spacing: 0) {
            RoundedRectangle(cornerRadius: 2).fill(Color(hex: 0x3A3A3A)).frame(width: 36, height: 4).padding(.top, 8)
            HStack {
                Text("Display").font(.geist(17, 600))
                Spacer()
                Button { model.panel = nil } label: {
                    Text("Done").font(.geist(15, 500)).frame(minWidth: 44, minHeight: 44, alignment: .trailing).contentShape(Rectangle())
                }
                .buttonStyle(.plain).keyboardShortcut(.cancelAction)
            }
            .padding(.top, 8)
        }
    }

    private var size: some View {
        let shown = dragScale ?? p.fontScale
        let step = { (d: Double) in
            dragScale = nil
            let next = ReaderPrefs.snapScale(p.fontScale + d)
            if next != p.fontScale { model.updatePrefs { $0.fontScale = next } }
        }
        return group("Size", trailing: Text(ReaderPrefs.sizePercentLabel(shown)).font(.geist(13)).foregroundStyle(c.fg)) {
            HStack(spacing: 0) {
                sizeButton(14, enabled: p.fontScale > ReaderPrefs.minFontScale) { step(-0.1) }
                ThinSlider(value: shown, range: ReaderPrefs.minFontScale ... ReaderPrefs.maxFontScale) { v in
                    dragScale = ReaderPrefs.snapScale(v)
                } onEnd: {
                    if let d = dragScale { if d != p.fontScale { model.updatePrefs { $0.fontScale = d } } else { dragScale = nil } }
                }
                .padding(.horizontal, 8)
                sizeButton(21, enabled: p.fontScale < ReaderPrefs.maxFontScale) { step(0.1) }
            }
        }
        .onChange(of: p.fontScale) { dragScale = nil }
    }

    private func sizeButton(_ pt: CGFloat, enabled: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text("A").font(.geist(pt)).foregroundStyle(enabled ? c.fg : c.muted).frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain).disabled(!enabled)
    }

    /// Material-style switch in the phone's colours: on = fg track, bg thumb; off = line track, fg thumb.
    private func switchRow(_ title: String, on: Bool, _ set: @escaping (Bool) -> Void) -> some View {
        Button { set(!on) } label: {
            HStack {
                Text(title).font(.geist(15))
                Spacer()
                ZStack(alignment: on ? .trailing : .leading) {
                    Capsule().fill(on ? c.fg : c.line).frame(width: 52, height: 32)
                    Circle().fill(on ? c.bg : c.fg).frame(width: on ? 24 : 16, height: on ? 24 : 16).padding(.horizontal, on ? 4 : 8)
                }
                .animation(.easeOut(duration: 0.15), value: on)
            }
            .frame(height: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    /// 44 pt page-colour circle with a 1 pt line ring; the selected one gets a 3 pt fg ring outside.
    private func swatch(_ t: PageTheme) -> some View {
        Button { model.updatePrefs { $0.theme = t } } label: {
            VStack(spacing: 4) {
                ZStack {
                    Circle().fill(t.bg).frame(width: 44, height: 44)
                    Circle().stroke(c.line, lineWidth: 1).frame(width: 43, height: 43)
                    if p.theme == t { Circle().stroke(c.fg, lineWidth: 3).frame(width: 51, height: 51) }
                }
                .frame(width: 54, height: 54)
                Text(t.rawValue).font(.geist(12)).foregroundStyle(p.theme == t ? c.fg : c.muted)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func fontName(_ f: ReaderFont) -> String { f == .literata ? "Literata" : (f == .sourceSerif ? "Source Serif 4" : "Atkinson Hyperlegible") }

    private func group<Content: View>(_ title: String, trailing: Text? = nil, @ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(title).font(.geist(13)).foregroundStyle(c.muted)
                Spacer()
                if let trailing { trailing }
            }
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// The phone's segmented control: #0A0A0A container (3 pt padding, 12 pt corners), the selected
    /// segment #2E2E2E (9 pt corners).
    private func segmented<T: Hashable, L: View>(_ items: [T], selected: T, height: CGFloat, @ViewBuilder label: @escaping (T, Color) -> L, pick: @escaping (T) -> Void) -> some View {
        HStack(spacing: 0) {
            ForEach(items, id: \.self) { item in
                Button { pick(item) } label: {
                    label(item, item == selected ? c.fg : c.muted)
                        .frame(maxWidth: .infinity).frame(height: height - 6)
                        .background(item == selected ? c.selected : Color.clear, in: RoundedRectangle(cornerRadius: 9))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 3)
        .frame(height: height)
        .background(c.bg, in: RoundedRectangle(cornerRadius: 12))
        .frame(height: max(height, 44))
    }
}

/// The phone's thin slider: 2 pt #333333 track, fg fill, 16 pt fg knob.
struct ThinSlider: View {
    let value: Double
    let range: ClosedRange<Double>
    let onChange: (Double) -> Void
    var onEnd: () -> Void = {}

    var body: some View {
        GeometryReader { geo in
            let r: CGFloat = 8
            let w = geo.size.width - 2 * r
            let f = CGFloat((min(max(value, range.lowerBound), range.upperBound) - range.lowerBound) / (range.upperBound - range.lowerBound))
            ZStack(alignment: .leading) {
                Capsule().fill(Chrome.dark.line).frame(width: w, height: 2).offset(x: r)
                Capsule().fill(Chrome.dark.fg).frame(width: w * f, height: 2).offset(x: r)
                Circle().fill(Chrome.dark.fg).frame(width: 2 * r, height: 2 * r).offset(x: w * f)
            }
            .frame(width: geo.size.width, height: 44)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { g in
                    let t = Double(min(max((g.location.x - r) / w, 0), 1))
                    onChange(range.lowerBound + t * (range.upperBound - range.lowerBound))
                }
                .onEnded { _ in onEnd() })
        }
        .frame(height: 44)
    }
}

struct ContentsPanel: View {
    @Bindable var model: ReaderModel
    @Environment(\.colorScheme) private var scheme
    private var c: Chrome { .of(scheme) }

    var body: some View {
        VStack(spacing: 0) {
            Picker("", selection: $model.contentsTab) {
                ForEach(ReaderModel.ContentsTab.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented).labelsHidden().padding(12)
            Divider()
            switch model.contentsTab {
            case .chapters: chapters
            case .bookmarks: bookmarks
            case .highlights: highlights
            }
        }
        .font(.geist(13))
    }

    private var chapters: some View {
        let current = currentTocIndex(model.toc, at: model.location)
        return ScrollViewReader { proxy in
            List(model.toc) { item in
                Button { model.goTo(item.location) } label: {
                    HStack {
                        Text(item.title).fontWeight(item.id == current ? .semibold : .regular).lineLimit(2)
                        Spacer()
                        if let p = percentLabel(item.totalProgression) { Text(p).font(.geist(11)).foregroundStyle(c.muted) }
                    }
                    .padding(.leading, CGFloat(item.depth) * 14)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .listRowBackground(item.id == current ? c.selected : Color.clear)
                .id(item.id)
            }
            .listStyle(.plain)
            .onAppear { if current >= 0 { proxy.scrollTo(current, anchor: .center) } }
        }
    }

    @ViewBuilder private var bookmarks: some View {
        if model.bookmarks.isEmpty {
            empty("No bookmarks yet", "Press ⌘D to bookmark a page")
        } else {
            List(model.bookmarks) { b in
                let loc = BookLocation.fromJSON(b.locator)
                Button { if let loc { model.goTo(loc) } } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(joinDot(b.chapterTitle ?? "Bookmark", percentLabel(loc?.totalProgression))).font(.geist(13, 500))
                        if let s = loc?.textSnippet { Text(s).font(.geist(12)).foregroundStyle(c.muted).lineLimit(2) }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .contextMenu { Button("Delete Bookmark", role: .destructive) { model.delete(b) } }
            }
            .listStyle(.plain)
        }
    }

    @ViewBuilder private var highlights: some View {
        if model.highlights.isEmpty {
            empty("No highlights yet", "Select text, then right-click → Highlight (⇧⌘H)")
        } else {
            List(model.highlights) { h in
                let a = TextAnchor.fromJSON(h.locator)
                Button { if let a { model.goTo(a) } } label: {
                    HStack(alignment: .top, spacing: 10) {
                        highlightSwatch(h.color).frame(width: 3).clipShape(Capsule())
                        VStack(alignment: .leading, spacing: 4) {
                            Text(h.text).lineLimit(4)
                            if let n = h.note { Text(n).font(.geist(12)).foregroundStyle(c.muted).lineLimit(3) }
                            Text(joinDot(a?.location.chapterTitle, percentLabel(a?.location.totalProgression))).font(.geist(11)).foregroundStyle(c.muted)
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .contextMenu {
                    Button("Edit…") { model.panel = nil; model.editingHighlight = h }
                    Button("Copy Text") { UIPasteboard.general.string = h.text }
                    Button("Delete Highlight", role: .destructive) { model.delete(h) }
                }
            }
            .listStyle(.plain)
        }
    }

    private func empty(_ title: String, _ hint: String) -> some View {
        VStack(spacing: 6) {
            Text(title).font(.geist(14, 500))
            Text(hint).font(.geist(12)).foregroundStyle(c.muted).multilineTextAlignment(.center)
        }
        .padding(30).frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

struct SearchPanel: View {
    @Bindable var model: ReaderModel
    @FocusState private var focused: Bool
    @Environment(\.colorScheme) private var scheme
    private var c: Chrome { .of(scheme) }

    var body: some View {
        VStack(spacing: 0) {
            TextField("Search in book", text: $model.query)
                .textFieldStyle(.roundedBorder)
                .focused($focused)
                .onSubmit { model.runSearch() }
                .padding(12)
            if let s = searchStatus(query: model.query, count: model.hits.count, running: model.searching) {
                HStack {
                    Text(s).font(.geist(11)).foregroundStyle(c.muted)
                    if model.searching { ProgressView().controlSize(.mini) }
                    Spacer()
                }
                .padding(.horizontal, 14).padding(.bottom, 6)
            }
            Divider()
            List {
                ForEach(groupByChapter(model.hits)) { section in
                    Section(section.title ?? "") {
                        ForEach(section.hits) { hit in
                            Button { model.open(hit) } label: { row(hit).contentShape(Rectangle()) }.buttonStyle(.plain)
                        }
                    }
                }
            }
            .listStyle(.plain)
        }
        .font(.geist(13))
        .onAppear { focused = true }
    }

    private func row(_ hit: SearchHit) -> some View {
        let s = snippet(hit)
        return (Text(s.before).foregroundColor(c.muted) + Text(s.match).bold() + Text(s.after).foregroundColor(c.muted))
            .font(.geist(12)).lineLimit(3)
    }
}

struct HighlightEditor: View {
    let model: ReaderModel
    let highlight: Highlight
    @State private var note: String
    @Environment(\.dismiss) private var dismiss

    init(model: ReaderModel, highlight: Highlight) {
        self.model = model
        self.highlight = highlight
        _note = State(initialValue: highlight.note ?? "")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(highlight.text).font(.custom("Literata", size: 14)).lineLimit(6)
            HStack(spacing: 12) {
                ForEach(highlightColors, id: \.self) { col in
                    Button { model.setColor(highlight, col) } label: {
                        Circle().fill(highlightSwatch(col)).frame(width: 24, height: 24)
                            .overlay(Circle().stroke(Color.primary, lineWidth: (highlight.color & 0xFFFFFF) == (col & 0xFFFFFF) ? 2 : 0).padding(-3))
                    }
                    .buttonStyle(.plain)
                }
            }
            TextField("Add a note", text: $note, axis: .vertical).lineLimit(3 ... 6).textFieldStyle(.roundedBorder)
            HStack {
                Button("Delete", role: .destructive) { model.delete(highlight); dismiss() }
                Button("Copy") { UIPasteboard.general.string = highlight.text }
                Spacer()
                Button("Done") {
                    model.setNote(highlight, note)
                    dismiss()
                }
                .keyboardShortcut(.defaultAction)
            }
        }
        .font(.geist(13))
        .padding(22)
        .frame(width: 380)
    }
}
