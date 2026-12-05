package app.pageos.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pageos.data.BookRepository
import app.pageos.data.db.BookEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface LibraryState {
    data object Loading : LibraryState
    data object Empty : LibraryState
    data class Shelf(val books: List<BookEntity>) : LibraryState
}

@HiltViewModel
class LibraryViewModel @Inject constructor(repo: BookRepository) : ViewModel() {
    val state: StateFlow<LibraryState> = repo.observeShelf()
        .map { if (it.isEmpty()) LibraryState.Empty else LibraryState.Shelf(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState.Loading)
}
