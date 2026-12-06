package app.pageos.ui.reader

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.pageos.data.BookRepository
import app.pageos.data.FALLBACK_MINUTES_PER_PAGE
import app.pageos.data.ReadingSessionTracker
import app.pageos.data.db.BookEntity
import app.pageos.data.db.BookmarkDao
import app.pageos.data.db.BookmarkEntity
import app.pageos.data.db.HighlightDao
import app.pageos.data.db.HighlightEntity
import app.pageos.data.db.ReadingSessionDao
import app.pageos.data.minutesLeftInChapter
import app.pageos.data.minutesPerPage
import app.pageos.data.prefs.ReaderPrefsRepository
import app.pageos.di.ApplicationScope
import app.pageos.reader.BookLocation
import app.pageos.reader.PageInfo
import app.pageos.reader.PinchEvent
import app.pageos.reader.ReaderEngine
import app.pageos.reader.ReaderPrefs
import app.pageos.reader.SelectionAction
import app.pageos.reader.SelectionRequest
import app.pageos.reader.TextAnchor
import app.pageos.reader.TapZone
import app.pageos.reader.TocItem
import app.pageos.ui.ReaderRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

enum class ReaderPhase { Loading, Ready, Failed }

/** What sits over the page: nothing, the tap overlay, the Contents sheet or the Aa sheet. */
enum class Panel { None, Overlay, Contents, Aa, Search }
enum class ContentsTab { Chapters, Bookmarks, Highlights }

