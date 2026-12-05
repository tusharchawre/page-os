package app.pageos.data

import app.pageos.data.db.ReadingSessionEntity
import app.pageos.reader.PageInfo
import kotlin.math.roundToInt

const val FALLBACK_MINUTES_PER_PAGE = 1.2
private const val MIN_MINUTES_PER_PAGE = 0.2
private const val MAX_MINUTES_PER_PAGE = 5.0

/** Reading speed from this book's recent sessions, else from all books', else a typical 1.2 min/page. */
fun minutesPerPage(bookSessions: List<ReadingSessionEntity>, allSessions: List<ReadingSessionEntity>): Double =
    (rate(bookSessions) ?: rate(allSessions) ?: FALLBACK_MINUTES_PER_PAGE)
        .coerceIn(MIN_MINUTES_PER_PAGE, MAX_MINUTES_PER_PAGE)

private fun rate(sessions: List<ReadingSessionEntity>): Double? {
    val pages = sessions.sumOf { it.pagesTurned }
    if (pages <= 0) return null
    return sessions.sumOf { it.endedAt - it.startedAt } / 60_000.0 / pages
}

/** Minutes to finish the chapter: pages after this one × speed. */
fun minutesLeftInChapter(page: PageInfo, minutesPerPage: Double): Double =
    (page.count - page.index - 1).coerceAtLeast(0) * minutesPerPage

/** "12 min left" + [suffix], or "Less than a minute left". */
fun timeLeftLabel(minutes: Double, suffix: String = ""): String =
    if (minutes < 1.0) "Less than a minute left" else "${minutes.roundToInt()} min left$suffix"
