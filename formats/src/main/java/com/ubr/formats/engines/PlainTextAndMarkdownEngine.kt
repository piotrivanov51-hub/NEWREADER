package com.ubr.formats.engines

import android.content.Context
import com.ubr.core.engine.BookSource
import com.ubr.core.engine.FormatEngine
import com.ubr.core.engine.OpenedDocument
import com.ubr.core.engine.ReflowableChapter
import com.ubr.core.engine.ReflowableDocument
import com.ubr.core.engine.SearchMatch
import com.ubr.core.model.BookFormat
import com.ubr.core.model.BookMetadata
import com.ubr.core.model.TocItem
import com.ubr.formats.util.EncodingDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Движок для TXT, Markdown (MD), HTML/HTM и XML с разбиением больших файлов на главы.
 */
@Singleton
class PlainTextAndMarkdownEngine @Inject constructor() : FormatEngine {

    private val mdExtensions = listOf(TablesExtension.create())
    private val mdParser: Parser = Parser.builder().extensions(mdExtensions).build()
    private val mdHtmlRenderer: HtmlRenderer = HtmlRenderer.builder().extensions(mdExtensions).build()

    override val supportedFormats: Set<BookFormat> = setOf(
        BookFormat.TXT,
        BookFormat.MARKDOWN,
        BookFormat.HTML,
        BookFormat.XML
    )

    override suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val baseTitle = source.displayName.substringBeforeLast('.')
            if (source.format == BookFormat.HTML) {
                val headBytes = openStream().use { it.readNBytes(16_384) }
                val head = EncodingDetector.decodeText(headBytes)
                val htmlTitle = Regex("<title>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(head)?.groupValues?.getOrNull(1)?.trim()
                BookMetadata(title = htmlTitle?.takeIf { it.isNotBlank() } ?: baseTitle)
            } else {
                BookMetadata(title = baseTitle)
            }
        }
    }

    override suspend fun openDocument(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<OpenedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = openStream().use { it.readBytes() }
            val text = EncodingDetector.decodeText(bytes)
            val title = source.displayName.substringBeforeLast('.')

            val chapters: List<ReflowableChapter> = when (source.format) {
                BookFormat.MARKDOWN -> buildMarkdownChapters(text, title)
                BookFormat.HTML -> listOf(
                    ReflowableChapter(
                        index = 0,
                        title = title,
                        htmlContent = text,
                        plainText = stripHtml(text)
                    )
                )
                BookFormat.XML -> listOf(
                    ReflowableChapter(
                        index = 0,
                        title = title,
                        htmlContent = "<pre><code>${escapeHtml(text)}</code></pre>",
                        plainText = text
                    )
                )
                else -> buildChunkedTxtChapters(text, title)
            }

            val toc = chapters.map {
                TocItem(
                    id = "ch_${it.index}",
                    title = it.title,
                    chapterIndex = it.index
                )
            }
            InMemoryReflowableDocument(
                metadata = BookMetadata(title = title, pageCount = chapters.size),
                toc = toc,
                chapters = chapters
            )
        }
    }

    private fun buildMarkdownChapters(markdown: String, fallbackTitle: String): List<ReflowableChapter> {
        val sections = markdown.split(Regex("(?=^#{1,2}\\s+)", RegexOption.MULTILINE))
            .filter { it.isNotBlank() }
        if (sections.isEmpty()) {
            val html = mdHtmlRenderer.render(mdParser.parse(markdown))
            return listOf(ReflowableChapter(0, fallbackTitle, html, markdown))
        }
        return sections.mapIndexed { index, raw ->
            val firstLine = raw.lineSequence().firstOrNull()?.trim().orEmpty()
            val chapterTitle = if (firstLine.startsWith("#")) {
                firstLine.trimStart('#').trim()
            } else {
                if (index == 0) fallbackTitle else "Раздел ${index + 1}"
            }
            val html = mdHtmlRenderer.render(mdParser.parse(raw))
            ReflowableChapter(index = index, title = chapterTitle, htmlContent = html, plainText = raw)
        }
    }

    private fun buildChunkedTxtChapters(text: String, fallbackTitle: String): List<ReflowableChapter> {
        val maxChunkChars = 28_000
        val paragraphs = text.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
        val chapters = mutableListOf<ReflowableChapter>()
        val currentHtml = StringBuilder()
        val currentPlain = StringBuilder()
        var chapterIdx = 0

        fun flushChapter() {
            if (currentPlain.isEmpty()) return
            val label = if (chapterIdx == 0 && paragraphs.size <= 1) fallbackTitle else "Часть ${chapterIdx + 1}"
            chapters.add(
                ReflowableChapter(
                    index = chapterIdx,
                    title = label,
                    htmlContent = currentHtml.toString(),
                    plainText = currentPlain.toString()
                )
            )
            currentHtml.clear()
            currentPlain.clear()
            chapterIdx++
        }

        for (para in paragraphs) {
            val trimmed = para.trim()
            if (trimmed.isEmpty()) continue
            if (currentPlain.length + trimmed.length > maxChunkChars && currentPlain.isNotEmpty()) {
                flushChapter()
            }
            currentHtml.append("<p>").append(escapeHtml(trimmed).replace("\n", "<br/>")).append("</p>\n")
            currentPlain.append(trimmed).append("\n\n")
        }
        flushChapter()

        if (chapters.isEmpty()) {
            chapters.add(ReflowableChapter(0, fallbackTitle, "<p></p>", ""))
        }
        return chapters
    }

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private fun stripHtml(html: String): String =
        html.replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}

class InMemoryReflowableDocument(
    override val metadata: BookMetadata,
    override val toc: List<TocItem>,
    private val chapters: List<ReflowableChapter>
) : ReflowableDocument {

    override val chapterCount: Int get() = chapters.size

    override suspend fun loadChapter(index: Int): ReflowableChapter =
        chapters[index.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))]

    override suspend fun searchText(query: String): List<SearchMatch> {
        if (query.isBlank()) return emptyList()
        val results = mutableListOf<SearchMatch>()
        for (chapter in chapters) {
            var start = 0
            while (true) {
                val found = chapter.plainText.indexOf(query, startIndex = start, ignoreCase = true)
                if (found < 0) break
                val snippetStart = (found - 45).coerceAtLeast(0)
                val snippetEnd = (found + query.length + 45).coerceAtMost(chapter.plainText.length)
                results.add(
                    SearchMatch(
                        chapterIndex = chapter.index,
                        pageIndex = null,
                        snippet = chapter.plainText.substring(snippetStart, snippetEnd).replace('\n', ' '),
                        charOffset = found
                    )
                )
                start = found + query.length
                if (results.size >= 200) return results
            }
        }
        return results
    }

    override fun close() = Unit
}