data class ReaderUiState(
    val phase: ReaderPhase = ReaderPhase.Loading,
    val title: String = "",
    val author: String? = null,
    val location: BookLocation? = null,
    val page: PageInfo? = null,
    val toc: List<TocItem> = emptyList(),
    val prefs: ReaderPrefs = ReaderPrefs(),
    val panel: Panel = Panel.None,
    val contentsTab: ContentsTab = ContentsTab.Chapters,
    val minutesPerPage: Double = FALLBACK_MINUTES_PER_PAGE,
    /** "Text 120%" pill while pinching; null when hidden. */
    val pinchPercent: Int? = null,
    /** Highlight whose sheet (colour, note, copy, delete) is open; it can sit over the page or Contents. */
    val highlightSheet: Long? = null,
    /** Word being looked up in the Define sheet. */
    val define: String? = null,
) {
    val minutesLeftInChapter: Double? get() = page?.let { minutesLeftInChapter(it, minutesPerPage) }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    factory: ReaderEngine.Factory,
    private val books: BookRepository,
    private val sessions: ReadingSessionDao,
    private val bookmarkDao: BookmarkDao,
    private val highlightDao: HighlightDao,
    private val prefsRepo: ReaderPrefsRepository,
    // Position, session and prefs writes run here so leaving the reader (or onCleared) can't cancel them.
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val bookId = savedState.toRoute<ReaderRoute>().bookId
    val engine: ReaderEngine = factory.create()

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    val bookmarks: StateFlow<List<BookmarkEntity>> =
        bookmarkDao.observeFor(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val highlights: StateFlow<List<HighlightEntity>> =
        highlightDao.observeFor(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val tracker = ReadingSessionTracker(bookId)
    private var book: BookEntity? = null
    private var progress = 0.0
    private val saveLock = Mutex()
    @Volatile private var latest: BookLocation? = null
    private var saved: BookLocation? = null

    private var pinchStart: Double? = null
    private var pinchPillJob: Job? = null

    init {
        viewModelScope.launch { open() }
    }

    private suspend fun open() {
        val b = books.get(bookId)?.let { books.markOpened(it, now()) }
        if (b == null) {
            _state.update { it.copy(phase = ReaderPhase.Failed) }
            return
        }
        val prefs = prefsRepo.prefs.first()
        val speed = minutesPerPage(sessions.recentFor(bookId), sessions.recent())
        _state.update { it.copy(title = b.title, author = b.author, prefs = prefs, minutesPerPage = speed) }
        val at = BookLocation.fromJson(b.lastLocator)
        if (!engine.open(b.filePath, at)) {
            _state.update { it.copy(phase = ReaderPhase.Failed) }
            return
        }
        book = b
        progress = b.progress
        saved = at
        var applied = prefs
        engine.applyPrefs(prefs)
        _state.update { it.copy(phase = ReaderPhase.Ready) }

        viewModelScope.launch {
            // Re-pagination is costly: only re-apply when something actually changed.
            prefsRepo.prefs.collect { p ->
                _state.update { it.copy(prefs = p) }
                if (p != applied) { applied = p; engine.applyPrefs(p) }
            }
        }
        viewModelScope.launch { engine.taps.collect(::onTap) }
        viewModelScope.launch { engine.pinch.collect(::onPinch) }
        viewModelScope.launch { engine.selectionRequests.collect(::onSelection) }
        viewModelScope.launch { engine.highlightTaps.collect { id -> _state.update { it.copy(highlightSheet = id) } } }
        viewModelScope.launch { highlights.collect { engine.setHighlights(it.toMarks()) } }
        viewModelScope.launch { engine.page.collect { p -> _state.update { it.copy(page = p) } } }
        viewModelScope.launch { engine.tableOfContents.collect { t -> _state.update { it.copy(toc = t) } } }
        viewModelScope.launch {
            engine.location.filterNotNull()
                .onEach { loc ->
                    latest = loc
                    tracker.onLocation(loc, engine.position.value)
                    _state.update { it.copy(location = loc) }
                }
                .debounce(500)
                .collect { flush() }
        }
    }

    private fun onTap(zone: TapZone) = when (zone) {
        TapZone.Left -> engine.prev()
        TapZone.Right -> engine.next()
        TapZone.Centre -> _state.update { it.copy(panel = if (it.panel == Panel.None) Panel.Overlay else Panel.None) }
    }

    /** The pill follows the fingers; the font is applied once, on release, to avoid re-paginating mid-gesture. */
    private fun onPinch(e: PinchEvent) {
        val start = pinchStart ?: _state.value.prefs.fontScale.also { pinchStart = it }
        val target = ReaderPrefs.clampScale(start * e.scale)
        pinchPillJob?.cancel()
        _state.update { it.copy(pinchPercent = textPercent(target)) }
        if (e.ended) {
            pinchStart = null
            appScope.launch { prefsRepo.update { it.copy(fontScale = target) } }
            pinchPillJob = viewModelScope.launch {
                delay(700)
                _state.update { it.copy(pinchPercent = null) }
            }
        }
    }

    private fun onSelection(r: SelectionRequest) = when (r.action) {
        SelectionAction.Highlight -> {
            val a = r.anchor
            appScope.launch {
                highlightDao.insert(
                    HighlightEntity(bookId = bookId, locator = a.toJson(), text = a.highlight, color = DefaultHighlightColor, createdAt = now()),
                )
            }
            engine.clearSelection()
        }
        // The selection stays visible behind the Define sheet; cleared when it closes.
        SelectionAction.Define -> _state.update { it.copy(define = r.anchor.highlight.trim()) }
    }

    fun closeDefine() {
        _state.update { it.copy(define = null) }
        engine.clearSelection()
    }

    fun openHighlight(id: Long) = _state.update { it.copy(highlightSheet = id) }
    fun closeHighlight() = _state.update { it.copy(highlightSheet = null) }

    fun setHighlightColor(h: HighlightEntity, color: Int) {
        appScope.launch { highlightDao.update(h.copy(color = color)) }
    }

    fun setHighlightNote(h: HighlightEntity, note: String) {
        appScope.launch { highlightDao.update(h.copy(note = note.trim().ifEmpty { null })) }
    }

    fun deleteHighlight(h: HighlightEntity) {
        closeHighlight()
        appScope.launch { highlightDao.delete(h) }
    }

    fun showPanel(panel: Panel, tab: ContentsTab = ContentsTab.Chapters) =
        _state.update { it.copy(panel = panel, contentsTab = tab) }
    fun closePanel() = _state.update { it.copy(panel = Panel.None) }
    fun selectTab(tab: ContentsTab) = _state.update { it.copy(contentsTab = tab) }

    fun goTo(location: BookLocation) {
        engine.goTo(location)
        closePanel()
    }

    fun goTo(anchor: TextAnchor) {
        engine.goTo(anchor)
        closePanel()
    }

    fun scrubTo(totalProgression: Double) = engine.goToProgression(totalProgression.coerceIn(0.0, 1.0))

    /** Removes every bookmark on the visible page, or adds one at the current position. */
    fun toggleBookmark() {
        val loc = latest ?: return
        val onPage = bookmarksOnPage(bookmarks.value, loc, _state.value.page)
        appScope.launch {
            if (onPage.isEmpty()) {
                bookmarkDao.insert(BookmarkEntity(bookId = bookId, locator = loc.toJson(), chapterTitle = loc.chapterTitle, createdAt = now()))
            } else {
                onPage.forEach { bookmarkDao.delete(it) }
            }
        }
    }

    fun deleteBookmark(mark: BookmarkEntity) {
        appScope.launch { bookmarkDao.delete(mark) }
    }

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
