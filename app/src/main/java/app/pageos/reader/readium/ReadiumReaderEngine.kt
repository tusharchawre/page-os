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
import app.pageos.reader.ReaderEngine
import app.pageos.reader.ReaderPrefs
import app.pageos.reader.TapZone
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

    /** Where the next navigator starts: the open/goTo target, then the last page shown. */
    private var resumeLocator: Locator? = null

    /** The live navigator, if one is on screen. */
    internal var navigator: EpubNavigatorFragment? = null
        private set

    internal val pageArgb: Int get() = prefs.value.theme.bg.toArgb()

    override suspend fun open(filePath: String, at: BookLocation?): Boolean {
        val pub = withContext(Dispatchers.IO) {
            val asset = assetRetriever.retrieve(File(filePath)).getOrNull() ?: return@withContext null
            val pub = publicationOpener.open(asset, allowUserInteraction = false).getOrNull()
                ?: run { asset.close(); return@withContext null }
            // Computed once and cached; the navigator reads it when it's created on the main thread.
            pub.positionsByReadingOrder()
            pub
        } ?: return false
        return withContext(Dispatchers.Main.immediate) {
            if (closed) {
                pub.close()
                return@withContext false
            }
            publication.value?.close()
            navigatorFactory = EpubNavigatorFactory(pub)
            resumeLocator = at?.toLocator(pub)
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
            configuration = EpubNavigatorFragment.Configuration(),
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
                _location.value = it.toBookLocation()
            }
        }
        nav.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY && navigator === nav) navigator = null
        })
        navigator = nav
        return nav
    }

    override fun goTo(location: BookLocation) {
        val locator = publication.value?.let { location.toLocator(it) } ?: return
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
