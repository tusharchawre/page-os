package app.pageos.ui.reader.define

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pageos.data.dictionary.DictionaryRepository
import app.pageos.data.dictionary.Lookup
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Looks up one word; created per word via [Factory] (DefineSheet keys the ViewModel by word). */
@HiltViewModel(assistedFactory = DefineViewModel.Factory::class)
class DefineViewModel @AssistedInject constructor(
    @Assisted val word: String,
    private val repo: DictionaryRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<Lookup?>(null)
    /** Null while loading. */
    val state: StateFlow<Lookup?> = _state.asStateFlow()

    init { load() }

    fun retry() = load()

    private fun load() {
        _state.value = null
        viewModelScope.launch { _state.value = repo.lookup(word) }
    }

    @AssistedFactory
    interface Factory {
        fun create(word: String): DefineViewModel
    }
}
