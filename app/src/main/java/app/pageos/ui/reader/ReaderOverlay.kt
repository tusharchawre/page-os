package app.pageos.ui.reader

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pageos.data.timeLeftLabel
import app.pageos.ui.icons.PageOsIcons
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.Geist

private val ScrubTrack = Color(0xFF2A2A2A)

/** Canvas "Reader overlay": top bar (back, title, bookmark) and bottom panel (status, scrubber, tools). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderOverlay(
    state: ReaderUiState,
    bookmarked: Boolean,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onScrub: (Double) -> Unit,
    onContents: () -> Unit,
    onAa: () -> Unit,
    onHighlights: () -> Unit,
    onSearch: () -> Unit,
) {
    val c = DarkChrome
    // Bars swallow touches; the empty middle lets taps through to the page, so Centre closes the overlay.
    val bar = Modifier.fillMaxWidth().background(c.bg).pointerInput(Unit) {}
    var target by remember { mutableStateOf<Double?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            bar.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility).height(56.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChromeButton(ReaderIcons.Back, "Back to library", onBack)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    state.title,
                    style = TextStyle(fontFamily = Geist, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.fg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.author?.let {
                    Text(it, style = TextStyle(fontFamily = Geist, fontSize = 12.sp, color = c.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            ChromeButton(
                if (bookmarked) ReaderIcons.BookmarkFilled else ReaderIcons.Bookmark,
                if (bookmarked) "Remove bookmark" else "Add bookmark",
                onToggleBookmark,
            )
        }

        Spacer(Modifier.weight(1f))

        Column(bar.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).padding(top = 14.dp)) {
            val dragging = target
            val (left, right) = if (dragging != null) {
                chapterAt(state.toc, dragging)?.title to percentLabel(dragging)
            } else {
                joinDot(state.location?.chapterTitle, state.minutesLeftInChapter?.let { timeLeftLabel(it) }) to
                    percentLabel(state.location?.totalProgression)
            }
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    left.orEmpty(),
                    Modifier.weight(1f),
                    style = TextStyle(fontFamily = Geist, fontSize = 13.sp, color = c.muted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                right?.let {
                    Spacer(Modifier.width(12.dp))
                    Text(it, style = TextStyle(fontFamily = Geist, fontSize = 13.sp, color = c.fg))
                }
            }
            Scrubber(
                progress = state.location?.totalProgression ?: 0.0,
                ticks = remember(state.toc) { state.toc.filter { it.depth == 0 }.mapNotNull { it.totalProgression } },
                target = target,
                onTarget = { target = it },
                onCommit = onScrub,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceAround,
            ) {
                ToolButton(onClick = onContents, label = "Contents") { Icon(ReaderIcons.Contents, null, tint = c.fg) }
                ToolButton(onClick = onAa, label = "Text and display") {
                    Text("Aa", style = TextStyle(fontFamily = Geist, fontSize = 19.sp, fontWeight = FontWeight.Medium, color = c.fg))
                }
                ToolButton(onClick = onSearch, label = "Search in book") { Icon(PageOsIcons.Search, null, tint = c.fg) }
                ToolButton(onClick = onHighlights, label = "Highlights") { Icon(ReaderIcons.Pen, null, tint = c.fg) }
            }
        }
    }
}

@Composable
private fun ChromeButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = DarkChrome.fg)
    }
}

@Composable
private fun ToolButton(onClick: () -> Unit, label: String, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Book scrubber: 2dp track, fill to the current position, 16dp knob, ticks at top-level chapters.
 * Dragging only previews ([onTarget]); the jump happens on release or tap ([onCommit]).
 */
@Composable
private fun Scrubber(
    progress: Double,
    ticks: List<Double>,
    target: Double?,
    onTarget: (Double?) -> Unit,
    onCommit: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val setTarget by rememberUpdatedState(onTarget)
    val commit by rememberUpdatedState(onCommit)
    val knobRadius = 8.dp
    val shown = (target ?: progress).coerceIn(0.0, 1.0).toFloat()
    val fg = DarkChrome.fg
    val tick = DarkChrome.muted.copy(alpha = 0.6f)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(Unit) {
                val r = knobRadius.toPx()
                fun at(x: Float) = ((x - r) / (size.width - 2 * r)).toDouble().coerceIn(0.0, 1.0)
                var last = 0.0
                detectHorizontalDragGestures(
                    onDragStart = { last = at(it.x); setTarget(last) },
                    onDragEnd = { commit(last); setTarget(null) },
                    onDragCancel = { setTarget(null) },
                ) { change, _ -> last = at(change.position.x); setTarget(last) }
            }
            .pointerInput(Unit) {
                val r = knobRadius.toPx()
                detectTapGestures { commit(((it.x - r) / (size.width - 2 * r)).toDouble().coerceIn(0.0, 1.0)) }
            },
    ) {
        val r = knobRadius.toPx()
        val y = size.height / 2
        val w = size.width - 2 * r
        val stroke = 2.dp.toPx()
        drawLine(ScrubTrack, Offset(r, y), Offset(r + w, y), stroke)
        drawLine(fg, Offset(r, y), Offset(r + w * shown, y), stroke)
        val half = 3.dp.toPx()
        ticks.forEach { t ->
            val x = r + w * t.toFloat()
            drawLine(tick, Offset(x, y - half), Offset(x, y + half), 1.dp.toPx(), StrokeCap.Round)
        }
        drawCircle(fg, r, Offset(r + w * shown, y))
    }
}
