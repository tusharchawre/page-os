package app.pageos.ui.reader.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pageos.reader.BookLocation
import app.pageos.reader.SearchHit
import app.pageos.reader.TextAnchor
import app.pageos.ui.reader.percentLabel
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.PageOsTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow

private val Chrome = DarkChrome

private data class SearchRun(val query: String = "", val hits: List<SearchHit> = emptyList(), val running: Boolean = false)

/**
 * Full-screen in-book search (canvas: Contents page chrome). [search] is the engine's search; a new
 * query cancels the previous collection. Tapping a result calls [onPick]; the host closes the screen.
 */
@OptIn(FlowPreview::class)
@Composable
fun SearchSheet(
    search: (String) -> Flow<List<SearchHit>>,
    onPick: (SearchHit) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var run by remember { mutableStateOf(SearchRun()) }
    val submits = remember { Channel<String>(Channel.CONFLATED) }
    val currentSearch by rememberUpdatedState(search)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    LaunchedEffect(Unit) {
        merge(snapshotFlow { query }.debounce(300), submits.receiveAsFlow())
            .map { it.trim() }
            .distinctUntilChanged()
            .collectLatest { q ->
                if (q.length < MIN_QUERY) {
                    run = SearchRun(q)
                    return@collectLatest
                }
                run = SearchRun(q, running = true)
                try {
                    currentSearch(q).collect { hits -> run = run.copy(hits = hits) }
                } finally {
                    run = run.copy(running = false)
                }
            }
    }

    CompositionLocalProvider(LocalContentColor provides Chrome.fg) {
        Column(
            modifier
                .fillMaxSize()
                .background(Chrome.bg)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Row(Modifier.padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = "Close search" },
                    contentAlignment = Alignment.Center,
                ) { Icon(CloseIcon, contentDescription = null, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.size(8.dp))
                SearchField(
                    query,
                    onChange = { query = it },
                    onSearch = { submits.trySend(query); keyboard?.hide() },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
            }
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                if (run.running) {
                    LinearProgressIndicator(Modifier.fillMaxSize(), color = Chrome.fg, trackColor = Chrome.track)
                }
            }
            searchStatus(run.query, run.hits.size, run.running)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Chrome.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }
            Results(run.hits, onPick)
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onSearch: () -> Unit, modifier: Modifier) {
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = Chrome.fg)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.semantics { contentDescription = "Search in book" },
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(Chrome.fg),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        decorationBox = { inner ->
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .background(Chrome.surface, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text("Search in book", style = style, color = Chrome.muted)
                inner()
            }
        },
    )
}

@Composable
private fun Results(hits: List<SearchHit>, onPick: (SearchHit) -> Unit) {
    val sections = remember(hits) { groupByChapter(hits) }
    LazyColumn(Modifier.fillMaxSize()) {
        sections.forEach { section ->
            section.title?.let { title ->
                item(contentType = "header") {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodySmall,
                        color = Chrome.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
            }
            items(section.hits, contentType = { "hit" }) { hit -> HitRow(hit) { onPick(hit) } }
        }
    }
}

@Composable
private fun HitRow(hit: SearchHit, onClick: () -> Unit) {
    val text = remember(hit) {
        val s = snippet(hit)
        buildAnnotatedString {
            withStyle(SpanStyle(color = Chrome.muted)) { append(s.before) }
            withStyle(SpanStyle(color = Chrome.fg, fontWeight = FontWeight.SemiBold)) { append(s.match) }
            withStyle(SpanStyle(color = Chrome.muted)) { append(s.after) }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(role = Role.Button, onClickLabel = "Go to result", onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        percentLabel(hit.totalProgression)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Chrome.muted, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

/** X on the 24-unit, 1.7-stroke grid of ui/icons/PageOsIcons. */
private val CloseIcon: ImageVector = ImageVector.Builder("close", 24.dp, 24.dp, 24f, 24f).path(
    stroke = SolidColor(Color.Black),
    strokeLineWidth = 1.7f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
) {
    moveTo(6f, 6f); lineTo(18f, 18f)
    moveTo(18f, 6f); lineTo(6f, 18f)
}.build()

@Preview(widthDp = 380, heightDp = 640)
@Composable
private fun SearchPreview() = PageOsTheme(dark = true) {
    fun hit(ch: String, before: String, after: String, p: Double) = SearchHit(
        TextAnchor(BookLocation("ch.xhtml", 0.1), "pond", before, after), ch, p,
    )
    val hits = listOf(
        hit("The Ponds", "Walden is a clear and deep green well, half a mile long; the ", " lies in the midst of a pine and oak woods.", 0.41),
        hit("The Ponds", "I have seen the ", " in winter when its surface was smooth.", 0.43),
        hit("Spring", "The thawing of the ", " begins on the north side.", 0.88),
    )
    SearchSheet(search = { flowOf(hits) }, onPick = {}, onDismiss = {})
}
