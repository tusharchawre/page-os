import SwiftUI
import UIKit

// Copy of Android ui/theme/Tokens.kt (which mirrors the design canvas). Change both together.

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}

extension UIColor {
    convenience init(hex: UInt32) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
    }
}

/// App chrome colours; follow the system appearance.
struct Chrome {
    let bg, fg, muted, track, surface, selected, line: Color

    static let dark = Chrome(bg: Color(hex: 0x0A0A0A), fg: Color(hex: 0xEDEDED), muted: Color(hex: 0x8A8A8A),
                             track: Color(hex: 0x262626), surface: Color(hex: 0x161616), selected: Color(hex: 0x2E2E2E), line: Color(hex: 0x333333))
    static let light = Chrome(bg: Color(hex: 0xFFFFFF), fg: Color(hex: 0x0A0A0A), muted: Color(hex: 0x6E6E6E),
                              track: Color(hex: 0xE8E8E8), surface: Color(hex: 0xF2F2F2), selected: Color(hex: 0xE0E0E0), line: Color(hex: 0xD6D6D6))
    static func of(_ scheme: ColorScheme) -> Chrome { scheme == .dark ? dark : light }
}

/// Reading-page themes, chosen in Aa. Independent of system appearance.
enum PageTheme: String, Codable, CaseIterable, Identifiable, Sendable {
    case white = "White", sepia = "Sepia", dark = "Dark", black = "Black"
    var id: Self { self }
    var bgHex: UInt32 { switch self { case .white: 0xFFFFFF; case .sepia: 0xF4ECD8; case .dark: 0x0A0A0A; case .black: 0x000000 } }
    var fgHex: UInt32 { switch self { case .white: 0x1A1A1A; case .sepia: 0x3B2E22; case .dark: 0xD9D6CF; case .black: 0xB8B8B8 } }
    var quietHex: UInt32 { switch self { case .white: 0x6B6B6B; case .sepia: 0x7A6650; case .dark: 0x8A8A8A; case .black: 0x7C7C7C } }
    var bg: Color { Color(hex: bgHex) }
    var fg: Color { Color(hex: fgHex) }
    var quiet: Color { Color(hex: quietHex) }
    var isDark: Bool { self == .dark || self == .black }
    /// Text selection (opaque pre-mixed, as on Android: Readium's CSS colours are #RRGGBB only).
    var selection: (bg: String, fg: String) {
        switch self {
        case .white: ("#D6D6D6", "#1A1A1A")
        case .sepia: ("#CFC6B4", "#3B2E22")
        case .dark: ("#404040", "#FFFFFF")
        case .black: ("#333333", "#FFFFFF")
        }
    }
}

/// Fallback cover colours for books without an embedded cover.
let coverPalette: [UInt32] = [0x2C3E36, 0x2B3547, 0x6B5A3E, 0x4A2A2A, 0x3A3A3A, 0x284040, 0x3E2E44]
let coverInk = Color(hex: 0xE9E6DF)

/// Highlight colours: muted yellow, green, blue, pink (opaque ARGB, as on Android).
let highlightColors: [Int32] = [0xFFF2C94C, 0xFF6FCF97, 0xFF56CCF2, 0xFFF28CB1].map { Int32(bitPattern: $0) }
func highlightSwatch(_ argb: Int32) -> Color { Color(hex: UInt32(bitPattern: argb) & 0xFFFFFF) }

/// Geist (variable) for chrome. Its default instance is Thin, so the weight is set on the wght axis.
enum Geist {
    static func ui(_ size: CGFloat, _ weight: Double = 400) -> UIFont {
        let wght = 0x7767_6874 // 'wght'
        let desc = UIFontDescriptor(fontAttributes: [
            .family: "Geist",
            UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String): [wght: weight],
        ])
        return UIFont(descriptor: desc, size: size)
    }
}

extension Font {
    static func geist(_ size: CGFloat, _ weight: Double = 400) -> Font { Font(Geist.ui(size, weight)) }
}
