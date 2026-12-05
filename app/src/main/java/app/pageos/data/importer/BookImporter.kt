package app.pageos.data.importer

import android.net.Uri
import app.pageos.data.db.BookEntity

sealed interface ImportResult {
    data class Added(val book: BookEntity) : ImportResult
    /** Same file (SHA-256) is already on the shelf. */
    data class Duplicate(val book: BookEntity) : ImportResult
    /** Not a readable EPUB. Nothing was left behind on disk or in the DB. */
    data class Invalid(val displayName: String?) : ImportResult
}

/** Copies one EPUB into app storage, parses it and adds it to the shelf. Never call on the main thread. */
interface BookImporter {
    suspend fun import(uri: Uri): ImportResult
}
