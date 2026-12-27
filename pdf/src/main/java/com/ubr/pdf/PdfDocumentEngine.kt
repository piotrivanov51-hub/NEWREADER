package com.ubr.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Потокобезопасный PDF-движок на базе системного Android PdfRenderer (Apache 2.0 / Framework).
 * Поддерживает документы большого объёма, генерацию обложки из 1-й страницы и масштабируемый рендеринг.
 */
@Singleton
class PdfDocumentEngine @Inject constructor() : FormatEngine {

    override val supportedFormats: Set<BookFormat> = setOf(BookFormat.PDF)

    override suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val (pfd, tempFile) = openDescriptor(context, source, openStream)
            try {
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    val coverBytes = if (count > 0) {
                        renderer.openPage(0).use { page ->
                            val bmp = renderPageToBitmap(page, targetWidthPx = 420)
                            try {
                                ByteArrayOutputStream().use { out ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                                    out.toByteArray()
                                }
                            } finally {
                                bmp.recycle()
                            }
                        }
                    } else {
                        null
                    }
                    BookMetadata(
                        title = source.displayName.substringBeforeLast('.'),
                        pageCount = count,
                        coverBytes = coverBytes
                    )
                }
            } finally {
                pfd.close()
                tempFile?.delete()
            }
        }
    }

    override suspend fun openDocument(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<OpenedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val (pfd, tempFile) = openDescriptor(context, source, openStream)
            val renderer = PdfRenderer(pfd)
            val title = source.displayName.substringBeforeLast('.')
            val count = renderer.pageCount
            val toc = (0 until count).map { idx ->
                TocItem(
                    id = "pdf_page_$idx",
                    title = "Страница ${idx + 1}",
                    chapterIndex = 0,
                    pageIndex = idx
                )
            }
            AndroidPdfDocument(
                pfd = pfd,
                renderer = renderer,
                tempCacheFile = tempFile,
                metadata = BookMetadata(title = title, pageCount = count),
                toc = toc
            )
        }
    }

    private suspend fun openDescriptor(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Pair<ParcelFileDescriptor, File?> {
        if (source.archiveEntryPath == null) {
            val direct = runCatching {
                context.contentResolver.openFileDescriptor(source.uri, "r")
            }.getOrNull()
            if (direct != null) return direct to null
        }
        val cacheDir = File(context.cacheDir, "pdf_stream").apply { mkdirs() }
        val temp = File(cacheDir, "doc_${System.nanoTime()}.pdf")
        openStream().use { input -> FileOutputStream(temp).use { input.copyTo(it) } }
        val pfd = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
        return pfd to temp
    }
}

private fun renderPageToBitmap(page: PdfRenderer.Page, targetWidthPx: Int): Bitmap {
    val safeWidth = targetWidthPx.coerceIn(240, 2048)
    val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
    val targetHeight = (safeWidth * aspect).toInt().coerceIn(240, 3200)
    val bitmap = Bitmap.createBitmap(safeWidth, targetHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)
    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    return bitmap
}

private class AndroidPdfDocument(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    private val tempCacheFile: File?,
    override val metadata: BookMetadata,
    override val toc: List<TocItem>
) : FixedPageDocument {

    private val renderMutex = Mutex()

    override val pageCount: Int get() = renderer.pageCount

    override suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap =
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                val safeIndex = pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                renderer.openPage(safeIndex).use { page ->
                    renderPageToBitmap(page, targetWidthPx)
                }
            }
        }

    override suspend fun extractPageText(pageIndex: Int): String? = null

    override suspend fun searchText(query: String): List<SearchMatch> = emptyList()

    override fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        tempCacheFile?.delete()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PdfModule {
    @Binds
    @IntoSet
    abstract fun bindPdfEngine(impl: PdfDocumentEngine): FormatEngine
}
