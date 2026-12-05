package app.pageos.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.pageos.ui.theme.PageTheme
import kotlinx.coroutines.flow.Flow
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

enum class TapZone { Left, Centre, Right }

/** Reading-page settings. Phase 4 adds font, size, spacing, margins; keep defaults Kindle-like. */
data class ReaderPrefs(
    val theme: PageTheme = PageTheme.Sepia,
)

/**
 * Everything the reader screen needs from a rendering engine. Screens and ViewModels use only this;
 * Readium stays behind it so it can be swapped out (spec: "Control and no lock-in").
 * One instance per opened book; created by [ReaderEngine.Factory], owned by the reader ViewModel.
 */
interface ReaderEngine {
    /** Current position; updates on every page turn. Null until the first page is shown. */
    val location: StateFlow<BookLocation?>

    /** Taps on the page, already classified into thirds. Swipes turn pages inside the engine. */
    val taps: Flow<TapZone>

    /** Opens the book file, starting at [at] or at the first content page. Returns false if it can't be opened. */
    suspend fun open(filePath: String, at: BookLocation?): Boolean

    /** Hosts the rendered page. Place it once, full-bleed; survives configuration changes. */
    @Composable
    fun View(modifier: Modifier)

    fun goTo(location: BookLocation)
    fun next()
    fun prev()
    fun applyPrefs(prefs: ReaderPrefs)

    /** Releases the book. Called from ViewModel.onCleared. */
    fun close()

    fun interface Factory {
        fun create(): ReaderEngine
    }
}
