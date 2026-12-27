package com.ubr.core.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.ubr.core.model.BookFormat
import com.ubr.core.model.BookMetadata
import com.ubr.core.model.TocItem
import java.io.Closeable
import java.io.InputStream

/**
 * Источник файла книги: локальный SAF Uri или запись внутри архива.
 */
data class BookSource(
    val uri: Uri,
    val displayName: String,
    val format: BookFormat,
    val archiveEntryPath: String? = null,
    val password: String? = null
)

/**
 * Базовый контракт для быстрого извлечения метаданных и обложки при сканировании библиотеки.
 */
interface MetadataExtractor {
    val supportedFormats: Set<BookFormat>
    suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata>
}

/**
 * Унифицированный документ, открываемый модулем :reader.
 */
sealed interface OpenedDocument : Closeable {
    val metadata: BookMetadata
    val toc: List<TocItem>
}

data class ReflowableChapter(
    val index: Int,
    val title: String,
    val htmlContent: String,
    val plainText: String,
    val href: String? = null
)

/**
 * Рефлоу-документ (EPUB, FB2, FB3, TXT, MD, HTML, RTF, DOCX, ODT, XLSX, PPTX, MOBI).
 */
interface ReflowableDocument : OpenedDocument {
    val chapterCount: Int
    suspend fun loadChapter(index: Int): ReflowableChapter
    suspend fun searchText(query: String): List<SearchMatch>
}

/**
 * Документ с фиксированной разметкой страниц (PDF, CBZ/CBR/CBT/CB7, изображения).
 */
interface FixedPageDocument : OpenedDocument {
    val pageCount: Int
    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap
    suspend fun extractPageText(pageIndex: Int): String?
    suspend fun searchText(query: String): List<SearchMatch>
}

data class SearchMatch(
    val chapterIndex: Int,
    val pageIndex: Int?,
    val snippet: String,
    val charOffset: Int
)

/**
 * Плагинный интерфейс движка формата.
 * Новые форматы добавляются реализацией этого интерфейса и регистрацией в Hilt Set.
 */
interface FormatEngine : MetadataExtractor {
    suspend fun openDocument(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<OpenedDocument>
}
