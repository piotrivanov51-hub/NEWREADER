package com.ubr.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ubr.archive.ArchiveReader
import com.ubr.core.engine.BookSource
import com.ubr.core.engine.FixedPageDocument
import com.ubr.core.engine.OpenedDocument
import com.ubr.core.engine.ReflowableChapter
import com.ubr.core.engine.ReflowableDocument
import com.ubr.core.engine.SearchMatch
import com.ubr.core.model.BookLocator
import com.ubr.core.model.TocItem
import com.ubr.database.dao.BookDao
import com.ubr.database.dao.BookmarkAnnotationDao
import com.ubr.database.dao.StatisticsDao
import com.ubr.database.entity.AnnotationType
import com.ubr.database.entity.BookEntity
import com.ubr.database.entity.BookmarkAnnotationEntity
import com.ubr.database.entity.ReadingSessionEntity
import com.ubr.formats.FormatRegistry
import com.ubr.settings.ReaderSettings
import com.ubr.settings.ReaderSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class ReaderUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val book: BookEntity? = null,
    val isFixedLayout: Boolean = false,
    val currentChapter: ReflowableChapter? = null,
    val currentChapterIndex: Int = 0,
    val totalChapters: Int = 1,
    val currentPageIndex: Int = 0,
    val totalPages: Int = 1,
    val currentPageBitmap: Bitmap? = null,
    val toc: List<TocItem> = emptyList(),
    val bookmarks: List<BookmarkAnnotationEntity> = emptyList(),
    val searchResults: List<SearchMatch> = emptyList(),
    val isSearching: Boolean = false,
    val hudVisible: Boolean = true,
    val progressPercent: Float = 0f
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val bookmarkDao: BookmarkAnnotationDao,
    private val statisticsDao: StatisticsDao,
    private val formatRegistry: FormatRegistry,
    private val archiveReader: ArchiveReader,
    private val settingsRepository: ReaderSettingsRepository
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }
    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    val settings: StateFlow<ReaderSettings> = settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReaderSettings()
    )

    private var openedDocument: OpenedDocument? = null
    private var sessionStartMs: Long = 0L
    private var pagesTurnedInSession: Int = 0
    private var activeBookId: Long? = null

    // Ограниченный LRU-кеш битмапов (до 32 МБ) для исключения OOM на PDF и комиксах
    private val pageCache = object : LruCache<Int, Bitmap>(32 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount / 1024
    }

    fun openBook(bookId: Long, targetWidthPx: Int = 1080) {
        if (activeBookId == bookId && openedDocument != null) return
        closeCurrentDocument()
        activeBookId = bookId
        sessionStartMs = System.currentTimeMillis()
        pagesTurnedInSession = 0

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val entity = bookDao.getById(bookId)
            if (entity == null) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Книга не найдена в библиотеке.") }
                return@launch
            }

            // Подписка на закладки книги
            launch {
                bookmarkDao.observeForBook(bookId).collect { list ->
                    _uiState.update { it.copy(bookmarks = list) }
                }
            }

            val engine = formatRegistry.engineFor(entity.format)
            if (engine == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        book = entity,
                        errorMessage = "Формат ${entity.format.displayName} не поддерживается в текущей сборке."
                    )
                }
                return@launch
            }

            val uri = Uri.parse(entity.uri)
            val source = BookSource(
                uri = uri,
                displayName = entity.title + "." + entity.format.extensions.firstOrNull().orEmpty(),
                format = entity.format,
                archiveEntryPath = entity.archiveEntryPath
            )
            val openStream: suspend () -> java.io.InputStream = {
                if (entity.archiveEntryPath != null) {
                    val archiveName = uri.lastPathSegment?.substringAfterLast('/') ?: "archive.zip"
                    archiveReader.openEntryStream(context, uri, archiveName, entity.archiveEntryPath).getOrThrow()
                } else {
                    context.contentResolver.openInputStream(uri)
                        ?: error("Нет доступа к файлу. Возможно, он был перемещён или удалён.")
                }
            }

            val docResult = engine.openDocument(context, source, openStream)
            docResult.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        book = entity,
                        errorMessage = err.localizedMessage ?: "Не удалось открыть документ"
                    )
                }
            }.onSuccess { doc ->
                openedDocument = doc
                val savedLocator = entity.lastLocatorJson?.let {
                    runCatching { json.decodeFromString<BookLocator>(it) }.getOrNull()
                } ?: BookLocator()

                when (doc) {
                    is ReflowableDocument -> {
                        val targetChapter = savedLocator.chapterIndex.coerceIn(0, (doc.chapterCount - 1).coerceAtLeast(0))
                        val chapter = doc.loadChapter(targetChapter)
                        val progress = computePercent(targetChapter, doc.chapterCount)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                book = entity,
                                isFixedLayout = false,
                                currentChapter = chapter,
                                currentChapterIndex = targetChapter,
                                totalChapters = doc.chapterCount,
                                toc = doc.toc,
                                progressPercent = progress
                            )
                        }
                        persistPosition(bookId, targetChapter, 0, doc.chapterCount, progress)
                    }
                    is FixedPageDocument -> {
                        val targetPage = savedLocator.pageIndex.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
                        val bitmap = loadCachedPage(doc, targetPage, targetWidthPx)
                        val progress = computePercent(targetPage, doc.pageCount)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                book = entity,
                                isFixedLayout = true,
                                currentPageIndex = targetPage,
                                totalPages = doc.pageCount,
                                currentPageBitmap = bitmap,
                                toc = doc.toc,
                                progressPercent = progress
                            )
                        }
                        persistPosition(bookId, 0, targetPage, doc.pageCount, progress)
                    }
                }
            }
        }
    }

    fun toggleHud() = _uiState.update { it.copy(hudVisible = !it.hudVisible) }

    fun goToChapter(index: Int) {
        val doc = openedDocument as? ReflowableDocument ?: return
        val bookId = activeBookId ?: return
        val target = index.coerceIn(0, (doc.chapterCount - 1).coerceAtLeast(0))
        viewModelScope.launch {
            val chapter = doc.loadChapter(target)
            pagesTurnedInSession++
            val progress = computePercent(target, doc.chapterCount)
            _uiState.update {
                it.copy(
                    currentChapter = chapter,
                    currentChapterIndex = target,
                    progressPercent = progress
                )
            }
            persistPosition(bookId, target, 0, doc.chapterCount, progress)
        }
    }

    fun goToPage(pageIndex: Int, targetWidthPx: Int = 1080) {
        val doc = openedDocument as? FixedPageDocument ?: return
        val bookId = activeBookId ?: return
        val target = pageIndex.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
        viewModelScope.launch {
            val bitmap = loadCachedPage(doc, target, targetWidthPx)
            pagesTurnedInSession++
            val progress = computePercent(target, doc.pageCount)
            _uiState.update {
                it.copy(
                    currentPageIndex = target,
                    currentPageBitmap = bitmap,
                    progressPercent = progress
                )
            }
            persistPosition(bookId, 0, target, doc.pageCount, progress)
        }
    }

    fun goToNext(targetWidthPx: Int = 1080) {
        val s = _uiState.value
        if (s.isFixedLayout) {
            if (s.currentPageIndex + 1 < s.totalPages) goToPage(s.currentPageIndex + 1, targetWidthPx)
        } else {
            if (s.currentChapterIndex + 1 < s.totalChapters) goToChapter(s.currentChapterIndex + 1)
        }
    }

    fun goToPrevious(targetWidthPx: Int = 1080) {
        val s = _uiState.value
        if (s.isFixedLayout) {
            if (s.currentPageIndex > 0) goToPage(s.currentPageIndex - 1, targetWidthPx)
        } else {
            if (s.currentChapterIndex > 0) goToChapter(s.currentChapterIndex - 1)
        }
    }

    fun jumpToPercent(percent: Float, targetWidthPx: Int = 1080) {
        val clamped = percent.coerceIn(0f, 100f)
        val s = _uiState.value
        if (s.isFixedLayout) {
            val idx = ((s.totalPages - 1) * (clamped / 100f)).toInt()
            goToPage(idx, targetWidthPx)
        } else {
            val idx = ((s.totalChapters - 1) * (clamped / 100f)).toInt()
            goToChapter(idx)
        }
    }

    fun addQuickBookmark(noteText: String? = null, quoteText: String? = null) {
        val bookId = activeBookId ?: return
        val s = _uiState.value
        val locator = BookLocator(
            chapterIndex = s.currentChapterIndex,
            chapterTitle = s.currentChapter?.title,
            pageIndex = s.currentPageIndex,
            totalPages = if (s.isFixedLayout) s.totalPages else s.totalChapters,
            totalProgression = s.progressPercent / 100f
        )
        viewModelScope.launch {
            bookmarkDao.upsert(
                BookmarkAnnotationEntity(
                    bookId = bookId,
                    type = when {
                        !noteText.isNullOrBlank() -> AnnotationType.NOTE
                        !quoteText.isNullOrBlank() -> AnnotationType.HIGHLIGHT
                        else -> AnnotationType.BOOKMARK
                    },
                    locatorJson = json.encodeToString(locator),
                    chapterTitle = s.currentChapter?.title ?: "Страница ${s.currentPageIndex + 1}",
                    quoteText = quoteText,
                    noteText = noteText,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { bookmarkDao.deleteById(id) }
    }

    fun searchInBook(query: String) {
        val doc = openedDocument ?: return
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            val matches = when (doc) {
                is ReflowableDocument -> doc.searchText(query)
                is FixedPageDocument -> doc.searchText(query)
            }
            _uiState.update { it.copy(searchResults = matches, isSearching = false) }
        }
    }

    fun updateSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun flushReadingSession() {
        val bookId = activeBookId ?: return
        if (sessionStartMs == 0L) return
        val durationSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).coerceAtLeast(0L)
        if (durationSec >= 5L) {
            val pages = pagesTurnedInSession.coerceAtLeast(1)
            val approxWords = pages * 250
            viewModelScope.launch {
                statisticsDao.insertSession(
                    ReadingSessionEntity(
                        bookId = bookId,
                        startedAt = sessionStartMs,
                        durationSeconds = durationSec,
                        pagesRead = pages,
                        wordsRead = approxWords
                    )
                )
            }
            sessionStartMs = System.currentTimeMillis()
            pagesTurnedInSession = 0
        }
    }

    private suspend fun loadCachedPage(doc: FixedPageDocument, pageIndex: Int, targetWidthPx: Int): Bitmap {
        pageCache.get(pageIndex)?.let { return it }
        val rendered = doc.renderPage(pageIndex, targetWidthPx)
        pageCache.put(pageIndex, rendered)
        return rendered
    }

    private suspend fun persistPosition(
        bookId: Long,
        chapterIndex: Int,
        pageIndex: Int,
        totalCount: Int,
        progressPercent: Float
    ) {
        val locator = BookLocator(
            chapterIndex = chapterIndex,
            pageIndex = pageIndex,
            totalPages = totalCount,
            totalProgression = progressPercent / 100f
        )
        bookDao.updateReadingProgress(
            bookId = bookId,
            progressPercent = progressPercent,
            locatorJson = json.encodeToString(locator),
            openedAt = System.currentTimeMillis(),
            isFinished = progressPercent >= 99.5f
        )
    }

    private fun computePercent(currentIndex: Int, total: Int): Float {
        if (total <= 1) return 100f
        return ((currentIndex.toFloat() / (total - 1).toFloat()) * 100f).coerceIn(0f, 100f)
    }

    private fun closeCurrentDocument() {
        flushReadingSession()
        pageCache.evictAll()
        openedDocument?.close()
        openedDocument = null
    }

    override fun onCleared() {
        closeCurrentDocument()
        super.onCleared()
    }
}
