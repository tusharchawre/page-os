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

    private val _toc = MutableStateFlow<List<TocItem>>(emptyList())
    override val tableOfContents: StateFlow<List<TocItem>> = _toc.asStateFlow()

    private val _page = MutableStateFlow<PageInfo?>(null)
    override val page: StateFlow<PageInfo?> = _page.asStateFlow()

    // Dropping old in-progress scales is fine; the newest (and the final ended=true) always gets through.
    private val _pinch = MutableSharedFlow<PinchEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val pinch: Flow<PinchEvent> = _pinch.asSharedFlow()

    /** Where the next navigator starts: the open/goTo target, then the last page shown. */
    private var resumeLocator: Locator? = null

    /** The live navigator, if one is on screen. */
    internal var navigator: EpubNavigatorFragment? = null
        private set

    internal val pageArgb: Int get() = prefs.value.theme.bg.toArgb()

    override suspend fun open(filePath: String, at: BookLocation?): Boolean {
        val opened = withContext(Dispatchers.IO) {
            val asset = assetRetriever.retrieve(File(filePath)).getOrNull() ?: return@withContext null
            val pub = publicationOpener.open(asset, allowUserInteraction = false).getOrNull()
                ?: run { asset.close(); return@withContext null }
            // Computed once and cached; the navigator reads it when it's created on the main thread.
            val byResource = pub.positionsByReadingOrder()
            val titles = chapterTitles(
                readingOrder = pub.readingOrder.map { it.hrefString() },
                toc = pub.tableOfContents.flatten().map { it.hrefString() to it.title },
            )
            val start = at?.toLocator(pub) ?: firstContentLocator(pub)
            Opened(pub, titles, start, byResource.flatten(), tocItems(pub, byResource))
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
            configuration = readerFontsConfiguration(),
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
                _location.value = it.toBookLocation(titlesByHref)
            }
        }
        nav.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY && navigator === nav) navigator = null
        })
        navigator = nav
        return nav
    }

    internal fun onPinch(event: PinchEvent) {
        _pinch.tryEmit(event)
    }

    private class Opened(
        val publication: Publication,
        val chapterTitles: Map<String, String>,
        val start: Locator?,
        val positions: List<Locator>,
        val toc: List<TocItem>,
    )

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
        this.prefs.value = prefs
        navigator?.let { nav ->
            nav.submitPreferences(prefs.toEpubPreferences())
            nav.view?.let { tintWebViews(it, pageArgb) }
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
