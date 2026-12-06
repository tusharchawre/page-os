import SwiftUI
import UIKit

/// Sizes and titles the window it sits in. Library and reader are phone-shaped: 9:16 (18:16 with two
/// pages), opening at 450×800 pt and keeping its ratio on resize. Catalyst has no aspect-ratio
/// API, so the NSWindow is reached through the Objective-C runtime and matched by its title.
struct WindowShaper: UIViewRepresentable {
    enum Kind: Equatable { case library, reader(twoPages: Bool) }
    let kind: Kind
    let title: String
    var onScene: ((UIWindowScene) -> Void)?

    func makeUIView(context: Context) -> ShaperView { ShaperView() }

    func updateUIView(_ view: ShaperView, context: Context) {
        view.kind = kind
        view.title = title
        view.onScene = onScene
        view.apply()
    }

    final class ShaperView: UIView {
        var kind: Kind = .library
        var title = ""
        var onScene: ((UIWindowScene) -> Void)?
        private var appliedKind: Kind?
        private var appliedTitle: String?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            apply()
        }

        func apply() {
            guard let scene = window?.windowScene else { return }
            // A reader is shaped once its book title is known (the aspect lock finds the NSWindow by title).
            if case .reader = kind, title.isEmpty { return }
            onScene?(scene)
            if appliedTitle != title { scene.title = title; appliedTitle = title }
            guard appliedKind != kind else { return }
            let first = appliedKind == nil
            appliedKind = kind
            switch kind {
            case .library:
                // The phone's Library: same shape as a reader, no title bar.
                if let titlebar = scene.titlebar { titlebar.titleVisibility = .hidden; titlebar.toolbar = nil }
                if first { force(scene, CGSize(width: 450, height: 800), min: CGSize(width: 315, height: 560), max: CGSize(width: 900, height: 1600)) }
                lockAspect(CGSize(width: 9, height: 16))
            case let .reader(two):
                if let titlebar = scene.titlebar { titlebar.titleVisibility = .hidden; titlebar.toolbar = nil }
                let size = two ? CGSize(width: 900, height: 800) : CGSize(width: 450, height: 800)
                let minSize = two ? CGSize(width: 630, height: 560) : CGSize(width: 315, height: 560)
                force(scene, size, min: minSize, max: CGSize(width: size.width * 2, height: 1600))
                lockAspect(two ? CGSize(width: 18, height: 16) : CGSize(width: 9, height: 16))
            }
        }

        /// Pins the window to `size` for a moment, then lets it resize between min and max.
        private func force(_ scene: UIWindowScene, _ size: CGSize, min: CGSize, max: CGSize) {
            scene.sizeRestrictions?.minimumSize = size
            scene.sizeRestrictions?.maximumSize = size
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                scene.sizeRestrictions?.minimumSize = min
                scene.sizeRestrictions?.maximumSize = max
            }
        }

        private func lockAspect(_ ratio: CGSize) {
            let title = self.title
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
                guard let app = (NSClassFromString("NSApplication") as? NSObject.Type)?.value(forKey: "sharedApplication") as? NSObject,
                      let windows = app.value(forKey: "windows") as? [NSObject] else { return }
                for w in windows where (w.value(forKey: "title") as? String) == title {
                    w.setValue(NSValue(cgSize: ratio), forKey: "contentAspectRatio")
                }
            }
        }
    }
}
