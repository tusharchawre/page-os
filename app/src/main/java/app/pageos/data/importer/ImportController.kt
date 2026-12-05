package app.pageos.data.importer

import android.net.Uri
import app.pageos.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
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
    private val _results = MutableSharedFlow<ImportResult>(extraBufferCapacity = 16)
    val results: SharedFlow<ImportResult> = _results

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            for (uri in uris) _results.emit(importer.import(uri))
        }
    }
}
