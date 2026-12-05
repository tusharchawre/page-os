package app.pageos.data.importer

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import app.pageos.data.db.BookDao
import app.pageos.data.db.BookEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.streamer.PublicationOpener
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

class ReadiumBookImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val assetRetriever: AssetRetriever,
    private val publicationOpener: PublicationOpener,
) : BookImporter {

    private class Parsed(val title: String?, val author: String?, val language: String?, val cover: Bitmap?)

    override suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val temp = File.createTempFile("import-", ".epub", context.cacheDir)
        try {
            val hash = copyHashing(uri, temp)
            bookDao.findByHash(hash)?.let { return@withContext ImportResult.Duplicate(it) }
            val parsed = parse(temp) ?: return@withContext ImportResult.Invalid(name)
            ImportResult.Added(store(temp, hash, parsed, name))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Import failed for $uri", e)
            ImportResult.Invalid(name)
        } finally {
            temp.delete()
        }
    }

    /** Streams [uri] into [dest] and returns its SHA-256 as lowercase hex. */
    private fun copyHashing(uri: Uri, dest: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open $uri")
        input.use { inp ->
            dest.outputStream().use { out ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                while (true) {
                    val n = inp.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Reads everything we need and closes the publication, so the file can be moved afterwards. */
    private suspend fun parse(file: File): Parsed? {
        val asset = assetRetriever.retrieve(file).getOrNull() ?: return null
        val publication = publicationOpener.open(asset, allowUserInteraction = false).getOrNull()
            ?: run { asset.close(); return null }
        try {
            if (publication.readingOrder.isEmpty()) return null
            val metadata = publication.metadata
            return Parsed(
                title = metadata.title?.takeIf { it.isNotBlank() },
                author = metadata.authors.mapNotNull { it.name.takeIf(String::isNotBlank) }
                    .joinToString(", ").ifEmpty { null },
                language = metadata.languages.firstOrNull(),
                cover = publication.cover(),
            )
        } finally {
            publication.close()
        }
    }

    private suspend fun store(temp: File, hash: String, parsed: Parsed, name: String?): BookEntity {
        val id = UUID.randomUUID().toString()
        val bookFile = File(context.filesDir, "books/$id.epub").apply { parentFile?.mkdirs() }
        val coverFile = File(context.filesDir, "covers/$id.jpg")
        try {
            if (!temp.renameTo(bookFile)) temp.copyTo(bookFile, overwrite = true)
            val coverPath = parsed.cover?.let { saveCover(it, coverFile); coverFile.absolutePath }
            val book = BookEntity(
                id = id,
                title = parsed.title ?: fallbackTitle(name),
                author = parsed.author,
                filePath = bookFile.absolutePath,
                coverPath = coverPath,
                fileHash = hash,
                addedAt = System.currentTimeMillis(),
                language = parsed.language,
            )
            bookDao.insert(book)
            return book
        } catch (e: Exception) {
            bookFile.delete()
            coverFile.delete()
            throw e
        }
    }

    private fun saveCover(bitmap: Bitmap, dest: File) {
        dest.parentFile?.mkdirs()
        val (w, h) = scaledSize(bitmap.width, bitmap.height, MAX_COVER_SIDE)
        val scaled = if (w == bitmap.width && h == bitmap.height) bitmap
        else Bitmap.createScaledBitmap(bitmap, w, h, true)
        dest.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        if (uri.scheme == "file") return@runCatching uri.lastPathSegment
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment

    private companion object {
        const val TAG = "BookImporter"
        const val MAX_COVER_SIDE = 1200
    }
}

/** File name without ".epub"; "Untitled" when there is nothing usable. */
internal fun fallbackTitle(displayName: String?): String =
    displayName?.removeSuffix(".epub")?.removeSuffix(".EPUB")?.trim()?.ifEmpty { null } ?: "Untitled"

/** Size that fits [w]x[h] inside a [maxSide] square, keeping aspect ratio; never upscales. */
internal fun scaledSize(w: Int, h: Int, maxSide: Int): Pair<Int, Int> {
    val longSide = max(w, h)
    if (longSide <= maxSide) return w to h
    val scale = maxSide.toFloat() / longSide
    return max(1, (w * scale).roundToInt()) to max(1, (h * scale).roundToInt())
}
