package app.pageos.ui.library

import app.pageos.data.sync.SyncStore
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pageos.data.BookRepository
import app.pageos.data.db.BookEntity
import app.pageos.data.db.ReadingStatus
import app.pageos.data.importer.ImportController
import app.pageos.data.importer.ImportResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface LibraryState {
    data object Loading : LibraryState
    data object Empty : LibraryState
    data class Shelf(
        /** Continue Reading hero; null hides it. Also stays in [books]. */
        val hero: BookEntity?,
        val books: List<BookEntity>,
        val sort: ShelfSort,
        val filter: ShelfFilter,
    ) : LibraryState
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repo: BookRepository,
    private val imports: ImportController,
    private val saved: SavedStateHandle,
    sync: SyncStore,
) : ViewModel() {
    /** "Adding Dune from your Mac…" while sync brings a book in; null otherwise. */
    val syncActivity: StateFlow<String?> = sync.activity

    private val sort = saved.getStateFlow(KEY_SORT, ShelfSort.Recent)
    private val filter = saved.getStateFlow(KEY_FILTER, ShelfFilter.All)

    val state: StateFlow<LibraryState> = combine(repo.observeShelf(), sort, filter) { books, s, f ->
        if (books.isEmpty()) LibraryState.Empty
        else LibraryState.Shelf(books.continueReading(), books.query(s, f), s, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState.Loading)

    val importResults: Flow<ImportResult> = imports.results

    fun import(uris: List<Uri>) = imports.import(uris)
    fun setSort(value: ShelfSort) { saved[KEY_SORT] = value }
    fun setFilter(value: ShelfFilter) { saved[KEY_FILTER] = value }
    fun setStatus(book: BookEntity, status: ReadingStatus) { viewModelScope.launch { repo.setStatus(book, status) } }
    fun delete(book: BookEntity) { viewModelScope.launch { repo.delete(book) } }

    private companion object {
        const val KEY_SORT = "shelf_sort"
        const val KEY_FILTER = "shelf_filter"
    }
}
