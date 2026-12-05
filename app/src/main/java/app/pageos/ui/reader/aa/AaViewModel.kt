package app.pageos.ui.reader.aa

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pageos.data.prefs.ReaderPrefsRepository
import app.pageos.reader.ReaderPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The Aa sheet only writes prefs; the reader ViewModel pushes them to the engine, so the page updates live. */
@HiltViewModel
class AaViewModel @Inject constructor(private val repo: ReaderPrefsRepository) : ViewModel() {
    val prefs: StateFlow<ReaderPrefs> =
        repo.prefs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderPrefs())

    /** Brightness changes on every drag frame; conflated so only the latest value is written, in order. */
    private val brightness = Channel<Float?>(Channel.CONFLATED)

    init {
        viewModelScope.launch { for (b in brightness) repo.update { it.copy(brightness = b) } }
    }

    fun update(transform: (ReaderPrefs) -> ReaderPrefs) {
        viewModelScope.launch { repo.update(transform) }
    }

    fun setBrightness(value: Float?) {
        brightness.trySend(value)
    }
}
