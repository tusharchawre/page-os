package app.pageos.reader.readium

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import androidx.lifecycle.lifecycleScope
import app.pageos.reader.SelectionAction
import kotlinx.coroutines.launch
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.publication.Locator

/**
 * Replaces the WebView's text-selection toolbar (Readium hands it our callback instead of Chromium's).
 * Highlight/Define close the toolbar but keep the text selected until the screen calls clearSelection;
 * Copy is done here. A tap on the page while text is selected only dismisses it: Readium's JS doesn't
 * forward taps while a selection exists, so it never turns the page.
 */
internal class SelectionMenu(
    private val navigator: () -> EpubNavigatorFragment?,
    private val onAction: (SelectionAction, Locator) -> Unit,
    private val onSelectionChanged: (Boolean) -> Unit,
) : ActionMode.Callback {
    /** Set while we close the toolbar ourselves but keep the text selected (Highlight/Define). */
    private var keepingSelection = false

    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        menu.add(Menu.NONE, ID_HIGHLIGHT, 0, "Highlight")
        menu.add(Menu.NONE, ID_DEFINE, 1, "Define")
        menu.add(Menu.NONE, ID_COPY, 2, "Copy")
        onSelectionChanged(true)
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        val nav = navigator() ?: return false
        nav.lifecycleScope.launch {
            val locator = nav.currentSelection()?.locator
            keepingSelection = locator != null && item.itemId != ID_COPY
            mode.finish()
            keepingSelection = false
            if (locator == null) return@launch
            when (item.itemId) {
                ID_HIGHLIGHT -> onAction(SelectionAction.Highlight, locator)
                ID_DEFINE -> onAction(SelectionAction.Define, locator)
                ID_COPY -> {
                    locator.text.highlight?.let { copy(nav.requireContext(), it) }
                    nav.clearSelection()
                }
            }
        }
        return true
    }

    // Chromium finishes the toolbar when the selection goes away (tap elsewhere, clearSelection).
    override fun onDestroyActionMode(mode: ActionMode) {
        if (!keepingSelection) onSelectionChanged(false)
    }

    private fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("PageOS", text))
    }

    private companion object {
        const val ID_HIGHLIGHT = 1
        const val ID_DEFINE = 2
        const val ID_COPY = 3
    }
}
