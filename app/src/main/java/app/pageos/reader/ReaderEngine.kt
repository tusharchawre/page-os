package app.pageos.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.pageos.ui.theme.PageTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Engine-neutral reading position, stored as JSON in `books.lastLocator`.
 * Any engine must be able to find the spot from href + progression (+ snippet as a tiebreak).
 */
@Serializable
data class BookLocation(
    /** Chapter resource inside the EPUB, e.g. "OEBPS/ch02.xhtml". */
    val href: String,
    /** 0..1 within the chapter. */
    val progression: Double,
    /** 0..1 within the whole book, when the engine knows it. */
    val totalProgression: Double? = null,
    val chapterTitle: String? = null,
    /** A few words at the position, to re-find it if the chapter's layout changes. */
    val textSnippet: String? = null,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun fromJson(s: String?): BookLocation? =
            s?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

private val NO_POSITION: StateFlow<Int?> = MutableStateFlow(null)

enum class TapZone { Left, Centre, Right }

/** Bundled reading fonts; files live in `assets/fonts/` (all SIL OFL). */
enum class ReaderFont(val label: String, val regularAsset: String) {
    Literata("Literata", "fonts/literata.ttf"),
    SourceSerif("Source Serif", "fonts/source-serif-4.ttf"),
    Atkinson("Atkinson", "fonts/atkinson-hyperlegible-regular.ttf"),
}

/** Values from the design canvas's Display sheet. */
enum class LineSpacing(val value: Double) { Tight(1.35), Normal(1.55), Loose(1.8) }
enum class PageMargins { Narrow, Normal, Wide }

/** Reading-page settings, global (not per book), persisted by `data/prefs/ReaderPrefsRepository`. */
data class ReaderPrefs(
    val font: ReaderFont = ReaderFont.Literata,
    /** Text scale; 1.0 = engine default. Pinch-to-zoom and the Aa sheet both change this. */
    val fontScale: Double = DEFAULT_FONT_SCALE,
    val lineSpacing: LineSpacing = LineSpacing.Normal,
    val margins: PageMargins = PageMargins.Normal,
    val justify: Boolean = true,
    val theme: PageTheme = PageTheme.Sepia,
    /** 0..1 window brightness; null follows the system. */
    val brightness: Float? = null,
) {
    companion object {
        const val DEFAULT_FONT_SCALE = 1.1
        const val MIN_FONT_SCALE = 0.75
        const val MAX_FONT_SCALE = 2.5
        fun clampScale(v: Double) = v.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
    }
}

/** One table-of-contents entry, flattened; [depth] 0 = top level. */
data class TocItem(
    val title: String,
    val location: BookLocation,
    val depth: Int,
    /** 0..1 position in the book where the entry starts, when known (scrubber ticks, current-chapter marking). */
    val totalProgression: Double?,
)

/** Page within the current chapter, as paginated right now (changes with font size). [index] is 0-based. */
data class PageInfo(val index: Int, val count: Int)

/**
 * A pinch on the page. [scale] is cumulative since the gesture began (1.0 = unchanged);
 * [ended] is true once, on the final event. The engine never changes the font itself.
 */
data class PinchEvent(val scale: Float, val ended: Boolean)

/**
 * A span of text: where it is plus the quoted words (and a little context), so any engine can re-find it.
 * Stored as JSON in `highlights.locator`.
 */
@Serializable
data class TextAnchor(
    val location: BookLocation,
    val highlight: String,
    val before: String? = null,
    val after: String? = null,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun fromJson(s: String?): TextAnchor? =
            s?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/** Items in the text-selection menu the engine shows after a long-press. Copy is handled by the engine itself. */
enum class SelectionAction { Highlight, Define }

/** The reader picked [action] for the selected text. The selection stays until [ReaderEngine.clearSelection]. */
data class SelectionRequest(val action: SelectionAction, val anchor: TextAnchor)

/** A highlight to draw on the page; [id] is the `highlights` row id, [color] is ARGB. */
data class HighlightMark(val id: Long, val anchor: TextAnchor, val color: Int)

data class SearchHit(val anchor: TextAnchor, val chapterTitle: String?, val totalProgression: Double?)

/**
 * Everything the reader screen needs from a rendering engine. Screens and ViewModels use only this;
 * Readium stays behind it so it can be swapped out (spec: "Control and no lock-in").
 * One instance per opened book; created by [ReaderEngine.Factory], owned by the reader ViewModel.
 */
interface ReaderEngine {
    /** Current position; updates on every page turn. Null until the first page is shown. */
    val location: StateFlow<BookLocation?>

    /**
     * Index of the current page among the book's fixed positions (Readium: ~1,024 characters
     * each), set before [location] changes. Null when the engine has none.
     */
    val position: StateFlow<Int?> get() = NO_POSITION

    /** Taps on the page, already classified into thirds. Swipes turn pages inside the engine. */
    val taps: Flow<TapZone>

    /** Opens the book file, starting at [at] or at the first content page. Returns false if it can't be opened. */
    suspend fun open(filePath: String, at: BookLocation?): Boolean

    /** Hosts the rendered page. Place it once, full-bleed; survives configuration changes. */
    @Composable
    fun View(modifier: Modifier)

    /** Table of contents, flattened in reading order. Empty until open() succeeds. */
    val tableOfContents: StateFlow<List<TocItem>> get() = EMPTY_TOC

    /** Current page within the chapter; null until known. */
    val page: StateFlow<PageInfo?> get() = NO_PAGE

    /** Pinch gestures on the page (for text size). Taps and swipes are unaffected. */
    val pinch: Flow<PinchEvent> get() = emptyFlow()

    fun goTo(location: BookLocation)

    /** Jump to a text span (highlight, search hit) and bring it on screen. */
    fun goTo(anchor: TextAnchor) = goTo(anchor.location)

    /** Long-press selection menu choices (Highlight, Define). */
    val selectionRequests: Flow<SelectionRequest> get() = emptyFlow()

    fun clearSelection() {}

    /** True while text is selected on the page (Back should clear it rather than leave the reader). */
    val hasSelection: StateFlow<Boolean> get() = NO_SELECTION

    /** Replaces every highlight drawn on the page. Call again whenever the list changes. */
    fun setHighlights(marks: List<HighlightMark>) {}

    /** Taps on a drawn highlight, by [HighlightMark.id]. */
    val highlightTaps: Flow<Long> get() = emptyFlow()

    /**
     * Searches the whole book. Emits the growing list of hits as chapters are searched, then completes.
     * Collecting a new search cancels the previous one.
     */
    fun search(query: String): Flow<List<SearchHit>> = emptyFlow()

    /** Jump to a 0..1 position in the whole book (scrubber). */
    fun goToProgression(totalProgression: Double) {}
    fun next()
    fun prev()
    fun applyPrefs(prefs: ReaderPrefs)

    /** Releases the book. Called from ViewModel.onCleared. */
    fun close()

    private companion object {
        val EMPTY_TOC: StateFlow<List<TocItem>> = MutableStateFlow(emptyList())
        val NO_PAGE: StateFlow<PageInfo?> = MutableStateFlow(null)
        val NO_SELECTION: StateFlow<Boolean> = MutableStateFlow(false)
    }

    fun interface Factory {
        fun create(): ReaderEngine
    }
}
