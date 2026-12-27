package com.ubr.epub

import android.content.Context
import android.graphics.Bitmap
import com.ubr.core.engine.BookSource
import com.ubr.core.engine.FormatEngine
import com.ubr.core.engine.OpenedDocument
import com.ubr.core.engine.ReflowableChapter
import com.ubr.core.engine.ReflowableDocument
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
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Движок EPUB2 / EPUB3 на базе Readium Kotlin Toolkit 3.4.0 (BSD-3-Clause).
 * Поддерживает метаданные, обложки, иерархическое оглавление, чтение глав и поиск по тексту.
 */
@Singleton
class EpubDocumentEngine @Inject constructor() : FormatEngine {

    override val supportedFormats: Set<BookFormat> = setOf(BookFormat.EPUB)

    override suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val (publication, tempFile) = openReadiumPublication(context, source, openStream)
            try {
                buildMetadata(publication, source.displayName.substringBeforeLast('.'))
            } finally {
                publication.close()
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
            val (publication, tempFile) = openReadiumPublication(context, source, openStream)
            val fallbackTitle = source.displayName.substringBeforeLast('.')
            val metadata = buildMetadata(publication, fallbackTitle)
            val readingOrder = publication.readingOrder
            val toc = flattenToc(publication.tableOfContents, readingOrder)
            ReadiumEpubDocument(
                publication = publication,
                metadata = metadata.copy(pageCount = readingOrder.size),
                toc = toc,
                tempCacheFile = tempFile
            )
        }
    }

    private suspend fun openReadiumPublication(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Pair<Publication, File?> {
        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(context.contentResolver, httpClient)
        val parser = DefaultPublicationParser(context, httpClient, assetRetriever, pdfFactory = null)
        val opener = PublicationOpener(parser)

        var tempFile: File? = null
        val url: AbsoluteUrl = if (source.archiveEntryPath != null) {
            val cacheDir = File(context.cacheDir, "epub_stream").apply { mkdirs() }
            val file = File(cacheDir, "book_${System.nanoTime()}.epub")
            openStream().use { input -> FileOutputStream(file).use { input.copyTo(it) } }
            tempFile = file
            file.toUrl()
        } else {
            source.uri.toUrl() as? AbsoluteUrl ?: run {
                val cacheDir = File(context.cacheDir, "epub_stream").apply { mkdirs() }
                val file = File(cacheDir, "book_${System.nanoTime()}.epub")
                openStream().use { input -> FileOutputStream(file).use { input.copyTo(it) } }
                tempFile = file
                file.toUrl()
            }
        }

        val asset = assetRetriever.retrieve(url).getOrElse { err ->
            tempFile?.delete()
            error("Ошибка открытия EPUB-контейнера: ${err.message}")
        }
        val publication = opener.open(asset, allowUserInteraction = false).getOrElse { err ->
            asset.close()
            tempFile?.delete()
            error("Ошибка разбора EPUB (возможно, файл защищён DRM или повреждён): ${err.message}")
        }
        return publication to tempFile
    }

    private suspend fun buildMetadata(publication: Publication, fallbackTitle: String): BookMetadata {
        val meta = publication.metadata
        val coverBytes = runCatching {
            publication.cover()?.let { bmp ->
                ByteArrayOutputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    out.toByteArray()
                }
            }
        }.getOrNull()

        return BookMetadata(
            title = meta.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            authors = meta.authors.map { it.name }.filter { it.isNotBlank() },
            seriesName = meta.belongsToSeries.firstOrNull()?.name,
            seriesIndex = meta.belongsToSeries.firstOrNull()?.position?.toFloat(),
            genres = meta.subjects.map { it.name }.filter { it.isNotBlank() },
            language = meta.languages.firstOrNull(),
            description = meta.description,
            publisher = meta.publishers.firstOrNull()?.name,
            pageCount = publication.readingOrder.size,
            coverBytes = coverBytes
        )
    }

    private fun flattenToc(links: List<Link>, readingOrder: List<Link>, level: Int = 0): List<TocItem> {
        val result = mutableListOf<TocItem>()
        for ((idx, link) in links.withIndex()) {
            val hrefPath = link.href.toString().substringBefore('#')
            val chapterIdx = readingOrder.indexOfFirst {
                it.href.toString().substringBefore('#') == hrefPath
            }.coerceAtLeast(0)
            result.add(
                TocItem(
                    id = "epub_toc_${level}_${idx}_$chapterIdx",
                    title = link.title ?: "Глава ${chapterIdx + 1}",
                    chapterIndex = chapterIdx,
                    href = link.href.toString(),
                    level = level
                )
            )
            if (link.children.isNotEmpty()) {
                result.addAll(flattenToc(link.children, readingOrder, level + 1))
            }
        }
        return result
    }
}

private class ReadiumEpubDocument(
    private val publication: Publication,
    override val metadata: BookMetadata,
    override val toc: List<TocItem>,
    private val tempCacheFile: File?
) : ReflowableDocument {

    override val chapterCount: Int get() = publication.readingOrder.size

    override suspend fun loadChapter(index: Int): ReflowableChapter = withContext(Dispatchers.IO) {
        val safeIdx = index.coerceIn(0, (chapterCount - 1).coerceAtLeast(0))
        val link = publication.readingOrder[safeIdx]
        val html = publication.get(link)?.readAsString()?.getOrNull()
            ?: "<p>Не удалось загрузить главу.</p>"
        val title = link.title
            ?: toc.firstOrNull { it.chapterIndex == safeIdx }?.title
            ?: "Глава ${safeIdx + 1}"
        ReflowableChapter(
            index = safeIdx,
            title = title,
            htmlContent = html,
            plainText = stripHtml(html),
            href = link.href.toString()
        )
    }

    override suspend fun searchText(query: String): List<SearchMatch> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val matches = mutableListOf<SearchMatch>()
        for (i in 0 until chapterCount) {
            val chapter = loadChapter(i)
            var start = 0
            while (true) {
                val pos = chapter.plainText.indexOf(query, startIndex = start, ignoreCase = true)
                if (pos < 0) break
                val s = (pos - 45).coerceAtLeast(0)
                val e = (pos + query.length + 45).coerceAtMost(chapter.plainText.length)
                matches.add(
                    SearchMatch(
                        chapterIndex = i,
                        pageIndex = null,
                        snippet = chapter.plainText.substring(s, e).replace('\n', ' '),
                        charOffset = pos
                    )
                )
                start = pos + query.length
                if (matches.size >= 200) return@withContext matches
            }
        }
        matches
    }

    override fun close() {
        publication.close()
        tempCacheFile?.delete()
    }

    private fun stripHtml(html: String): String =
        html.replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class EpubModule {
    @Binds
    @IntoSet
    abstract fun bindEpubEngine(impl: EpubDocumentEngine): FormatEngine
}
