package app.pageos.data.sync

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import app.pageos.data.db.PageOsDatabase
import app.pageos.data.importer.BookImporter
import app.pageos.data.importer.ImportResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * PageOS's side of sync, used by [SyncProvider] (Focus Protocol carries the rows between phone
 * and Mac). [changes] lists what changed here; [apply] takes the other device's rows, newer
 * wins. A new book's file must be in [incoming] first (FP downloads it from the Mac).
 */
@Singleton
class SyncStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: PageOsDatabase,
    private val importer: BookImporter,
) {
    private val dao get() = db.sync()

    private val _activity = MutableStateFlow<String?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var clearing: Job? = null

    /** What sync is doing right now, for the Library ("Adding Dune from your Mac…"); null: nothing. */
    val activity: StateFlow<String?> = _activity.asStateFlow()

    /** Shows [text] (null hides it); it clears itself after two minutes if nothing follows. */
    fun show(text: String?) {
        _activity.value = text
        clearing?.cancel()
        if (text != null) clearing = scope.launch { delay(120_000); _activity.value = null }
    }

    /** Book files waiting to be imported by the next [apply], named <hash>.epub. */
    val incoming: File get() = File(context.cacheDir, "sync-in").apply { mkdirs() }

    /** This device's copy of a book, by file hash. */
    suspend fun bookFile(hash: String): File? = dao.book(hash)?.filePath?.let(::File)?.takeIf { it.exists() }

    suspend fun changes(since: Long): SyncChanges {
        val now = System.currentTimeMillis()
        val books = dao.booksSince(since).map {
            SyncBook(
                fileHash = it.fileHash, title = it.title, author = it.author, addedAt = it.addedAt,
                lastOpenedAt = it.lastOpenedAt, progress = it.progress, lastLocator = it.lastLocator,
                status = it.status.name, language = it.language, updatedAt = it.updatedAt,
            )
        }.toMutableList()
        val bookmarks = dao.bookmarksSince(since).map {
            SyncBookmark(it.uid, it.fileHash, it.locator, it.chapterTitle, it.createdAt, it.updatedAt)
        }.toMutableList()
        val highlights = dao.highlightsSince(since).map {
            SyncHighlight(it.uid, it.fileHash, it.locator, it.text, it.color, it.note, it.createdAt, it.updatedAt)
        }.toMutableList()
        val sessions = dao.sessionsSince(since).map {
            SyncSession(it.uid, it.fileHash, it.startedAt, it.endedAt, it.pagesTurned, it.positionsRead, it.updatedAt)
        }
        for (t in dao.tombstonesSince(since)) when (t.kind) {
            "book" -> books += SyncBook(fileHash = t.key, updatedAt = t.at, deleted = 1)
            "bookmark" -> bookmarks += SyncBookmark(uid = t.key, fileHash = t.bookHash, updatedAt = t.at, deleted = 1)
            "highlight" -> highlights += SyncHighlight(uid = t.key, fileHash = t.bookHash, updatedAt = t.at, deleted = 1)
        }
        return SyncChanges(now, dao.hashes(), SyncPayload(books, bookmarks, highlights, sessions))
    }

    suspend fun apply(payload: SyncPayload): SyncApplied {
        val missing = linkedSetOf<String>()
        // New books first, outside the transaction (parsing and copying the file takes a while).
        val imported = mutableSetOf<String>()
        for (b in payload.books) {
            if (b.deleted == 1 || dao.book(b.fileHash) != null) continue
            val gone = dao.tombstone("book", b.fileHash)
            if (gone != null && gone.at >= b.updatedAt) continue
            val file = File(incoming, "${b.fileHash}.epub")
            if (!file.exists()) { missing += b.fileHash; continue }
            show("Adding ${b.title ?: "a book"} from your Mac…")
            when (val r = importer.import(Uri.fromFile(file))) {
                is ImportResult.Added -> if (r.book.fileHash == b.fileHash) imported += b.fileHash else missing += b.fileHash
                is ImportResult.Duplicate -> imported += b.fileHash
                is ImportResult.Invalid -> missing += b.fileHash
            }
            file.delete()
        }

        var applied = 0
        val removedFiles = mutableListOf<File>()
        db.withTransaction {
            dao.setApplying(1)
            try {
                for (b in payload.books) {
                    val here = dao.book(b.fileHash)
                    if (b.deleted == 1) {
                        if (here != null && here.updatedAt < b.updatedAt) {
                            removedFiles += File(here.filePath)
                            here.coverPath?.let { removedFiles += File(it) }
                            dao.deleteBook(b.fileHash)
                        }
                        if (here == null || here.updatedAt < b.updatedAt) {
                            putTombstoneIfNewer("book", b.fileHash, b.fileHash, b.updatedAt)
                            applied++
                        }
                        continue
                    }
                    if (here == null) continue
                    if (b.fileHash !in imported && here.updatedAt >= b.updatedAt) continue
                    dao.updateBook(
                        b.fileHash, b.title ?: here.title, b.author, b.addedAt ?: here.addedAt, b.lastOpenedAt,
                        b.progress ?: here.progress, b.lastLocator, b.status ?: here.status.name, b.language, b.updatedAt,
                    )
                    applied++
                }

                // A child of a book that isn't here: skipped if the book was deleted here, else
                // the book is missing (its file hasn't arrived) and the rows come again later.
                suspend fun bookId(hash: String?): String? {
                    if (hash == null) return null
                    dao.book(hash)?.let { return it.id }
                    if (dao.tombstone("book", hash) == null) missing += hash
                    return null
                }

                for (m in payload.bookmarks) {
                    val here = dao.bookmark(m.uid)
                    if (m.deleted == 1) {
                        if (here != null && here.updatedAt < m.updatedAt) dao.deleteBookmark(m.uid)
                        if (here == null || here.updatedAt < m.updatedAt) {
                            putTombstoneIfNewer("bookmark", m.uid, m.fileHash, m.updatedAt)
                            applied++
                        }
                        continue
                    }
                    if (here != null && here.updatedAt >= m.updatedAt) continue
                    if (here == null && (dao.tombstone("bookmark", m.uid)?.at ?: -1) >= m.updatedAt) continue
                    val id = bookId(m.fileHash) ?: continue
                    dao.putBookmark(m.uid, id, m.locator ?: continue, m.chapterTitle, m.createdAt ?: m.updatedAt, m.updatedAt)
                    applied++
                }

                for (h in payload.highlights) {
                    val here = dao.highlight(h.uid)
                    if (h.deleted == 1) {
                        if (here != null && here.updatedAt < h.updatedAt) dao.deleteHighlight(h.uid)
                        if (here == null || here.updatedAt < h.updatedAt) {
                            putTombstoneIfNewer("highlight", h.uid, h.fileHash, h.updatedAt)
                            applied++
                        }
                        continue
                    }
                    if (here != null && here.updatedAt >= h.updatedAt) continue
                    if (here == null && (dao.tombstone("highlight", h.uid)?.at ?: -1) >= h.updatedAt) continue
                    val id = bookId(h.fileHash) ?: continue
                    dao.putHighlight(
                        h.uid, id, h.locator ?: continue, h.text ?: "", h.color ?: 0, h.note,
                        h.createdAt ?: h.updatedAt, h.updatedAt,
                    )
                    applied++
                }

                for (s in payload.sessions) {
                    if (dao.session(s.uid) != null) continue
                    val id = bookId(s.fileHash) ?: continue
                    dao.putSession(id, s.startedAt, s.endedAt, s.pagesTurned, s.positionsRead, s.uid, s.updatedAt)
                    applied++
                }
            } finally {
                dao.setApplying(0)
            }
        }
        removedFiles.forEach { it.delete() }
        show(null)
        return SyncApplied(applied, missing.toList())
    }

    private suspend fun putTombstoneIfNewer(kind: String, key: String, bookHash: String?, at: Long) {
        val old = dao.tombstone(kind, key)
        if (old == null || old.at < at) dao.putTombstone(kind, key, bookHash ?: old?.bookHash, at)
    }
}
