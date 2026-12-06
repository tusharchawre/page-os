package app.pageos.data

import app.pageos.data.db.ReadingSessionEntity
import app.pageos.reader.BookLocation

/** A session is kept only if the reader actually read: at least 5 s and one page turn. */
fun isSessionWorthKeeping(durationMs: Long, pagesTurned: Int): Boolean = durationMs >= 5_000 && pagesTurned >= 1

/** A forward move of more positions than this is a jump (contents, scrubber), not reading. */
const val MAX_POSITIONS_PER_TURN = 4

/**
 * Times one stretch of reading (resume → pause), counts page turns in it, and the Readium
 * positions read going forward (the pages Focus Protocol counts; same on phone and Mac).
 * Not thread-safe: drive it from the main thread.
 */
class ReadingSessionTracker(private val bookId: String) {
    private var startedAt: Long? = null
    private var pages = 0
    private var positions = 0
    private var last: BookLocation? = null
    private var lastPosition: Int? = null

    fun start(now: Long) {
        if (startedAt == null) { startedAt = now; pages = 0; positions = 0 }
    }

    /** Every location the engine reports; the first one (the restored page) is not a turn. */
    fun onLocation(loc: BookLocation, position: Int? = null) {
        val prev = last
        val prevPosition = lastPosition
        last = loc
        lastPosition = position
        if (startedAt == null || prev == null) return
        if (prev.href != loc.href || prev.progression != loc.progression) pages++
        if (position != null && prevPosition != null) {
            val moved = position - prevPosition
            if (moved in 1..MAX_POSITIONS_PER_TURN) positions += moved
        }
    }

    /** Ends the running session; returns it when it is worth saving. */
    fun end(now: Long): ReadingSessionEntity? {
        val start = startedAt ?: return null
        startedAt = null
        return if (isSessionWorthKeeping(now - start, pages)) {
            ReadingSessionEntity(bookId = bookId, startedAt = start, endedAt = now, pagesTurned = pages, positionsRead = positions)
        } else {
            null
        }
    }
}
