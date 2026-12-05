package app.pageos.ui.library

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import app.pageos.ui.theme.LocalChrome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Long-press sheet for one book: details, mark finished/unread, delete (with confirm). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookMenu(
    book: BookEntity,
    onDismiss: () -> Unit,
    onSetStatus: (BookEntity, ReadingStatus) -> Unit,
    onDelete: (BookEntity) -> Unit,
) {
    val c = LocalChrome.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var showDetails by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun close() { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = c.surface,
        contentColor = c.fg,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp).size(36.dp, 4.dp).clip(CircleShape).background(c.line))
        },
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium, color = c.fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (book.author != null) {
                Spacer(Modifier.height(2.dp))
                Text(book.author, style = MaterialTheme.typography.bodyMedium, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            MenuRow("Details") { showDetails = !showDetails }
            if (showDetails) BookDetails(book)
            val finished = book.status == ReadingStatus.FINISHED
            MenuRow(if (finished) "Mark as unread" else "Mark as finished") {
                onSetStatus(book, if (finished) ReadingStatus.UNREAD else ReadingStatus.FINISHED)
                close()
            }
            MenuRow("Delete") { confirmDelete = true }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = RoundedCornerShape(12.dp),
            containerColor = c.surface,
            titleContentColor = c.fg,
            textContentColor = c.muted,
            tonalElevation = 0.dp,
            title = { Text("Delete this book?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "“${book.title}” and its bookmarks and highlights will be removed from this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { confirmDelete = false; onDelete(book); close() },
                    colors = ButtonDefaults.textButtonColors(contentColor = c.fg),
                ) { Text("Delete", style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmDelete = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = c.muted),
                ) { Text("Cancel", style = MaterialTheme.typography.labelLarge) }
            },
        )
    }
}

@Composable
private fun MenuRow(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        color = LocalChrome.current.fg,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .wrapContentHeight(),
    )
}

@Composable
private fun BookDetails(book: BookEntity) {
    val context = LocalContext.current
    val size by produceState<Long?>(null, book.filePath) {
        value = withContext(Dispatchers.IO) { File(book.filePath).length() }
    }
    Column(Modifier.padding(bottom = 8.dp)) {
        DetailLine("Added", DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(book.addedAt)))
        DetailLine("Language", book.language?.let { tag -> Locale.forLanguageTag(tag).displayLanguage.ifEmpty { tag } } ?: "Unknown")
        DetailLine("Size", size?.let { Formatter.formatShortFileSize(context, it) } ?: "")
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    val c = LocalChrome.current
    Row(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = c.fg)
    }
}
