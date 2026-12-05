package app.pageos.ui.reader.define

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pageos.data.dictionary.DictionaryEntry
import app.pageos.data.dictionary.Lookup
import app.pageos.data.dictionary.Meaning
import app.pageos.data.dictionary.Sense
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.PageOsTheme

private val Chrome = DarkChrome
private val HandleColor = Color(0xFF3A3A3A)
private const val MAX_SENSES = 3

/**
 * Content of the Define bottom sheet. Host: ModalBottomSheet, container #161616, 24dp top corners,
 * `dragHandle = null` (the handle is drawn here).
 */
@Composable
fun DefineSheet(word: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val vm = hiltViewModel<DefineViewModel, DefineViewModel.Factory>(key = "define:$word") { it.create(word) }
    val state by vm.state.collectAsStateWithLifecycle()
    DefineContent(word, state, onDismiss, onRetry = vm::retry, modifier)
}

/** Stateless; [state] null = loading. */
@Composable
fun DefineContent(
    word: String,
    state: Lookup?,
    onDone: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) = CompositionLocalProvider(LocalContentColor provides Chrome.fg) {
    val context = LocalContext.current
    val literata = remember(context) { FontFamily(Font("fonts/literata.ttf", context.assets)) }
    val entry = (state as? Lookup.Found)?.entry
    Column(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Box(
            Modifier
                .padding(top = 8.dp)
                .align(Alignment.CenterHorizontally)
                .size(36.dp, 4.dp)
                .background(HandleColor, RoundedCornerShape(2.dp)),
        )
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
            Text(entry?.word ?: word, fontFamily = literata, fontSize = 24.sp, modifier = Modifier.weight(1f, fill = false))
            entry?.phonetic?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Chrome.muted, modifier = Modifier.padding(start = 10.dp, bottom = 3.dp))
            }
        }
        Box(Modifier.padding(vertical = 16.dp).heightIn(min = 72.dp)) {
            when (state) {
                null -> LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = Chrome.fg, trackColor = Chrome.track,
                )
                is Lookup.Found -> Meanings(state.entry.meanings)
                Lookup.NotFound, Lookup.Offline -> Message(
                    "No definition found",
                    if (state == Lookup.Offline) "You're offline, so the dictionary couldn't be reached." else null,
                )
                is Lookup.Failed -> Message("Couldn't load the definition", state.message)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SheetButton("Look up in another app", outlined = true, Modifier.weight(1f)) { lookUpElsewhere(context, word) }
            if (state is Lookup.Failed) SheetButton("Retry", outlined = true, onClick = onRetry)
            SheetButton("Done", outlined = false, onClick = onDone)
        }
    }
}

@Composable
private fun Meanings(meanings: List<Meaning>) {
    Column(
        Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        meanings.forEach { m ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(m.partOfSpeech, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Chrome.muted)
                m.senses.take(MAX_SENSES).forEachIndexed { i, s ->
                    Row {
                        Text("${i + 1}.", style = MaterialTheme.typography.bodyLarge, color = Chrome.muted, modifier = Modifier.padding(end = 8.dp))
                        Column {
                            Text(s.definition, style = MaterialTheme.typography.bodyLarge)
                            s.example?.let {
                                Text("“$it”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Chrome.muted, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(title: String, detail: String?) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Chrome.muted) }
}

@Composable
private fun SheetButton(label: String, outlined: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .clip(shape)
            .then(if (outlined) Modifier.border(1.dp, Chrome.line, shape) else Modifier.background(Chrome.fg))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (outlined) Chrome.fg else Chrome.bg,
            maxLines = 1,
        )
    }
}

/** Hands the word to any app that handles "process text" (dictionaries, translators) via a chooser. */
private fun lookUpElsewhere(context: Context, word: String) {
    val intent = Intent(Intent.ACTION_PROCESS_TEXT)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_PROCESS_TEXT, word)
        .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    try {
        context.startActivity(Intent.createChooser(intent, "Look up “$word”").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

@Preview(widthDp = 380, backgroundColor = 0xFF161616, showBackground = true)
@Composable
private fun DefinePreview() = PageOsTheme(dark = true) {
    val entry = DictionaryEntry(
        "solitude", "/ˈsɒlɪtjuːd/",
        listOf(
            Meaning(
                "noun",
                listOf(
                    Sense("The state of being alone.", "I find it wholesome to be alone the greater part of the time."),
                    Sense("A lonely or secluded place.", null),
                ),
            ),
        ),
    )
    DefineContent("solitude", Lookup.Found(entry), onDone = {}, onRetry = {})
}
