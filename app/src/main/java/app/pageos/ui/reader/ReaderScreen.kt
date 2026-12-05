package app.pageos.ui.reader

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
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
import app.pageos.reader.BookLocation
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.Geist
import app.pageos.ui.theme.PageTheme

@Composable
fun ReaderScreen(onBack: () -> Unit, vm: ReaderViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val theme = state.prefs.theme

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.onPause() }
    BackHandler(enabled = state.overlay) { vm.hideOverlay() }

    val barsVisible = state.overlay || state.phase == ReaderPhase.Failed
    SystemBars(visible = barsVisible, darkIcons = !state.overlay && theme.bg.luminance() > 0.5f)

    // Background equals the page colour so nothing flashes while the engine lays out.
    Box(Modifier.fillMaxSize().background(theme.bg)) {
        when (state.phase) {
            ReaderPhase.Loading -> Unit
            ReaderPhase.Failed -> OpenFailed(theme, onBack)
            ReaderPhase.Ready -> Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
                vm.engine.View(Modifier.weight(1f).fillMaxWidth())
                Footer(state.location, theme)
            }
        }
        AnimatedVisibility(state.overlay, enter = fadeIn(), exit = fadeOut()) {
            Overlay(state, onBack)
        }
    }
}

/** Always-on line under the page: chapter on the left, % of book on the right. */
@Composable
private fun Footer(location: BookLocation?, theme: PageTheme) {
    val style = TextStyle(fontFamily = Geist, fontSize = 11.sp, color = theme.fg.copy(alpha = 0.45f))
    Row(
        Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(location?.chapterTitle.orEmpty(), Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        percentLabel(location?.totalProgression)?.let {
            Spacer(Modifier.width(12.dp))
            Text(it, style = style)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Overlay(state: ReaderUiState, onBack: () -> Unit) {
    val c = DarkChrome
    // Bars swallow touches; the empty middle lets taps through to the page, so Centre closes the overlay.
    val bar = Modifier.fillMaxWidth().background(c.bg).pointerInput(Unit) {}
    Column(Modifier.fillMaxSize()) {
        Row(
            bar.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility).height(56.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clickable(onClickLabel = "Back to library", onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(BackChevron, contentDescription = "Back", tint = c.fg)
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    state.title,
                    style = TextStyle(fontFamily = Geist, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.author?.let {
                    Text(it, style = TextStyle(fontFamily = Geist, fontSize = 12.sp, color = c.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            bar.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).height(48.dp).padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                overlayFooterLabel(state.location?.chapterTitle, state.location?.totalProgression),
                style = TextStyle(fontFamily = Geist, fontSize = 13.sp, color = c.muted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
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

/** Immersive while reading; bars come back with the overlay. Restores the window when the reader leaves. */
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
