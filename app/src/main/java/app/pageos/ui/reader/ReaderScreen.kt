package app.pageos.ui.reader

import android.view.WindowManager
import android.content.ClipData
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import app.pageos.ui.reader.define.DefineSheet
import app.pageos.ui.reader.search.SearchSheet
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pageos.data.timeLeftLabel
import app.pageos.ui.reader.aa.AaSheet
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.Geist
import app.pageos.ui.theme.PageTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(onBack: () -> Unit, vm: ReaderViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val highlights by vm.highlights.collectAsStateWithLifecycle()
    val theme = state.prefs.theme
    val ready = state.phase == ReaderPhase.Ready

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.onPause() }
    // Bottom sheets (Aa, highlight, define) handle Back themselves.
    val darkChromeOnTop = state.panel == Panel.Overlay || state.panel == Panel.Contents || state.panel == Panel.Search
    BackHandler(enabled = darkChromeOnTop) { vm.closePanel() }
    // Back with text selected only clears the selection (declared later, so it wins over the one above).
    val hasSelection by vm.engine.hasSelection.collectAsStateWithLifecycle()
    BackHandler(enabled = hasSelection) { vm.engine.clearSelection() }

    SystemBars(
        visible = darkChromeOnTop || state.phase == ReaderPhase.Failed,
        darkIcons = !darkChromeOnTop && theme.bg.luminance() > 0.5f,
    )
    WindowBrightness(if (ready) state.prefs.brightness else null)

    // Until prefs are loaded (Loading) draw nothing, so the old theme never flashes; then the page colour.
    Box(Modifier.fillMaxSize().then(if (state.phase == ReaderPhase.Loading) Modifier else Modifier.background(theme.bg))) {
        when (state.phase) {
            ReaderPhase.Loading -> Unit
            ReaderPhase.Failed -> OpenFailed(theme, onBack)
            ReaderPhase.Ready -> Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
                vm.engine.View(Modifier.weight(1f).fillMaxWidth())
                Footer(state, theme)
            }
        }

        state.pinchPercent?.let { PinchPill(it, Modifier.align(Alignment.Center)) }

        AnimatedVisibility(state.panel == Panel.Overlay, enter = fadeIn(), exit = fadeOut()) {
            val marked = remember(bookmarks, state.location, state.page) {
                bookmarksOnPage(bookmarks, state.location, state.page).isNotEmpty()
            }
            ReaderOverlay(
                state = state,
                bookmarked = marked,
                onBack = onBack,
                onToggleBookmark = vm::toggleBookmark,
                onScrub = vm::scrubTo,
                onContents = { vm.showPanel(Panel.Contents) },
                onAa = { vm.showPanel(Panel.Aa) },
                onHighlights = { vm.showPanel(Panel.Contents, ContentsTab.Highlights) },
                onSearch = { vm.showPanel(Panel.Search) },
            )
        }

        AnimatedVisibility(
            state.panel == Panel.Contents,
            enter = slideInVertically { it / 8 } + fadeIn(),
            exit = slideOutVertically { it / 8 } + fadeOut(),
        ) {
            ContentsSheet(
                state = state,
                bookmarks = bookmarks,
                highlights = highlights,
                onClose = vm::closePanel,
                onTab = vm::selectTab,
                onGoTo = vm::goTo,
                onDeleteBookmark = vm::deleteBookmark,
                onGoToAnchor = vm::goTo,
                onOpenHighlight = vm::openHighlight,
            )
        }

        AnimatedVisibility(
            state.panel == Panel.Search,
            enter = slideInVertically { it / 8 } + fadeIn(),
            exit = slideOutVertically { it / 8 } + fadeOut(),
        ) {
            val search = remember(vm) { vm.engine::search }
            SearchSheet(search = search, onPick = { vm.goTo(it.anchor) }, onDismiss = vm::closePanel)
        }

        if (state.panel == Panel.Aa) {
            // No scrim: the live page above the sheet shows each change as it's made.
            ModalBottomSheet(
                onDismissRequest = vm::closePanel,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                containerColor = DarkChrome.surface,
                scrimColor = Color.Transparent,
                dragHandle = null,
                // AaSheet pads for the navigation bar itself.
                contentWindowInsets = { WindowInsets(0) },
            ) {
                AaSheet(onDismiss = vm::closePanel)
            }
        }

        state.highlightSheet?.let { id -> highlights.firstOrNull { it.id == id } }?.let { h ->
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            ChromeSheet(onDismiss = vm::closeHighlight) {
                HighlightSheet(
                    highlight = h,
                    onColor = { vm.setHighlightColor(h, it) },
                    onNote = { vm.setHighlightNote(h, it) },
                    onCopy = {
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Highlight", h.text))) }
                        vm.closeHighlight()
                    },
                    onDelete = { vm.deleteHighlight(h) },
                )
            }
        }

        state.define?.let { word ->
            ChromeSheet(onDismiss = vm::closeDefine) { DefineSheet(word = word, onDismiss = vm::closeDefine) }
        }
    }
}

/** Bottom sheet in reader chrome: #161616, 24dp top corners, content draws its own handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChromeSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = DarkChrome.surface,
        dragHandle = null,
        content = content,
    )
}

/** Always-on line under the page: time left in the chapter on the left, % of book on the right. */
@Composable
private fun Footer(state: ReaderUiState, theme: PageTheme) {
    val style = TextStyle(fontFamily = Geist, fontSize = 11.sp, color = theme.fg.copy(alpha = 0.45f))
    val left = state.minutesLeftInChapter?.let { timeLeftLabel(it, " in chapter") } ?: state.location?.chapterTitle
    Row(
        Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(left.orEmpty(), Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        percentLabel(state.location?.totalProgression)?.let {
            Spacer(Modifier.width(12.dp))
            Text(it, style = style)
        }
    }
}

@Composable
private fun PinchPill(percent: Int, modifier: Modifier) {
    Text(
        "Text $percent%",
        modifier
            .background(DarkChrome.surface, RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        style = TextStyle(fontFamily = Geist, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = DarkChrome.fg),
    )
}

@Composable
private fun OpenFailed(theme: PageTheme, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Couldn't open this book", style = TextStyle(fontFamily = Geist, fontSize = 15.sp, color = theme.fg))
        Spacer(Modifier.height(12.dp))
        Box(Modifier.height(44.dp).clickable(onClick = onBack).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text("Back", style = TextStyle(fontFamily = Geist, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = theme.quiet))
        }
    }
}

/** Immersive while reading; bars come back with dark chrome. Restores the window when the reader leaves. */
@Composable
private fun SystemBars(visible: Boolean, darkIcons: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val controller = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    DisposableEffect(controller) {
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNav = controller.isAppearanceLightNavigationBars
        val behavior = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNav
            controller.systemBarsBehavior = behavior
        }
    }
    LaunchedEffect(controller, visible, darkIcons) {
        if (visible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
    }
}

/** Reader brightness from prefs (null = follow the system); always handed back to the system on leave. */
@Composable
private fun WindowBrightness(value: Float?) {
    val window = LocalActivity.current?.window ?: return
    fun set(v: Float) { window.attributes = window.attributes.apply { screenBrightness = v } }
    DisposableEffect(window) { onDispose { set(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) } }
    LaunchedEffect(window, value) { set(value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
}
