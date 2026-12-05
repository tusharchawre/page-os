package app.pageos.data.importer

import android.net.Uri
import app.pageos.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for every import source (picker, share sheet, "Open with").
 * Runs imports in the app scope and publishes results for the Library's snackbar.
 */
@Singleton
class ImportController @Inject constructor(
    private val importer: BookImporter,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** Buffered, delivered once: a result from an "Open with" import still shows if the Library starts listening after it finished. */
    private val _results = Channel<ImportResult>(Channel.BUFFERED)
    val results: Flow<ImportResult> = _results.receiveAsFlow()

    /** One import at a time, so the same file picked twice resolves to Duplicate, not a unique-key failure. */
    private val lock = Mutex()

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            for (uri in uris) _results.send(lock.withLock { importer.import(uri) })
        }
    }
}
