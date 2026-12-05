package app.pageos.ui.reader

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pageos.data.db.BookmarkEntity
import app.pageos.data.db.HighlightEntity
import app.pageos.reader.BookLocation
import app.pageos.reader.TextAnchor
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.Geist
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val c = DarkChrome
private val rowTitle = TextStyle(fontFamily = Geist, fontSize = 15.sp, color = c.fg)
private val rowMeta = TextStyle(fontFamily = Geist, fontSize = 13.sp, color = c.muted)
private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy")

/** Canvas "Contents": full-height sheet with Chapters / Bookmarks / Highlights. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContentsSheet(
    state: ReaderUiState,
    bookmarks: List<BookmarkEntity>,
    highlights: List<HighlightEntity>,
    onClose: () -> Unit,
    onTab: (ContentsTab) -> Unit,
    onGoTo: (BookLocation) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onGoToAnchor: (TextAnchor) -> Unit,
    onOpenHighlight: (Long) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(c.bg).pointerInput(Unit) {}
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clickable(onClickLabel = "Close", onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(ReaderIcons.Close, contentDescription = "Close", tint = c.fg)
            }
            Spacer(Modifier.width(6.dp))
            Text("Contents", style = TextStyle(fontFamily = Geist, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.fg))
        }
        Tabs(state.contentsTab, onTab, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        when (state.contentsTab) {
            ContentsTab.Chapters -> Chapters(state, onGoTo)
            ContentsTab.Bookmarks -> Bookmarks(bookmarks, onGoTo, onDeleteBookmark)
            ContentsTab.Highlights -> Highlights(highlights, onGoToAnchor, onOpenHighlight)
        }
    }
}

@Composable
private fun Tabs(selected: ContentsTab, onTab: (ContentsTab) -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(10.dp)).padding(3.dp)) {
        ContentsTab.entries.forEach { tab ->
            val on = tab == selected
            Box(
                Modifier.weight(1f).height(36.dp)
                    .background(if (on) c.selected else c.surface, RoundedCornerShape(8.dp))
                    .clickable { onTab(tab) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tab.name,
                    style = TextStyle(fontFamily = Geist, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (on) c.fg else c.muted),
                )
            }
        }
    }
}

@Composable
private fun Chapters(state: ReaderUiState, onGoTo: (BookLocation) -> Unit) {
    val current = remember(state.toc, state.location) { currentTocIndex(state.toc, state.location) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 3).coerceAtLeast(0))
    if (state.toc.isEmpty()) return Empty("No chapters in this book")
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        itemsIndexed(state.toc) { i, item ->
            val isCurrent = i == current
            Row(
                Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { onGoTo(item.location) }
                    .padding(start = 20.dp + 16.dp * item.depth, end = 20.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    item.title,
                    Modifier.weight(1f),
                    style = rowTitle.copy(
                        color = if (i < current) c.muted else c.fg,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val right = if (isCurrent) joinDot("Reading", percentLabel(state.location?.totalProgression))
                else percentLabel(item.totalProgression)
                right?.takeIf { it.isNotEmpty() }?.let {
                    Spacer(Modifier.width(12.dp))
                    Text(it, style = rowMeta)
                }
            }
        }
        item { BottomInset() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bookmarks(marks: List<BookmarkEntity>, onGoTo: (BookLocation) -> Unit, onDelete: (BookmarkEntity) -> Unit) {
    val parsed = remember(marks) { marks.mapNotNull { m -> BookLocation.fromJson(m.locator)?.let { m to it } } }
    if (parsed.isEmpty()) return Empty("No bookmarks yet")
    LazyColumn(Modifier.fillMaxSize()) {
        items(parsed, key = { it.first.id }) { (mark, loc) ->
            Column(
                Modifier.fillMaxWidth().heightIn(min = 54.dp)
                    .combinedClickable(
                        onClickLabel = "Go to bookmark",
                        onLongClickLabel = "Delete bookmark",
                        onLongClick = { onDelete(mark) },
                        onClick = { onGoTo(loc) },
                    )
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(mark.chapterTitle ?: "Bookmark", style = rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(joinDot(percentLabel(loc.totalProgression), formatDate(mark.createdAt)), style = rowMeta)
            }
        }
        item { BottomInset() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Highlights(highlights: List<HighlightEntity>, onGoTo: (TextAnchor) -> Unit, onOpen: (Long) -> Unit) {
    if (highlights.isEmpty()) return Empty("No highlights yet")
    LazyColumn(Modifier.fillMaxSize()) {
        items(highlights, key = { it.id }) { h ->
            val anchor = remember(h.locator) { TextAnchor.fromJson(h.locator) }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 54.dp)
                    .combinedClickable(
                        onClickLabel = "Go to highlight",
                        onLongClickLabel = "Highlight options",
                        onLongClick = { onOpen(h.id) },
                        onClick = { anchor?.let(onGoTo) ?: onOpen(h.id) },
                    )
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .height(IntrinsicSize.Min),
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(highlightSwatch(h.color), RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.text, style = rowTitle.copy(lineHeight = 21.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    h.note?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = rowTitle.copy(fontSize = 14.sp, color = c.fg.copy(alpha = 0.8f)), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(joinDot(anchor?.location?.chapterTitle, percentLabel(anchor?.location?.totalProgression)), style = rowMeta)
                }
            }
        }
        item { BottomInset() }
    }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxSize().padding(bottom = 80.dp), contentAlignment = Alignment.Center) {
        Text(text, style = rowMeta.copy(fontSize = 14.sp))
    }
}

@Composable
private fun BottomInset() = Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))

private fun formatDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFormat)
