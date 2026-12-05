package app.pageos.ui.reader

import androidx.compose.ui.graphics.Color
import app.pageos.data.db.HighlightEntity
import app.pageos.reader.HighlightMark
import app.pageos.reader.TextAnchor

/**
 * Highlight colours: muted yellow, green, blue, pink that read on all four page themes.
 * Opaque ARGB, in the DB and to the engine; the engine draws them translucent itself.
 */
val HighlightColors: List<Int> = listOf(0xFFF2C94C, 0xFF6FCF97, 0xFF56CCF2, 0xFFF28CB1).map { it.toInt() }
val DefaultHighlightColor: Int = HighlightColors.first()

/** The colour at full opacity, for dots and bars on dark chrome. */
fun highlightSwatch(color: Int): Color = Color(opaque(color))

/** Same hue regardless of alpha. */
fun sameHue(a: Int, b: Int): Boolean = (a and 0xFFFFFF) == (b and 0xFFFFFF)

private fun opaque(color: Int) = color or 0xFF000000.toInt()

/** Rows the engine can draw (always opaque); rows whose anchor no longer parses are skipped. */
fun List<HighlightEntity>.toMarks(): List<HighlightMark> =
    mapNotNull { h -> TextAnchor.fromJson(h.locator)?.let { HighlightMark(h.id, it, opaque(h.color)) } }
