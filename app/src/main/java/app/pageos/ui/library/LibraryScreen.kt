package app.pageos.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pageos.data.db.BookEntity
import app.pageos.data.shelfLabel
import app.pageos.ui.icons.PageOsIcons
import app.pageos.ui.theme.CoverInk
import app.pageos.ui.theme.CoverPalette
import app.pageos.ui.theme.LocalChrome
import app.pageos.ui.theme.PageOsTheme
import kotlin.math.absoluteValue

@Composable
fun LibraryScreen(
    vm: LibraryViewModel = hiltViewModel(),
    onImport: () -> Unit = {},
    onSearch: () -> Unit = {},
    onOpenBook: (BookEntity) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LibraryContent(state, onImport, onSearch, onOpenBook)
}

@Composable
fun LibraryContent(
    state: LibraryState,
    onImport: () -> Unit,
    onSearch: () -> Unit,
    onOpenBook: (BookEntity) -> Unit,
) {
    val c = LocalChrome.current
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .safeDrawingPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Library", style = MaterialTheme.typography.headlineMedium, color = c.fg, modifier = Modifier.weight(1f))
            Row(Modifier.offset(x = 10.dp)) {
                ChromeIconButton(PageOsIcons.Search, "Search", onSearch)
                ChromeIconButton(PageOsIcons.Add, "Import EPUB", onImport)
            }
        }
        when (state) {
            LibraryState.Loading -> Unit
            LibraryState.Empty -> EmptyShelf(Modifier.weight(1f))
            is LibraryState.Shelf -> ShelfGrid(state.books, onOpenBook)
        }
    }
}

@Composable
private fun ChromeIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = LocalChrome.current.fg)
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
private fun ShelfGrid(books: List<BookEntity>, onOpenBook: (BookEntity) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(books, key = { it.id }) { ShelfItem(it) }
    }
}

@Composable
private fun ShelfItem(book: BookEntity) {
    val c = LocalChrome.current
    Column {
        TypographicCover(book.title, book.author, book.id)
        Spacer(Modifier.height(8.dp))
        Text(book.title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = c.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(book.shelfLabel(), style = MaterialTheme.typography.labelMedium, color = c.muted)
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

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun EmptyPreview() = PageOsTheme(dark = true) { LibraryContent(LibraryState.Empty, {}, {}, {}) }
