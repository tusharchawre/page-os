package app.pageos.ui.reader.search

import app.pageos.reader.SearchHit

internal const val MIN_QUERY = 2
private const val BEFORE_CHARS = 60
private const val AFTER_CHARS = 140

/** Consecutive hits under one chapter heading; order is kept (a chapter seen twice gets two sections). */
internal data class HitSection(val title: String?, val hits: List<SearchHit>)

internal fun groupByChapter(hits: List<SearchHit>): List<HitSection> {
    val out = mutableListOf<HitSection>()
    for (hit in hits) {
        val title = hit.chapterTitle?.trim()?.takeIf(String::isNotEmpty)
        val last = out.lastOrNull()
        if (last != null && last.title == title) out[out.lastIndex] = last.copy(hits = last.hits + hit)
        else out += HitSection(title, listOf(hit))
    }
    return out
}

internal data class Snippet(val before: String, val match: String, val after: String)

/** Whitespace collapsed; context cut at word boundaries with "…" where text was dropped. */
internal fun snippet(hit: SearchHit): Snippet {
    val a = hit.anchor
    val before = a.before.orEmpty().collapse()
    val after = a.after.orEmpty().collapse()
    val b = if (before.length <= BEFORE_CHARS) before else {
        val cut = before.takeLast(BEFORE_CHARS)
        "…" + cut.substring(cut.indexOf(' ').let { if (it in 0 until cut.length - 1) it + 1 else 0 })
    }
    val f = if (after.length <= AFTER_CHARS) after else {
        val cut = after.take(AFTER_CHARS)
        cut.substring(0, cut.lastIndexOf(' ').takeIf { it > 0 } ?: cut.length).trimEnd() + "…"
    }
    return Snippet(b, a.highlight.collapse(), f)
}

/** Status line under the field; null before anything was searched. */
internal fun searchStatus(query: String, count: Int, running: Boolean): String? = when {
    query.length < MIN_QUERY -> null
    count == 0 && !running -> "No results for “$query”"
    else -> if (count == 1) "1 result" else "$count results"
}

/** Keeps a leading/trailing space if there was any, so the joined snippet reads naturally. */
private fun String.collapse(): String {
    if (isEmpty()) return this
    val inner = trim().replace(Regex("\\s+"), " ")
    val lead = if (first().isWhitespace() && inner.isNotEmpty()) " " else ""
    val trail = if (last().isWhitespace() && inner.isNotEmpty()) " " else ""
    return lead + inner + trail
}
