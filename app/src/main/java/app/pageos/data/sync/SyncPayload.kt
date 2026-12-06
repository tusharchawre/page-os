package app.pageos.data.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// The rows PageOS shares with Focus Protocol, in the JSON both PageOS apps (Android and Mac)
// and FP's src/sync/reading.ts use. Rows carry `updatedAt` (when they changed on the device
// that changed them; the newer wins) and `deleted = 1` for deletes. Books match by file hash.

@Serializable
data class SyncBook(
    val fileHash: String,
    val title: String? = null,
    val author: String? = null,
    val addedAt: Long? = null,
    val lastOpenedAt: Long? = null,
    val progress: Double? = null,
    val lastLocator: String? = null,
    val status: String? = null,
    val language: String? = null,
    val updatedAt: Long,
    val deleted: Int = 0,
)

@Serializable
data class SyncBookmark(
    val uid: String,
    val fileHash: String? = null,
    val locator: String? = null,
    val chapterTitle: String? = null,
    val createdAt: Long? = null,
    val updatedAt: Long,
    val deleted: Int = 0,
)

@Serializable
data class SyncHighlight(
    val uid: String,
    val fileHash: String? = null,
    val locator: String? = null,
    val text: String? = null,
    val color: Int? = null,
    val note: String? = null,
    val createdAt: Long? = null,
    val updatedAt: Long,
    val deleted: Int = 0,
)

@Serializable
data class SyncSession(
    val uid: String,
    val fileHash: String,
    val startedAt: Long,
    val endedAt: Long,
    val pagesTurned: Int = 0,
    val positionsRead: Int = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class SyncPayload(
    val books: List<SyncBook> = emptyList(),
    val bookmarks: List<SyncBookmark> = emptyList(),
    val highlights: List<SyncHighlight> = emptyList(),
    val sessions: List<SyncSession> = emptyList(),
)

/** What "changes" answers: the rows changed since a time, this device's time now, its book hashes. */
@Serializable
data class SyncChanges(val now: Long, val hashes: List<String>, val payload: SyncPayload)

/** What "apply" answers: books it couldn't take yet (their file hasn't arrived). */
@Serializable
data class SyncApplied(val applied: Int, val missing: List<String>)

val syncJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
