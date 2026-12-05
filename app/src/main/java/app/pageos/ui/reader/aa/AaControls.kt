package app.pageos.ui.reader.aa

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pageos.ui.theme.DarkChrome
import app.pageos.ui.theme.PageTheme

/** The sheet is always dark chrome (#161616), whatever the system mode. */
internal val Chrome = DarkChrome
internal val HandleColor = Color(0xFF3A3A3A)

private val TouchHeight = 44.dp

/**
 * Canvas segmented control: #0A0A0A container (3dp padding, 12dp radius), selected segment #2E2E2E (9dp radius).
 * Drawn at [height] but laid out 44dp tall so every segment is a full touch target.
 */
@Composable
internal fun <T> Segmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    height: Dp,
    description: (T) -> String,
    modifier: Modifier = Modifier,
    label: @Composable (option: T, color: Color) -> Unit,
) {
    val rowHeight = maxOf(height, TouchHeight)
    Row(
        modifier
            .height(rowHeight)
            .drawBehind {
                val inset = (rowHeight - height).toPx() / 2
                drawRoundRect(
                    Chrome.bg,
                    topLeft = Offset(0f, inset),
                    size = Size(size.width, height.toPx()),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                )
            }
            .padding(horizontal = 3.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(
                        selected = isSelected,
                        onClick = { onSelect(option) },
                        role = Role.RadioButton,
                        interactionSource = null,
                        indication = null,
                    )
                    .semantics { contentDescription = description(option) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(height - 6.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isSelected) Chrome.selected else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) { label(option, if (isSelected) Chrome.fg else Chrome.muted) }
            }
        }
    }
}

/** 2dp #333333 track with fg fill and a 16dp fg knob. [fill] dims the fill (e.g. brightness on Auto). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    description: String,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    fill: Color = Chrome.fg,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.semantics { contentDescription = description },
        onValueChangeFinished = onValueChangeFinished,
        steps = steps,
        valueRange = valueRange,
        thumb = { Box(Modifier.size(16.dp).background(fill, CircleShape)) },
        track = { state -> ThinTrack(state, fill) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThinTrack(state: SliderState, fill: Color) {
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        val range = state.valueRange
        val fraction = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val y = size.height / 2
        val w = size.height
        drawLine(Chrome.line, Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
        drawLine(fill, Offset(0f, y), Offset(size.width * fraction, y), w, StrokeCap.Round)
    }
}

/** 44dp page-colour circle, 1dp #333333 ring; selected adds a 3dp fg ring outside a 2dp gap. */
@Composable
internal fun ThemeSwatch(theme: PageTheme, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(54.dp)) {
            val r = 22.dp.toPx()
            drawCircle(theme.bg, r)
            drawCircle(Chrome.line, r - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            if (selected) drawCircle(Chrome.fg, r + 3.5.dp.toPx(), style = Stroke(3.dp.toPx()))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            theme.name,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Chrome.fg else Chrome.muted,
        )
    }
}

@Composable
internal fun Group(label: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            GroupLabel(label)
            trailing()
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
internal fun GroupLabel(text: String, color: Color = Chrome.muted) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
