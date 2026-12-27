package com.ubr.library.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ubr.core.model.BookFormat
import com.ubr.database.dao.BookDao
import com.ubr.database.dao.CollectionDao
import com.ubr.database.dao.ScannedFolderDao
import com.ubr.database.entity.BookCollectionCrossRef
import com.ubr.database.entity.BookEntity
import com.ubr.database.entity.CollectionEntity
import com.ubr.database.entity.ScannedFolderEntity
import com.ubr.library.BookImportManager
import com.ubr.library.FolderScanWorker
import com.ubr.library.ImportSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LibraryFilterTab(val titleRu: String) {
    ALL("Все книги"),
    CONTINUE("Продолжить"),
    RECENT("Недавние"),
    FAVORITES("Избранное"),
    AUTHORS("Авторы"),
    SERIES("Серии")
}

enum class LibrarySortOrder(val titleRu: String) {
    LAST_OPENED("По дате открытия"),
    ADDED_DESC("Сначала новые"),
    TITLE_ASC("По названию (А–Я)"),
    AUTHOR_ASC("По автору (А–Я)")
}

data class LibraryUiState(
    val activeTab: LibraryFilterTab = LibraryFilterTab.ALL,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.LAST_OPENED,
    val selectedFormat: BookFormat? = null,
    val searchQuery: String = "",
    val isGridView: Boolean = true,
    val books: List<BookEntity> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val scannedFolders: List<ScannedFolderEntity> = emptyList(),
    val isImporting: Boolean = false,
    val lastImportBanner: String? = null
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val collectionDao: CollectionDao,
    private val scannedFolderDao: ScannedFolderDao,
    private val importManager: BookImportManager
) : ViewModel() {

    private val filterState = MutableStateFlow(FilterParams())
    private val importBanner = MutableStateFlow<String?>(null)
    private val isImporting = MutableStateFlow(false)

    val uiState: StateFlow<LibraryUiState> = combine(
        bookDao.observeAllBooks(),
        collectionDao.observeCollections(),
        scannedFolderDao.observeFolders(),
        filterState,
        combine(isImporting, importBanner) { busy, msg -> busy to msg }
    ) { allBooks, collections, folders, filter, (busy, banner) ->
        val filtered = allBooks
            .filter { book ->
                when (filter.tab) {
                    LibraryFilterTab.ALL -> true
                    LibraryFilterTab.CONTINUE -> book.progressPercent > 0f && !book.isFinished
                    LibraryFilterTab.RECENT -> book.lastOpenedAt != null
                    LibraryFilterTab.FAVORITES -> book.isFavorite
                    LibraryFilterTab.AUTHORS -> book.authorsDisplay.isNotBlank()
                    LibraryFilterTab.SERIES -> !book.seriesName.isNullOrBlank()
                }
            }
            .filter { book -> filter.format == null || book.format == filter.format }
            .filter { book ->
                val q = filter.searchQuery.trim()
                q.isEmpty() ||
                    book.title.contains(q, ignoreCase = true) ||
                    book.authorsDisplay.contains(q, ignoreCase = true) ||
                    (book.seriesName?.contains(q, ignoreCase = true) == true)
            }
            .let { list ->
                when (filter.sortOrder) {
                    LibrarySortOrder.LAST_OPENED -> list.sortedByDescending { it.lastOpenedAt ?: it.addedAt }
                    LibrarySortOrder.ADDED_DESC -> list.sortedByDescending { it.addedAt }
                    LibrarySortOrder.TITLE_ASC -> list.sortedBy { it.title.lowercase() }
                    LibrarySortOrder.AUTHOR_ASC -> list.sortedBy { it.authorsDisplay.lowercase() }
                }
            }

        LibraryUiState(
            activeTab = filter.tab,
            sortOrder = filter.sortOrder,
            selectedFormat = filter.format,
            searchQuery = filter.searchQuery,
            isGridView = filter.isGridView,
            books = filtered,
            collections = collections,
            scannedFolders = folders,
            isImporting = busy,
            lastImportBanner = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState()
    )

    fun setTab(tab: LibraryFilterTab) = filterState.update { it.copy(tab = tab) }
    fun setSortOrder(order: LibrarySortOrder) = filterState.update { it.copy(sortOrder = order) }
    fun setFormatFilter(format: BookFormat?) = filterState.update { it.copy(format = format) }
    fun setSearchQuery(query: String) = filterState.update { it.copy(searchQuery = query) }
    fun toggleViewMode() = filterState.update { it.copy(isGridView = !it.isGridView) }
    fun dismissBanner() { importBanner.value = null }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isImporting.value = true
            val summary: ImportSummary = importManager.importUris(uris)
            isImporting.value = false
            importBanner.value = buildString {
                append("Добавлено книг: ${summary.importedCount}")
                if (summary.skippedDuplicates > 0) append(" • дубликатов: ${summary.skippedDuplicates}")
                if (summary.unsupportedCount > 0) append(" • не поддержано: ${summary.unsupportedCount}")
            }
        }
    }

    fun addScannedFolder(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = treeUri.lastPathSegment?.substringAfterLast(':') ?: "Папка книг"
            scannedFolderDao.insertFolder(
                ScannedFolderEntity(
                    treeUri = treeUri.toString(),
                    displayName = displayName
                )
            )
            FolderScanWorker.enqueueScan(context, treeUri.toString())
            importBanner.value = "Запущено сканирование папки «$displayName»"
        }
    }

    fun rescanAllFolders() {
        FolderScanWorker.enqueueScan(context, null)
        importBanner.value = "Обновление папок библиотеки запущено в фоне"
    }

    fun toggleFavorite(book: BookEntity) {
        viewModelScope.launch {
            bookDao.setFavorite(book.id, !book.isFavorite)
        }
    }

    /**
     * Удаляет книгу только из базы библиотеки, не трогая исходный файл пользователя.
     */
    fun removeFromLibrary(bookId: Long) {
        viewModelScope.launch {
            bookDao.deleteFromLibrary(bookId)
        }
    }

    fun createCollection(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            collectionDao.createCollection(
                CollectionEntity(name = clean, createdAt = System.currentTimeMillis())
            )
        }
    }

    fun addBookToCollection(bookId: Long, collectionId: Long) {
        viewModelScope.launch {
            collectionDao.addBookToCollection(
                BookCollectionCrossRef(
                    bookId = bookId,
                    collectionId = collectionId,
                    addedAt = System.currentTimeMillis()
                )
            )
        }
    }

    private data class FilterParams(
        val tab: LibraryFilterTab = LibraryFilterTab.ALL,
        val sortOrder: LibrarySortOrder = LibrarySortOrder.LAST_OPENED,
        val format: BookFormat? = null,
        val searchQuery: String = "",
        val isGridView: Boolean = true
    )
}
