package app.pageos.reader.readium

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.compose.AndroidFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import app.pageos.reader.BookLocation
import app.pageos.reader.PageInfo
import app.pageos.reader.PinchEvent
import app.pageos.reader.ReaderEngine
import app.pageos.reader.ReaderPrefs
import app.pageos.reader.TapZone
import app.pageos.reader.TocItem
import app.pageos.reader.HighlightMark
import app.pageos.reader.SearchHit
import app.pageos.reader.SelectionRequest
import app.pageos.reader.TextAnchor
import androidx.lifecycle.withCreated
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.shared.publication.services.search.StringSearchService
import org.readium.r2.shared.publication.services.search.search
import org.readium.r2.shared.publication.services.search.searchServiceFactory
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.positionsByReadingOrder
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.streamer.PublicationOpener
import java.io.File
import java.lang.ref.WeakReference

/**
 * [ReaderEngine] on Readium's [EpubNavigatorFragment]. Must be used from the main thread
 * (except [open], which does its I/O on [Dispatchers.IO]).
 */
class ReadiumReaderEngine(
    private val assetRetriever: AssetRetriever,
    private val publicationOpener: PublicationOpener,
) : ReaderEngine {
    private val _location = MutableStateFlow<BookLocation?>(null)
    override val location: StateFlow<BookLocation?> = _location.asStateFlow()
    private val _position = MutableStateFlow<Int?>(null)
    override val position: StateFlow<Int?> = _position.asStateFlow()

    private val _taps = MutableSharedFlow<TapZone>(extraBufferCapacity = 8)
    override val taps: Flow<TapZone> = _taps.asSharedFlow()

    private val publication = MutableStateFlow<Publication?>(null)
    private var navigatorFactory: EpubNavigatorFactory? = null
    private val prefs = MutableStateFlow(ReaderPrefs())
    private var closed = false
    private var titlesByHref: Map<String, String> = emptyMap()
    /** Every position in the book, in order, with its start as a 0..1 total progression. */
    private var positions: List<Locator> = emptyList()
    private var positionTotals: List<Double> = emptyList()
    private var resourceSpans: Map<String, ClosedFloatingPointRange<Double>> = emptyMap()

    private val _toc = MutableStateFlow<List<TocItem>>(emptyList())
    override val tableOfContents: StateFlow<List<TocItem>> = _toc.asStateFlow()

    private val _page = MutableStateFlow<PageInfo?>(null)
    override val page: StateFlow<PageInfo?> = _page.asStateFlow()

    // Dropping old in-progress scales is fine; the newest (and the final ended=true) always gets through.
    private val _pinch = MutableSharedFlow<PinchEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val pinch: Flow<PinchEvent> = _pinch.asSharedFlow()

    private val _selectionRequests = MutableSharedFlow<SelectionRequest>(extraBufferCapacity = 4)
    override val selectionRequests: Flow<SelectionRequest> = _selectionRequests.asSharedFlow()

    private val _highlightTaps = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    override val highlightTaps: Flow<Long> = _highlightTaps.asSharedFlow()

    private var highlights: List<HighlightMark> = emptyList()

    private val _hasSelection = MutableStateFlow(false)
    override val hasSelection: StateFlow<Boolean> = _hasSelection.asStateFlow()

    /** Where the next navigator starts: the open/goTo target, then the last page shown. */
    private var resumeLocator: Locator? = null

    /** The live navigator, if one is on screen. */
    internal var navigator: EpubNavigatorFragment? = null
        private set

    internal var host: WeakReference<ReadiumHostFragment>? = null

    internal val pageArgb: Int get() = prefs.value.theme.bg.toArgb()

    override suspend fun open(filePath: String, at: BookLocation?): Boolean {
        val opened = withContext(Dispatchers.IO) {
            val asset = assetRetriever.retrieve(File(filePath)).getOrNull() ?: return@withContext null
            val pub = publicationOpener.open(asset, allowUserInteraction = false, onCreatePublication = {
                // The EPUB parser doesn't install a search service; add Readium's default one.
                servicesBuilder.searchServiceFactory = StringSearchService.createDefaultFactory()
            }).getOrNull()
                ?: run { asset.close(); return@withContext null }
            // Computed once and cached; the navigator reads it when it's created on the main thread.
            val byResource = pub.positionsByReadingOrder()
            val titles = chapterTitles(
                readingOrder = pub.readingOrder.map { it.hrefString() },
                toc = pub.tableOfContents.flatten().map { it.hrefString() to it.title },
            )
            val start = at?.toLocator(pub) ?: firstContentLocator(pub)
            Opened(pub, titles, start, byResource.flatten(), tocItems(pub, byResource), resourceSpans(pub, byResource))
        } ?: return false
        val pub = opened.publication
        return withContext(Dispatchers.Main.immediate) {
            if (closed) {
                pub.close()
                return@withContext false
            }
            publication.value?.close()
            navigatorFactory = EpubNavigatorFactory(pub)
            titlesByHref = opened.chapterTitles
            positions = opened.positions
            positionTotals = opened.positions.map { it.locations.totalProgression ?: 0.0 }
            resourceSpans = opened.resourceSpans
            _toc.value = opened.toc
            resumeLocator = opened.start
            publication.value = pub
            true
        }
    }

    @Composable
    override fun View(modifier: Modifier) {
        val pub by publication.collectAsState()
        val theme = prefs.collectAsState().value.theme
        Box(modifier.background(theme.bg)) {
            if (pub != null) {
                AndroidFragment<ReadiumHostFragment>(Modifier.fillMaxSize()) { it.attach(this@ReadiumReaderEngine) }
            }
        }
    }

    /** A fresh navigator at [resumeLocator] (null = Readium's start, the first reading-order item). */
    internal fun createNavigator(): EpubNavigatorFragment? {
        val factory = navigatorFactory ?: return null
        val nav = factory.createFragmentFactory(
            initialLocator = resumeLocator,
            initialPreferences = prefs.value.toEpubPreferences(),
            paginationListener = object : EpubNavigatorFragment.PaginationListener {
                override fun onPageChanged(pageIndex: Int, totalPages: Int, locator: Locator) {
                    _page.value = PageInfo(pageIndex, totalPages)
                }
            },
            configuration = readerFontsConfiguration().apply {
                decorationTemplates = pageOsDecorationTemplates()
                readiumCssRsProperties = readiumCssRsProperties.withSelectionColours(prefs.value.theme)
                selectionActionModeCallback = SelectionMenu(
                    navigator = { navigator },
                    onAction = { action, locator ->
                        locator.toTextAnchor(titlesByHref)?.let { _selectionRequests.tryEmit(SelectionRequest(action, it)) }
                    },
                    onSelectionChanged = { _hasSelection.value = it },
                )
            },
        ).instantiate(EpubNavigatorFragment::class.java.classLoader!!, EpubNavigatorFragment::class.java.name)
            as EpubNavigatorFragment
        nav.addInputListener(object : InputListener {
            // Consume every tap: the screen turns pages for Left/Right; swipes stay Readium's.
            override fun onTap(event: TapEvent): Boolean {
                _taps.tryEmit(classifyTap(event.point.x, nav.view?.width ?: 0))
                return true
            }
        })
        nav.lifecycleScope.launch {
            nav.currentLocator.collect {
                resumeLocator = it
                _position.value = it.locations.position
                _location.value = it.toBookLocation(titlesByHref)
            }
        }
        nav.lifecycleScope.launch {
            // Decoration calls reach the navigator's ViewModel, which needs the fragment attached.
            nav.lifecycle.withCreated {}
            nav.addDecorationListener(HIGHLIGHTS, object : DecorableNavigator.Listener {
                override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                    event.decoration.id.toLongOrNull()?.let { _highlightTaps.tryEmit(it) }
                    return true // consumed: the tap doesn't also turn the page
                }
            })
            drawHighlights(nav)
        }
        nav.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY && navigator === nav) navigator = null
        })
        navigator = nav
        _hasSelection.value = false // a fresh page has nothing selected
        return nav
    }

    internal fun onPinch(event: PinchEvent) {
        _pinch.tryEmit(event)
    }

    private companion object {
        const val HIGHLIGHTS = "highlights"
    }

    private class Opened(
        val publication: Publication,
        val chapterTitles: Map<String, String>,
        val start: Locator?,
        val positions: List<Locator>,
        val toc: List<TocItem>,
        val resourceSpans: Map<String, ClosedFloatingPointRange<Double>>,
    )

    /** Each reading-order file's share of the book, as a 0..1 range, for placing search hits. */
    private fun resourceSpans(pub: Publication, byResource: List<List<Locator>>): Map<String, ClosedFloatingPointRange<Double>> {
        val starts = byResource.map { it.firstOrNull()?.locations?.totalProgression }
        return pub.readingOrder.indices.mapNotNull { i ->
            val start = starts[i] ?: return@mapNotNull null
            val end = starts.drop(i + 1).firstNotNullOfOrNull { it } ?: 1.0
            pub.readingOrder[i].hrefString() to start..end
        }.toMap()
    }

    /** Flattened TOC; each entry's progression is where its file starts (fragments can't be placed without layout). */
    private fun tocItems(pub: Publication, positionsByResource: List<List<Locator>>): List<TocItem> {
        val startByHref = pub.readingOrder.mapIndexed { i, link ->
            link.hrefString() to positionsByResource.getOrNull(i)?.firstOrNull()?.locations?.totalProgression
        }.toMap()
        val items = mutableListOf<TocItem>()
        fun walk(links: List<Link>, depth: Int) {
            for (link in links) {
                val title = link.title?.trim()?.takeIf { it.isNotEmpty() }
                if (title != null) {
                    val total = startByHref[link.hrefString()]
                    val href = link.href.resolve().toString()
                    items += TocItem(title, BookLocation(href, 0.0, total, title), depth, total)
                }
                walk(link.children, if (title != null) depth + 1 else depth)
            }
        }
        walk(pub.tableOfContents, 0)
        return items
    }

    /** Null (Readium's own start) unless leading cover/blank pages need skipping. */
    private suspend fun firstContentLocator(pub: Publication): Locator? {
        val order = pub.readingOrder
        val coverHref = pub.linkWithRel("cover")?.hrefString()
        val index = firstContentIndex(order.size) { i ->
            val link = order[i]
            "cover" in link.rels || link.hrefString() == coverHref ||
                readText(pub, link)?.let(::looksLikeCoverOrBlank) == true
        }
        return if (index == 0) null else pub.locatorFromLink(order[index])
    }

    private suspend fun readText(pub: Publication, link: Link): String? {
        val resource = pub.get(link) ?: return null
        return try {
            resource.read().getOrNull()?.toString(Charsets.UTF_8)
        } finally {
            resource.close()
        }
    }

    private fun Link.hrefString() = withoutFragment(href.resolve().toString())

    private fun List<Link>.flatten(): List<Link> = flatMap { listOf(it) + it.children.flatten() }

    override fun setHighlights(marks: List<HighlightMark>) {
        highlights = marks
        navigator?.let { nav ->
            if (nav.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) nav.lifecycleScope.launch { drawHighlights(nav) }
        }
    }

    private suspend fun drawHighlights(nav: EpubNavigatorFragment) {
        val pub = publication.value ?: return
        val extras = mapOf(EXTRA_DARK to prefs.value.theme.isDark)
        val decorations = highlights.mapNotNull { mark ->
            mark.anchor.toLocator(pub)?.let {
                Decoration(mark.id.toString(), it, Decoration.Style.Highlight(tint = mark.color), extras)
            }
        }
        nav.applyDecorations(decorations, HIGHLIGHTS)
    }

    override fun clearSelection() {
        _hasSelection.value = false
        navigator?.clearSelection()
    }

    override fun goTo(anchor: TextAnchor) {
        val locator = publication.value?.let { anchor.toLocator(it) } ?: return
        val nav = navigator
        if (nav != null) nav.go(locator, animated = false) else resumeLocator = locator
    }

    override fun search(query: String): Flow<List<SearchHit>> {
        val pub = publication.value
        if (query.isBlank() || pub == null) return emptyFlow()
        val titles = titlesByHref
        val spans = resourceSpans
        return flow {
            val iterator = pub.search(query.trim()) ?: return@flow emit(emptyList())
            try {
                val hits = mutableListOf<SearchHit>()
                var emitted = false
                while (true) {
                    val page = iterator.next().getOrNull() ?: break
                    hits += page.locators.mapNotNull { it.toSearchHit(titles, spans) }
                    emit(hits.toList())
                    emitted = true
                }
                if (!emitted) emit(emptyList())
            } finally {
                iterator.close()
            }
        }.flowOn(Dispatchers.IO)
    }

    override fun goTo(location: BookLocation) {
        val locator = publication.value?.let { location.toLocator(it) } ?: return
        val nav = navigator
        if (nav != null) nav.go(locator, animated = false) else resumeLocator = locator
    }

    override fun goToProgression(totalProgression: Double) {
        val i = positionIndexFor(positionTotals, totalProgression.coerceIn(0.0, 1.0))
        val locator = positions.getOrNull(i) ?: return
        val nav = navigator
        if (nav != null) nav.go(locator, animated = false) else resumeLocator = locator
    }

    override fun next() {
        navigator?.goForward(animated = false)
    }

    override fun prev() {
        navigator?.goBackward(animated = false)
    }

    override fun applyPrefs(prefs: ReaderPrefs) {
        val themeChanged = prefs.theme != this.prefs.value.theme
        this.prefs.value = prefs
        navigator?.let { nav ->
            nav.submitPreferences(prefs.toEpubPreferences())
            nav.view?.let { tintWebViews(it, pageArgb) }
            // Selection colours are fixed when a navigator is created and differ per theme:
            // rebuild it (reopens at the last location, highlights included).
            if (themeChanged) host?.get()?.rebuildNavigator()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        navigator = null
        navigatorFactory = null
        publication.value?.close()
        publication.value = null
    }
}
