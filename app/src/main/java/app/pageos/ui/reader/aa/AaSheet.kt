package app.pageos.ui.reader.aa

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pageos.reader.LineSpacing
import app.pageos.reader.PageMargins
import app.pageos.reader.ReaderFont
import app.pageos.reader.ReaderPrefs
import app.pageos.ui.theme.PageOsTheme
import app.pageos.ui.theme.PageTheme

/**
 * Content of the reader's "Aa" display sheet (canvas: Display sheet). The host supplies the
 * ModalBottomSheet (#161616, 24dp top corners, `dragHandle = null`); this draws its own handle.
 */
@Composable
fun AaSheet(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val vm: AaViewModel = hiltViewModel()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    AaSheetContent(
        prefs = prefs,
        onDone = onDismiss,
        onUpdate = vm::update,
        onBrightness = vm::setBrightness,
        modifier = modifier,
    )
}

/** Stateless sheet. [onUpdate] transforms the stored prefs; [onBrightness] may be called every drag frame. */
@Composable
fun AaSheetContent(
    prefs: ReaderPrefs,
    onDone: () -> Unit,
    onUpdate: ((ReaderPrefs) -> ReaderPrefs) -> Unit,
    onBrightness: (Float?) -> Unit,
    modifier: Modifier = Modifier,
) = CompositionLocalProvider(LocalContentColor provides Chrome.fg) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Header(onDone)
        FontGroup(prefs.font) { f -> onUpdate { it.copy(font = f) } }
        SizeGroup(prefs.fontScale) { s -> onUpdate { it.copy(fontScale = s) } }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Group("Line spacing", Modifier.weight(1f)) {
                Segmented(
                    LineSpacing.entries, prefs.lineSpacing, { v -> onUpdate { it.copy(lineSpacing = v) } },
                    height = 36.dp, description = { it.description() },
                ) { v, c -> Text(v.label(), fontSize = 13.sp, color = c) }
            }
            Group("Margins", Modifier.weight(1f)) {
                Segmented(
                    PageMargins.entries, prefs.margins, { v -> onUpdate { it.copy(margins = v) } },
                    height = 36.dp, description = { it.description() },
                ) { v, c -> Text(v.label(), fontSize = 13.sp, color = c) }
            }
        }
        JustifyRow(prefs.justify) { j -> onUpdate { it.copy(justify = j) } }
        Group("Page") {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceEvenly) {
                PageTheme.entries.forEach { t ->
                    ThemeSwatch(t, t == prefs.theme, onClick = { onUpdate { it.copy(theme = t) } })
                }
            }
        }
        BrightnessGroup(prefs.brightness, onBrightness)
    }
}

@Composable
private fun Header(onDone: () -> Unit) = Column {
    Box(
        Modifier
            .padding(top = 8.dp)
            .align(Alignment.CenterHorizontally)
            .size(36.dp, 4.dp)
            .background(HandleColor, RoundedCornerShape(2.dp)),
    )
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Display", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = "Close display settings", onClick = onDone),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text("Done", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun FontGroup(selected: ReaderFont, onSelect: (ReaderFont) -> Unit) = Group("Font") {
    val assets = LocalContext.current.assets
    val families = remember(assets) {
        ReaderFont.entries.associateWith { FontFamily(Font(it.regularAsset, assets)) }
    }
    Segmented(
        ReaderFont.entries, selected, onSelect,
        height = 40.dp, description = { "${it.label} font" },
    ) { f, c -> Text(f.label, fontFamily = families[f], fontSize = 15.sp, color = c, maxLines = 1) }
}

@Composable
private fun SizeGroup(committed: Double, onScale: (Double) -> Unit) {
    // While dragging, the slider shows a local value; it's written once on release (the engine re-paginates).
    var drag by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(committed) { drag = null }
    val shown = drag ?: committed
    val step = { delta: Double ->
        drag = null
        val next = stepScale(committed, delta)
        if (next != committed) onScale(next)
    }
    Group("Size", trailing = { GroupLabel(sizePercentLabel(shown), Chrome.fg) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SizeButton("A", 14, "Smaller text", enabled = committed > ReaderPrefs.MIN_FONT_SCALE) { step(-SCALE_BUTTON_STEP) }
            ThinSlider(
                value = shown.toFloat(),
                onValueChange = { drag = snapScale(it.toDouble()) },
                onValueChangeFinished = {
                    drag?.let { if (it == committed) drag = null else onScale(it) }
                },
                valueRange = ReaderPrefs.MIN_FONT_SCALE.toFloat()..ReaderPrefs.MAX_FONT_SCALE.toFloat(),
                steps = sliderSteps(ReaderPrefs.MIN_FONT_SCALE, ReaderPrefs.MAX_FONT_SCALE, SCALE_SLIDER_STEP),
                description = "Text size",
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            SizeButton("A", 21, "Larger text", enabled = committed < ReaderPrefs.MAX_FONT_SCALE) { step(SCALE_BUTTON_STEP) }
        }
    }
}

@Composable
private fun SizeButton(text: String, sizeSp: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = sizeSp.sp, color = if (enabled) Chrome.fg else Chrome.muted)
    }
}

@Composable
private fun JustifyRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Justify", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Chrome.fg,
                checkedThumbColor = Chrome.bg,
                checkedBorderColor = Color.Transparent,
                uncheckedTrackColor = Chrome.line,
                uncheckedThumbColor = Chrome.fg,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun BrightnessGroup(committed: Float?, onBrightness: (Float?) -> Unit) {
    val auto = committed == null
    var lastManual by rememberSaveable { mutableStateOf(0.5f) }
    // Writes happen every drag frame (conflated in the VM); the local value hides the lag until it lands.
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(committed) {
        committed?.let { lastManual = it }
        if (committed == null || committed == drag) drag = null
    }
    Group(
        "Brightness",
        trailing = {
            AutoChip(auto) { on ->
                drag = null
                onBrightness(if (on) null else lastManual)
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(SunSmall, contentDescription = null, tint = Chrome.muted, modifier = Modifier.size(18.dp))
            ThinSlider(
                value = drag ?: committed ?: lastManual,
                onValueChange = { drag = it; onBrightness(it) },
                valueRange = MIN_BRIGHTNESS..1f,
                description = "Brightness",
                fill = if (auto && drag == null) Chrome.muted else Chrome.fg,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Icon(SunLarge, contentDescription = null, tint = Chrome.muted, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun AutoChip(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .height(44.dp)
            .toggleable(value = on, role = Role.Checkbox, onValueChange = onChange)
            .semantics { contentDescription = "Automatic brightness" },
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(9.dp)
        Text(
            "Auto",
            style = MaterialTheme.typography.labelLarge,
            color = if (on) Chrome.fg else Chrome.muted,
            modifier = Modifier
                .clip(shape)
                .background(if (on) Chrome.selected else Color.Transparent)
                .border(BorderStroke(1.dp, if (on) Color.Transparent else Chrome.line), shape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Preview(widthDp = 380, backgroundColor = 0xFF161616, showBackground = true)
@Composable
private fun AaSheetPreview() = PageOsTheme(dark = true) {
    var prefs by remember { mutableStateOf(ReaderPrefs(brightness = 0.6f)) }
    AaSheetContent(
        prefs = prefs,
        onDone = {},
        onUpdate = { prefs = it(prefs) },
        onBrightness = { prefs = prefs.copy(brightness = it) },
        modifier = Modifier.background(Chrome.surface),
    )
}
