import UIKit

// Port of Android reader/ReaderEngine.kt. Screens and view models use only this; Readium stays
// behind it (Reader/Readium/ is the only code that imports Readium).

enum SelectionAction: Sendable { case highlight }

struct HighlightMark: Hashable, Sendable {
    var id: Int64
    var anchor: TextAnchor
    var color: Int32
}

/// Events the engine reports to its owner (the reader view model). All on the main actor.
@MainActor
protocol ReaderEngineDelegate: AnyObject {
    /// Every new position. `position` is the Readium position (~1,024 chars); `jump` = not a page turn.
    func engine(didMoveTo location: BookLocation, position: Int?, jump: Bool)
    /// A click in the middle of the page (toggles the chrome).
    func engineDidTapCentre()
    func engine(didRequest action: SelectionAction, anchor: TextAnchor)
    func engine(didTapHighlight id: Int64)
    /// Trackpad pinch: cumulative scale since it began; `ended` once on release.
    func engine(didPinch scale: Double, ended: Bool)
    /// The pointer moved over the page (reveals the chrome).
    func engineDidHover()
}

@MainActor
protocol ReaderEngine: AnyObject {
    var delegate: ReaderEngineDelegate? { get set }
    /// Hosts the rendered page; place it once, full-bleed.
    var viewController: UIViewController { get }
    var tableOfContents: [TocItem] { get }
    /// Positions (≈ paperback pages) in the current chapter after the current one; nil until known.
    var positionsLeftInChapter: Int? { get }
    /// Share of the current chapter one position covers, for "is this bookmark on the page".
    var positionSpan: Double { get }
    var hasSelection: Bool { get }

    /// Opens the book at `at`, or at the first content page. False if it can't be opened.
    func open(fileURL: URL, at: BookLocation?, prefs: ReaderPrefs) async -> Bool
    func goTo(_ location: BookLocation)
    func goTo(_ anchor: TextAnchor)
    func goToProgression(_ total: Double)
    func next()
    func prev()
    func applyPrefs(_ prefs: ReaderPrefs)
    func setHighlights(_ marks: [HighlightMark])
    /// Highlights the current selection (⌘⇧H); false if nothing is selected.
    func highlightSelection() -> Bool
    func clearSelection()
    /// Searches the whole book; `onUpdate` gets the growing hit list, then `done`.
    func search(_ query: String, onUpdate: @escaping @MainActor ([SearchHit], _ done: Bool) -> Void) -> Task<Void, Never>
    func close()
}
