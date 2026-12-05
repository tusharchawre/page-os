package app.pageos.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pageos.data.db.HighlightEntity
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.Geist

private val ColorNames = listOf("Yellow", "Green", "Blue", "Pink")

/** Content of the highlight bottom sheet: quote, colour dots, note, Copy and Delete. Host supplies the sheet (#161616). */
@Composable
fun HighlightSheet(
    highlight: HighlightEntity,
    onColor: (Int) -> Unit,
    onNote: (String) -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = DarkChrome
    var editing by rememberSaveable(highlight.id) { mutableStateOf(false) }
    var draft by rememberSaveable(highlight.id) { mutableStateOf(highlight.note.orEmpty()) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 8.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).background(c.line, CircleShape))
        Spacer(Modifier.height(16.dp))
        Text(
            highlight.text,
            style = TextStyle(fontFamily = FontFamily.Serif, fontSize = 16.sp, lineHeight = 23.sp, color = c.muted),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            HighlightColors.forEachIndexed { i, color ->
                val on = sameHue(color, highlight.color)
                Box(
                    Modifier.size(44.dp)
                        .clickable(role = Role.RadioButton) { onColor(color) }
                        .semantics { contentDescription = ColorNames[i]; selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    if (on) Box(Modifier.size(34.dp).border(2.dp, c.fg, CircleShape))
                    Box(Modifier.size(24.dp).background(highlightSwatch(color), CircleShape))
                }
            }
        }

        if (editing) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp).focusRequester(focus)
                    .background(c.bg, RoundedCornerShape(10.dp)).padding(12.dp),
                textStyle = TextStyle(fontFamily = Geist, fontSize = 15.sp, lineHeight = 21.sp, color = c.fg),
                cursorBrush = SolidColor(c.fg),
                decorationBox = { inner ->
                    if (draft.isEmpty()) Text("Note", style = TextStyle(fontFamily = Geist, fontSize = 15.sp, color = c.muted))
                    inner()
                },
            )
            Row {
                Action("Cancel") { draft = highlight.note.orEmpty(); editing = false }
                Spacer(Modifier.weight(1f))
                Action("Save", strong = true) { onNote(draft); editing = false }
            }
        } else {
            highlight.note?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = TextStyle(fontFamily = Geist, fontSize = 15.sp, lineHeight = 21.sp, color = c.fg))
            }
            Spacer(Modifier.height(4.dp))
            Row {
                Action(if (highlight.note == null) "Add note" else "Edit note") { editing = true }
                Action("Copy", onClick = onCopy)
                Spacer(Modifier.weight(1f))
                Action("Delete", onClick = onDelete)
            }
        }
    }
}

@Composable
private fun Action(label: String, strong: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = TextStyle(
                fontFamily = Geist,
                fontSize = 15.sp,
                fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium,
                color = DarkChrome.fg,
            ),
        )
    }
}
