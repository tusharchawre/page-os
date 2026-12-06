package app.pageos.ui.library

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import app.pageos.data.importer.ImportResult
import app.pageos.data.shelfLabel
import app.pageos.ui.icons.PageOsIcons
import app.pageos.ui.theme.CoverInk
import app.pageos.ui.theme.CoverPalette
import app.pageos.ui.theme.LocalChrome
import app.pageos.ui.theme.PageOsTheme
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.absoluteValue
import kotlin.math.floor

/** Some file managers report EPUBs as octet-stream; the importer rejects anything that isn't one. */
private val EpubMimeTypes = arrayOf("application/epub+zip", "application/octet-stream")

@Composable
fun LibraryScreen(
    vm: LibraryViewModel = hiltViewModel(),
    onSearch: () -> Unit = {},
    onOpenBook: (BookEntity) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val syncing by vm.syncActivity.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val openBook by rememberUpdatedState(onOpenBook)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.import(it) }

    LaunchedEffect(vm) {
        vm.importResults.collect { result ->
            // Newest result replaces the one on screen; one coroutine each so the importer never waits on the UI.
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val added = result as? ImportResult.Added
                val outcome = snackbar.showSnackbar(
                    message = result.snackbarMessage(),
                    actionLabel = added?.let { "Open" },
                    duration = if (added != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (added != null && outcome == SnackbarResult.ActionPerformed) openBook(added.book)
            }
        }
    }

    LibraryContent(
        state = state,
        syncing = syncing,
        snackbar = snackbar,
        onImport = { picker.launch(EpubMimeTypes) },
        onSearch = onSearch,
        onOpenBook = onOpenBook,
        onSort = vm::setSort,
        onFilter = vm::setFilter,
        onSetStatus = vm::setStatus,
        onDelete = vm::delete,
    )
}

internal fun ImportResult.snackbarMessage(): String = when (this) {
    is ImportResult.Added -> "Added ${book.title}"
    is ImportResult.Duplicate -> "Already on your shelf"
    is ImportResult.Invalid -> "Not a valid EPUB"
}

@Composable
fun LibraryContent(
    state: LibraryState,
    syncing: String? = null,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    onImport: () -> Unit = {},
    onSearch: () -> Unit = {},
    onOpenBook: (BookEntity) -> Unit = {},
    onSort: (ShelfSort) -> Unit = {},
    onFilter: (ShelfFilter) -> Unit = {},
    onSetStatus: (BookEntity, ReadingStatus) -> Unit = { _, _ -> },
    onDelete: (BookEntity) -> Unit = {},
) {
    val c = LocalChrome.current
    val haptics = LocalHapticFeedback.current
    var menuFor by remember { mutableStateOf<BookEntity?>(null) }
    val onLongPress = { book: BookEntity ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        menuFor = book
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .safeDrawingPadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Library", style = MaterialTheme.typography.headlineMedium, color = c.fg, modifier = Modifier.weight(1f))
                Row(Modifier.offset(x = 10.dp)) {
                    ChromeIconButton(PageOsIcons.Search, "Search", onSearch)
                    ChromeIconButton(PageOsIcons.Add, "Import EPUB", onImport)
                }
            }
            syncing?.let { SyncingRow(it) }
            when (state) {
                LibraryState.Loading -> Unit
                LibraryState.Empty -> EmptyShelf(Modifier.weight(1f))
                is LibraryState.Shelf -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    state.hero?.let { hero ->
                        fullLine("hero") { ContinueReading(hero, onOpenBook, onLongPress) }
                    }
                    fullLine("controls") { ShelfControls(state.sort, state.filter, onSort, onFilter) }
                    if (state.books.isEmpty()) {
                        fullLine("none") {
                            Text("No ${state.filter.label.lowercase()} books", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                        }
                    }
                    items(state.books, key = { it.id }) {
                        ShelfItem(it, onOpenBook, onLongPress, Modifier.animateItem())
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 12.dp)) {
            ChromeSnackbar(it)
        }
    }

    menuFor?.let { BookMenu(it, onDismiss = { menuFor = null }, onSetStatus, onDelete) }
}

private fun LazyGridScope.fullLine(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

private fun Modifier.bookClicks(book: BookEntity, onOpen: (BookEntity) -> Unit, onLongPress: (BookEntity) -> Unit) =
    combinedClickable(onLongClickLabel = "Book options", onLongClick = { onLongPress(book) }, onClick = { onOpen(book) })

@Composable
private fun ChromeIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = LocalChrome.current.fg)
    }
}

