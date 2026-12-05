package app.pageos.data

import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import kotlin.math.floor

/** The small line under a cover on the shelf: "New", "62%" or "Finished". */
fun BookEntity.shelfLabel(): String = when {
    status == ReadingStatus.FINISHED -> "Finished"
    progress <= 0.0 -> "New"
    else -> "${floor(progress * 100).toInt().coerceIn(1, 99)}%"
}
