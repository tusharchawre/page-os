import SwiftUI
import UIKit

// Popovers and sheets over the reader: Aa, Contents (chapters / bookmarks / highlights),
// Search, and the highlight editor. They use the app chrome colours, not the page theme.

struct AaPanel: View {
    let model: ReaderModel
    @Environment(\.colorScheme) private var scheme
    private var c: Chrome { .of(scheme) }
    private var p: ReaderPrefs { model.prefs }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            section("THEME") {
                HStack(spacing: 10) {
                    ForEach(PageTheme.allCases) { t in
                        Button { model.updatePrefs { $0.theme = t } } label: {
                            Text("Aa").font(.custom("Literata", size: 15)).foregroundStyle(t.fg)
                                .frame(maxWidth: .infinity, minHeight: 38)
                                .background(t.bg, in: RoundedRectangle(cornerRadius: 8))
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(p.theme == t ? c.fg : c.line, lineWidth: p.theme == t ? 2 : 1))
                        }
                        .buttonStyle(.plain).help(t.rawValue)
                    }
                }
            }
            section("SIZE  \(ReaderPrefs.sizePercentLabel(p.fontScale))") {
                HStack(spacing: 12) {
                    Button { model.stepFont(-0.1) } label: { Text("A").font(.geist(13)) }.buttonStyle(.plain)
                    Slider(value: Binding(get: { p.fontScale }, set: { v in model.updatePrefs { $0.fontScale = v } }),
                           in: ReaderPrefs.minFontScale ... ReaderPrefs.maxFontScale, step: 0.05)
                    Button { model.stepFont(0.1) } label: { Text("A").font(.geist(19)) }.buttonStyle(.plain)
                }
            }
            section("FONT") {
                segmented(ReaderFont.allCases, selected: p.font, label: { Text($0.label).font(.custom(fontName($0), size: 13)) }) { f in model.updatePrefs { $0.font = f } }
            }
            HStack(alignment: .top, spacing: 16) {
                section("LINE SPACING") {
                    segmented(LineSpacing.allCases, selected: p.lineSpacing, label: { Text(String($0.value)).font(.geist(12)) }) { v in model.updatePrefs { $0.lineSpacing = v } }
                }
                section("MARGINS") {
                    segmented(PageMargins.allCases, selected: p.margins, label: { Text($0.label).font(.geist(12)) }) { v in model.updatePrefs { $0.margins = v } }
                }
            }
            Toggle("Justify text", isOn: Binding(get: { p.justify }, set: { v in model.updatePrefs { $0.justify = v } }))
            Toggle("Two pages", isOn: Binding(get: { p.twoPages }, set: { v in model.updatePrefs { $0.twoPages = v } }))
        }
        .font(.geist(13))
        .tint(c.fg)
        .padding(18)
    }

    private func fontName(_ f: ReaderFont) -> String { f == .literata ? "Literata" : (f == .sourceSerif ? "Source Serif 4" : "Atkinson Hyperlegible") }

    private func section<Content: View>(_ title: String, @ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.geist(10, 500)).tracking(1.2).foregroundStyle(c.muted)
            content()
        }
    }

    private func segmented<T: Hashable, L: View>(_ items: [T], selected: T, label: @escaping (T) -> L, pick: @escaping (T) -> Void) -> some View {
        HStack(spacing: 0) {
            ForEach(items, id: \.self) { item in
                Button { pick(item) } label: {
                    label(item).frame(maxWidth: .infinity, minHeight: 30)
                        .background(item == selected ? c.selected : Color.clear, in: RoundedRectangle(cornerRadius: 6))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(2)
        .background(c.surface, in: RoundedRectangle(cornerRadius: 8))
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
