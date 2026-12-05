package app.pageos.ui.reader

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.pageos.data.BookRepository
import app.pageos.data.ReadingSessionTracker
import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingSessionDao
import app.pageos.di.ApplicationScope
import app.pageos.reader.BookLocation
import app.pageos.reader.ReaderEngine
import app.pageos.reader.ReaderPrefs
import app.pageos.reader.TapZone
import app.pageos.ui.ReaderRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

enum class ReaderPhase { Loading, Ready, Failed }

data class ReaderUiState(
    val phase: ReaderPhase = ReaderPhase.Loading,
    val title: String = "",
    val author: String? = null,
    val location: BookLocation? = null,
    val prefs: ReaderPrefs = ReaderPrefs(),
    val overlay: Boolean = false,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    factory: ReaderEngine.Factory,
    private val books: BookRepository,
    private val sessions: ReadingSessionDao,
    // Position and session writes run here so leaving the reader (or onCleared) can't cancel them.
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val bookId = savedState.toRoute<ReaderRoute>().bookId
    val engine: ReaderEngine = factory.create()

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val tracker = ReadingSessionTracker(bookId)
    private var book: BookEntity? = null
    private var progress = 0.0
    private val saveLock = Mutex()
    @Volatile private var latest: BookLocation? = null
    private var saved: BookLocation? = null

    init {
        viewModelScope.launch { open() }
    }

    private suspend fun open() {
        val b = books.get(bookId)?.let { books.markOpened(it, now()) }
        if (b == null) {
            _state.update { it.copy(phase = ReaderPhase.Failed) }
            return
        }
        _state.update { it.copy(title = b.title, author = b.author) }
        val at = BookLocation.fromJson(b.lastLocator)
        if (!engine.open(b.filePath, at)) {
            _state.update { it.copy(phase = ReaderPhase.Failed) }
            return
        }
        book = b
        progress = b.progress
        saved = at
        engine.applyPrefs(_state.value.prefs)
        _state.update { it.copy(phase = ReaderPhase.Ready) }

        viewModelScope.launch { engine.taps.collect(::onTap) }
        viewModelScope.launch {
            engine.location.filterNotNull()
                .onEach { loc ->
                    latest = loc
                    tracker.onLocation(loc)
                    _state.update { it.copy(location = loc) }
                }
                .debounce(500)
                .collect { flush() }
        }
    }

    private fun onTap(zone: TapZone) = when (zone) {
        TapZone.Left -> engine.prev()
        TapZone.Right -> engine.next()
        TapZone.Centre -> toggleOverlay()
    }

    fun toggleOverlay() = _state.update { it.copy(overlay = !it.overlay) }
    fun hideOverlay() = _state.update { it.copy(overlay = false) }

    fun onResume() = tracker.start(now())

    fun onPause() {
        flush()
        tracker.end(now())?.let { appScope.launch { sessions.insert(it) } }
    }

    /** Writes the newest position now (no-op if it's already saved). */
    fun flush() {
        val b = book ?: return
        appScope.launch {
            saveLock.withLock {
                // Read the newest position under the lock so writes can't land out of order.
                val loc = latest ?: return@withLock
                if (loc == saved) return@withLock
                loc.totalProgression?.let { progress = it }
                books.savePosition(b, loc, progress, now())
                saved = loc
            }
        }
    }

    override fun onCleared() {
        onPause()
        engine.close()
    }

    private fun now() = System.currentTimeMillis()
}
