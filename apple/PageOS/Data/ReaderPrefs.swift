import Foundation
import Observation

enum ReaderFont: String, Codable, CaseIterable, Identifiable, Sendable {
    case literata = "Literata", sourceSerif = "SourceSerif", atkinson = "Atkinson"
    var id: Self { self }
    var label: String { self == .sourceSerif ? "Source Serif" : rawValue }
    /// CSS family name the font is declared under.
    var cssFamily: String {
        switch self { case .literata: "Literata"; case .sourceSerif: "Source Serif 4"; case .atkinson: "Atkinson Hyperlegible" }
    }
}

enum LineSpacing: String, Codable, CaseIterable, Identifiable, Sendable {
    case tight = "Tight", normal = "Normal", loose = "Loose"
    var id: Self { self }
    var value: Double { switch self { case .tight: 1.35; case .normal: 1.55; case .loose: 1.8 } }
}

enum PageMargins: String, Codable, CaseIterable, Identifiable, Sendable {
    case narrow = "Narrow", normal = "Normal", wide = "Wide"
    var id: Self { self }
    var label: String { switch self { case .narrow: "S"; case .normal: "M"; case .wide: "L" } }
    /// Multiplier on ReadiumCSS's page gutter (same as Android).
    var readiumFactor: Double { switch self { case .narrow: 0.75; case .normal: 1.5; case .wide: 2.5 } }
}

/// Reading-page settings, global (not per book). Same fields as Android minus brightness, plus
/// two-page spread (off by default: the reader window is phone-shaped).
struct ReaderPrefs: Codable, Equatable, Sendable {
    var font: ReaderFont = .literata
    var fontScale: Double = ReaderPrefs.defaultFontScale
    var lineSpacing: LineSpacing = .normal
    var margins: PageMargins = .normal
    var justify: Bool = true
    var theme: PageTheme = .sepia
    var twoPages: Bool = false

    static let defaultFontScale = 1.1
    static let minFontScale = 0.75
    static let maxFontScale = 2.5
    static func clampScale(_ v: Double) -> Double { min(max(v, minFontScale), maxFontScale) }

    /// Clamped and snapped to the 0.05 grid, so buttons, keys and the slider land on the same values.
    static func snapScale(_ v: Double) -> Double { (clampScale((v / 0.05).rounded() * 0.05) * 100).rounded() / 100 }
    static func sizePercentLabel(_ v: Double) -> String { "\(Int((v / defaultFontScale * 100).rounded()))%" }

    init() {}
    init(from decoder: Decoder) throws {
        // Tolerant: a field added later falls back to its default.
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let d = ReaderPrefs()
        font = (try? c.decode(ReaderFont.self, forKey: .font)) ?? d.font
        fontScale = (try? c.decode(Double.self, forKey: .fontScale)) ?? d.fontScale
        lineSpacing = (try? c.decode(LineSpacing.self, forKey: .lineSpacing)) ?? d.lineSpacing
        margins = (try? c.decode(PageMargins.self, forKey: .margins)) ?? d.margins
        justify = (try? c.decode(Bool.self, forKey: .justify)) ?? d.justify
        theme = (try? c.decode(PageTheme.self, forKey: .theme)) ?? d.theme
        twoPages = (try? c.decode(Bool.self, forKey: .twoPages)) ?? d.twoPages
    }
}

/// Single source of truth for the Aa popover, pinch, ⌘+/− and every open reader window.
@MainActor @Observable
final class ReaderPrefsStore {
    static let shared = ReaderPrefsStore()
    private static let key = "readerPrefs"

    private(set) var prefs: ReaderPrefs

    private init() {
        prefs = UserDefaults.standard.data(forKey: Self.key).flatMap { try? JSONDecoder().decode(ReaderPrefs.self, from: $0) } ?? ReaderPrefs()
    }

    func update(_ change: (inout ReaderPrefs) -> Void) {
        var next = prefs
        change(&next)
        next.fontScale = ReaderPrefs.snapScale(next.fontScale)
        guard next != prefs else { return }
        prefs = next
        if let data = try? JSONEncoder().encode(next) { UserDefaults.standard.set(data, forKey: Self.key) }
    }
}