/** A book on its way from the other device: small spinner and what's happening. */
@Composable
private fun SyncingRow(text: String) {
    val c = LocalChrome.current
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(14.dp), color = c.muted, strokeWidth = 1.5.dp, trackColor = Color.Transparent)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyShelf(modifier: Modifier) {
    val c = LocalChrome.current
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Your shelf is empty", style = MaterialTheme.typography.titleMedium, color = c.fg)
            Spacer(Modifier.height(6.dp))
            Text(
                "Tap + or open an EPUB with PageOS",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ContinueReading(book: BookEntity, onOpen: (BookEntity) -> Unit, onLongPress: (BookEntity) -> Unit) {
    val c = LocalChrome.current
    Row(Modifier.fillMaxWidth().bookClicks(book, onOpen, onLongPress)) {
        BookCover(book, Modifier.width(88.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.height(132.dp)) {
            Text("Continue reading", style = MaterialTheme.typography.bodySmall, color = c.muted)
            Spacer(Modifier.height(6.dp))
            Text(book.title, style = MaterialTheme.typography.titleLarge, color = c.fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (book.author != null) {
                Spacer(Modifier.height(2.dp))
                Text(book.author, style = MaterialTheme.typography.bodyMedium, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.weight(1f))
            val progress = book.progress.coerceIn(0.0, 1.0)
            Box(Modifier.fillMaxWidth().height(2.dp).background(c.track)) {
                Box(Modifier.fillMaxWidth(progress.toFloat()).fillMaxHeight().background(c.fg))
            }
            Spacer(Modifier.height(8.dp))
            // "· 12 min left in chapter" joins this once the reader (Phase 3) can estimate it.
            Text("${floor(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

/** Filter segments on the left, sort menu on the right. Muted text, selected = fg. */
@Composable
private fun ShelfControls(sort: ShelfSort, filter: ShelfFilter, onSort: (ShelfSort) -> Unit, onFilter: (ShelfFilter) -> Unit) {
    val c = LocalChrome.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ShelfFilter.entries.forEach { f ->
            Box(
                Modifier
                    .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                    .selectable(f == filter, interactionSource = null, indication = null, role = Role.Tab) { onFilter(f) }
                    .padding(end = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(f.label, style = MaterialTheme.typography.labelLarge, color = if (f == filter) c.fg else c.muted)
            }
        }
        Spacer(Modifier.weight(1f))
        Box {
            var open by remember { mutableStateOf(false) }
            Row(
                Modifier
                    .heightIn(min = 44.dp)
                    .clickable(onClickLabel = "Sort") { open = true }
                    .padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(sort.label, style = MaterialTheme.typography.labelLarge, color = c.muted)
                Spacer(Modifier.width(2.dp))
                Icon(PageOsIcons.ChevronDown, contentDescription = null, tint = c.muted, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                shape = RoundedCornerShape(8.dp),
                containerColor = c.surface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, c.line),
            ) {
                ShelfSort.entries.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(s.label, style = MaterialTheme.typography.bodyMedium, color = if (s == sort) c.fg else c.muted) },
                        onClick = { open = false; onSort(s) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfItem(book: BookEntity, onOpen: (BookEntity) -> Unit, onLongPress: (BookEntity) -> Unit, modifier: Modifier) {
    val c = LocalChrome.current
    Column(modifier.bookClicks(book, onOpen, onLongPress)) {
        BookCover(book)
        Spacer(Modifier.height(8.dp))
        Text(book.title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = c.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(book.shelfLabel(), style = MaterialTheme.typography.labelMedium, color = c.muted)
    }
}

@Composable
private fun ChromeSnackbar(data: SnackbarData) {
    val c = LocalChrome.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.visuals.message,
            style = MaterialTheme.typography.bodyMedium,
            color = c.fg,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
        )
        data.visuals.actionLabel?.let { label ->
            TextButton(onClick = data::performAction, colors = ButtonDefaults.textButtonColors(contentColor = c.fg)) {
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Embedded cover via Coil; falls back to [TypographicCover] when there is none or it fails to load. */
@Composable
fun BookCover(book: BookEntity, modifier: Modifier = Modifier) {
    var failed by remember(book.coverPath) { mutableStateOf(false) }
    val path = book.coverPath
    if (path == null || failed) {
        TypographicCover(book.title, book.author, book.id, modifier)
    } else {
        AsyncImage(
            model = File(path),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(6.dp))
                .background(LocalChrome.current.surface),
        )
    }
}

/** Generated cover for books without an embedded one: title + author on a colour. */
@Composable
fun TypographicCover(title: String, author: String?, seed: String, modifier: Modifier = Modifier) {
    val bg = CoverPalette[seed.hashCode().absoluteValue % CoverPalette.size]
    Column(
        modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, color = CoverInk, fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        if (author != null) Text(author, color = CoverInk.copy(alpha = 0.7f), fontSize = 8.5.sp, style = MaterialTheme.typography.labelMedium)
    }
}

private val previewBooks = listOf(
    BookEntity("1", "The Remains of the Day", "Kazuo Ishiguro", "", null, "h1", 5, lastOpenedAt = 50, progress = 0.34, status = ReadingStatus.READING),
    BookEntity("2", "Piranesi", "Susanna Clarke", "", null, "h2", 4, lastOpenedAt = 40, progress = 0.62, status = ReadingStatus.READING),
    BookEntity("3", "A Wizard of Earthsea", "Ursula K. Le Guin", "", null, "h3", 3, progress = 1.0, status = ReadingStatus.FINISHED),
    BookEntity("4", "Stoner", "John Williams", "", null, "h4", 2),
    BookEntity("5", "The Left Hand of Darkness", "Ursula K. Le Guin", "", null, "h5", 1),
)

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun ShelfPreview() = PageOsTheme(dark = true) {
    LibraryContent(
        LibraryState.Shelf(previewBooks.continueReading(), previewBooks.query(ShelfSort.Recent, ShelfFilter.All), ShelfSort.Recent, ShelfFilter.All),
    )
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun EmptyPreview() = PageOsTheme(dark = true) { LibraryContent(LibraryState.Empty) }
