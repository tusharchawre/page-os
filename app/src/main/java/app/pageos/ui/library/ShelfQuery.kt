package app.pageos.ui.library

import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus

enum class ShelfSort(val label: String) { Recent("Recent"), Title("Title"), Author("Author") }

enum class ShelfFilter(val label: String, val status: ReadingStatus?) {
    All("All", null),
    Reading("Reading", ReadingStatus.READING),
    Unread("Unread", ReadingStatus.UNREAD),
    Finished("Finished", ReadingStatus.FINISHED),
}

private val leadingArticle = Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE)

/** Title as it should sort: case-insensitive, ignoring a leading "The", "A" or "An". */
fun titleSortKey(title: String): String = title.trim().replace(leadingArticle, "").lowercase()

private val byTitle = compareBy<BookEntity> { titleSortKey(it.title) }

private val comparators = mapOf(
    ShelfSort.Recent to compareBy<BookEntity, Long?>(nullsLast(reverseOrder())) { it.lastOpenedAt }
        .thenByDescending { it.addedAt },
    ShelfSort.Title to byTitle,
    ShelfSort.Author to compareBy<BookEntity, String?>(nullsLast()) { it.author?.trim()?.lowercase() }
        .then(byTitle),
)

/** The shelf grid: books matching [filter], ordered by [sort]. */
fun List<BookEntity>.query(sort: ShelfSort, filter: ShelfFilter): List<BookEntity> =
    filter { filter.status == null || it.status == filter.status }.sortedWith(comparators.getValue(sort))

/** The Continue Reading hero: the most recently opened book still being read, if any. */
fun List<BookEntity>.continueReading(): BookEntity? =
    filter { it.status == ReadingStatus.READING && it.lastOpenedAt != null }.maxByOrNull { it.lastOpenedAt!! }
