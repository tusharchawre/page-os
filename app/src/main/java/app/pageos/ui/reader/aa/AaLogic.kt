package app.pageos.ui.reader.aa

import app.pageos.reader.LineSpacing
import app.pageos.reader.PageMargins
import app.pageos.reader.ReaderPrefs
import kotlin.math.roundToInt

/** Slider increment for text size; the A buttons step by [SCALE_BUTTON_STEP]. */
internal const val SCALE_SLIDER_STEP = 0.05
internal const val SCALE_BUTTON_STEP = 0.1
internal const val MIN_BRIGHTNESS = 0.05f

/** "100%" at the engine's default size; other sizes relative to it. */
internal fun sizePercentLabel(scale: Double): String =
    "${(scale / ReaderPrefs.DEFAULT_FONT_SCALE * 100).roundToInt()}%"

/** Clamped and snapped to the slider's 0.05 grid, so buttons and slider land on the same values. */
internal fun snapScale(scale: Double): Double =
    ReaderPrefs.clampScale((scale / SCALE_SLIDER_STEP).roundToInt() * SCALE_SLIDER_STEP)
        .let { (it * 100).roundToInt() / 100.0 }

internal fun stepScale(scale: Double, delta: Double): Double = snapScale(scale + delta)

/** Material Slider `steps` = interior stops between the ends. */
internal fun sliderSteps(min: Double, max: Double, step: Double): Int =
    ((max - min) / step).roundToInt() - 1

internal fun LineSpacing.label(): String = value.toString()
internal fun LineSpacing.description(): String = "${name} line spacing"

internal fun PageMargins.label(): String = when (this) {
    PageMargins.Narrow -> "S"
    PageMargins.Normal -> "M"
    PageMargins.Wide -> "L"
}

internal fun PageMargins.description(): String = "$name margins"
