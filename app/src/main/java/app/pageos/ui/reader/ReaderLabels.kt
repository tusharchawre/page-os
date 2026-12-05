package app.pageos.ui.reader

import kotlin.math.floor

/** Book progress for the footer and overlay, e.g. "34%". Null when the engine doesn't know it yet. */
fun percentLabel(totalProgression: Double?): String? =
    totalProgression?.let { "${floor(it.coerceIn(0.0, 1.0) * 100).toInt()}%" }

/** "Chapter title · 34%", dropping whichever part is missing. */
fun overlayFooterLabel(chapterTitle: String?, totalProgression: Double?): String =
    listOfNotNull(chapterTitle?.takeIf { it.isNotBlank() }, percentLabel(totalProgression)).joinToString(" · ")
