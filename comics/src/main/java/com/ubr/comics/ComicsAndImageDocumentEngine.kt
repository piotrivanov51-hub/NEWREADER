package com.ubr.comics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.ubr.archive.ArchiveReader
import com.ubr.core.engine.BookSource
import com.ubr.core.engine.FixedPageDocument
import com.ubr.core.engine.FormatEngine
import com.ubr.core.engine.OpenedDocument
import com.ubr.core.engine.SearchMatch
import com.ubr.core.model.BookFormat
import com.ubr.core.model.BookMetadata
import com.ubr.core.model.TocItem
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Движок комиксов (CBZ, CBR, CBT, CB7) и сканированных изображений (JPG, PNG, WEBP, GIF, BMP, HEIC, AVIF).
 * Использует естественную числовую сортировку страниц и безопасное даунсэмплирование битмапов.
 */
@Singleton
class ComicsAndImageDocumentEngine @Inject constructor(
    private val archiveReader: ArchiveReader
) : FormatEngine {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif")

    override val supportedFormats: Set<BookFormat> = setOf(
        BookFormat.CBZ,
        BookFormat.CBR,
        BookFormat.CBT,
        BookFormat.CB7,
        BookFormat.IMAGE
    )

    override suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val title = source.displayName.substringBeforeLast('.')
            if (source.format == BookFormat.IMAGE) {
                val bytes = openStream().use { it.readBytes() }
                return@runCatching BookMetadata(title = title, pageCount = 1, coverBytes = bytes)
            }

            val pageEntries = listSortedImageEntries(context, source)
            val coverBytes = pageEntries.firstOrNull()?.let { firstPath ->
                archiveReader.openEntryStream(context, source.uri, source.displayName, firstPath)
                    .getOrNull()?.use { it.readBytes() }
            }
            BookMetadata(
                title = title,
                pageCount = pageEntries.size,
                coverBytes = coverBytes
            )
        }
    }

    override suspend fun openDocument(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<OpenedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val title = source.displayName.substringBeforeLast('.')
            if (source.format == BookFormat.IMAGE) {
                val bytes = openStream().use { it.readBytes() }
                return@runCatching SingleImageDocument(
                    imageBytes = bytes,
                    metadata = BookMetadata(title = title, pageCount = 1)
                )
            }

            val pageEntries = listSortedImageEntries(context, source)
            require(pageEntries.isNotEmpty()) { "В архиве комикса не найдено поддерживаемых изображений" }
            val toc = pageEntries.mapIndexed { idx, path ->
                TocItem(
                    id = "comic_page_$idx",
                    title = "Страница ${idx + 1} (${path.substringAfterLast('/')})",
                    chapterIndex = 0,
                    pageIndex = idx
                )
            }
            ComicArchiveDocument(
                context = context,
                source = source,
                archiveReader = archiveReader,
                pagePaths = pageEntries,
                metadata = BookMetadata(title = title, pageCount = pageEntries.size),
                toc = toc
            )
        }
    }

    private suspend fun listSortedImageEntries(context: Context, source: BookSource): List<String> {
        val entries = archiveReader.listEntries(context, source.uri, source.displayName).getOrThrow()
        return entries
            .filter { !it.isDirectory }
            .filter { !it.path.startsWith("__MACOSX/") }
            .map { it.path }
            .filter { path -> path.substringAfterLast('.', "").lowercase() in imageExtensions }
            .sortedWith(naturalOrderComparator())
    }

    private fun naturalOrderComparator(): Comparator<String> = Comparator { a, b ->
        val tokensA = Regex("\\d+|\\D+").findAll(a.lowercase()).map { it.value }.toList()
        val tokensB = Regex("\\d+|\\D+").findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(tokensA.size, tokensB.size)) {
            val ta = tokensA[i]
            val tb = tokensB[i]
            val na = ta.toLongOrNull()
            val nb = tb.toLongOrNull()
            val cmp = if (na != null && nb != null) na.compareTo(nb) else ta.compareTo(tb)
            if (cmp != 0) return@Comparator cmp
        }
        tokensA.size.compareTo(tokensB.size)
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, targetWidthPx: Int): Bitmap {
    val safeWidth = targetWidthPx.coerceIn(320, 2048)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= safeWidth) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        ?: error("Не удалось декодировать изображение")
}

private class SingleImageDocument(
    private val imageBytes: ByteArray,
    override val metadata: BookMetadata
) : FixedPageDocument {
    override val toc: List<TocItem> = listOf(TocItem("img_0", metadata.title, 0, pageIndex = 0))
    override val pageCount: Int = 1
    override suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap =
        withContext(Dispatchers.IO) { decodeSampledBitmap(imageBytes, targetWidthPx) }
    override suspend fun extractPageText(pageIndex: Int): String? = null
    override suspend fun searchText(query: String): List<SearchMatch> = emptyList()
    override fun close() = Unit
}

private class ComicArchiveDocument(
    private val context: Context,
    private val source: BookSource,
    private val archiveReader: ArchiveReader,
    private val pagePaths: List<String>,
    override val metadata: BookMetadata,
    override val toc: List<TocItem>
) : FixedPageDocument {

    override val pageCount: Int get() = pagePaths.size

    override suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap =
        withContext(Dispatchers.IO) {
            val safeIdx = pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            val path = pagePaths[safeIdx]
            val bytes = archiveReader.openEntryStream(context, source.uri, source.displayName, path)
                .getOrThrow()
                .use { it.readBytes() }
            decodeSampledBitmap(bytes, targetWidthPx)
        }

    override suspend fun extractPageText(pageIndex: Int): String? = null
    override suspend fun searchText(query: String): List<SearchMatch> = emptyList()
    override fun close() = Unit
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ComicsModule {
    @Binds
    @IntoSet
    abstract fun bindComicsEngine(impl: ComicsAndImageDocumentEngine): FormatEngine
}
