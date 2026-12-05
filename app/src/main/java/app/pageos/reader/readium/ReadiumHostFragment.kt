package app.pageos.reader.readium

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.WebView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentFactory
import java.lang.ref.WeakReference

/**
 * Hosts the [org.readium.r2.navigator.epub.EpubNavigatorFragment] inside `AndroidFragment`.
 *
 * Readium's navigator has no no-arg constructor, so the FragmentManager can't restore it after a
 * configuration change or process death. This host (which it *can* restore) restores any Readium
 * fragment as an empty placeholder, then swaps in a fresh navigator from the engine, which
 * starts at the last location it saw.
 */
class ReadiumHostFragment : Fragment() {
    private var engine: ReadiumReaderEngine? = null

    private val tintWebViews = ViewTreeObserver.OnGlobalLayoutListener {
        val colour = engine?.pageArgb ?: return@OnGlobalLayoutListener
        view?.let { tintWebViews(it, colour) }
    }

    fun attach(engine: ReadiumReaderEngine) {
        this.engine = engine
        engine.host = WeakReference(this)
        showNavigator()
    }

    /** Swaps in a fresh navigator at the engine's last location (for settings fixed at creation). */
    fun rebuildNavigator() = showNavigator(force = true)


    override fun onCreate(savedInstanceState: Bundle?) {
        childFragmentManager.fragmentFactory = RestoredReadiumPlaceholders
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        PinchFrameLayout(inflater.context) { engine?.onPinch(it) }.apply {
            addView(FragmentContainerView(context).apply { id = CONTAINER_ID })
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.viewTreeObserver.addOnGlobalLayoutListener(tintWebViews)
    }

    override fun onDestroyView() {
        view?.viewTreeObserver?.removeOnGlobalLayoutListener(tintWebViews)
        super.onDestroyView()
    }

    override fun onStart() {
        super.onStart()
        showNavigator()
    }

    private fun showNavigator(force: Boolean = false) {
        val engine = engine ?: return
        if (view == null || childFragmentManager.isStateSaved) return
        val current = childFragmentManager.findFragmentById(CONTAINER_ID)
        if (!force && current != null && current === engine.navigator) return
        val navigator = engine.createNavigator() ?: return
        childFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(CONTAINER_ID, navigator)
            .commitNow()
    }

    private object RestoredReadiumPlaceholders : FragmentFactory() {
        override fun instantiate(classLoader: ClassLoader, className: String): Fragment =
            if (className.startsWith("org.readium.")) Fragment() else super.instantiate(classLoader, className)
    }

    private companion object {
        // Only looked up inside this fragment's own view, so it can't clash with app ids.
        const val CONTAINER_ID = 0x00C0FFEE
    }
}

/** WebViews paint white until their page loads; give them the page colour so turns never flash. */
internal fun tintWebViews(v: View, colour: Int) {
    when (v) {
        is WebView -> v.setBackgroundColor(colour)
        is ViewGroup -> for (i in 0 until v.childCount) tintWebViews(v.getChildAt(i), colour)
    }
}
