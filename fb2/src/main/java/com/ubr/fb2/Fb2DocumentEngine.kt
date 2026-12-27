package com.ubr.fb2

import android.content.Context
import android.util.Base64
import android.util.Xml
import com.ubr.core.engine.BookSource
import com.ubr.core.engine.FormatEngine
import com.ubr.core.engine.OpenedDocument
import com.ubr.core.engine.ReflowableChapter
import com.ubr.core.model.BookFormat
import com.ubr.core.model.BookMetadata
import com.ubr.core.model.TocItem
import com.ubr.formats.engines.InMemoryReflowableDocument
import com.ubr.formats.util.EncodingDetector
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Полноценный потоковый парсер FictionBook 2 (FB2, FB2.ZIP) и FictionBook 3 (FB3).
 * Извлекает метаданные, серии, жанры, встроенные Base64-обложки, оглавление и главы.
 */
@Singleton
class Fb2DocumentEngine @Inject constructor() : FormatEngine {

    override val supportedFormats: Set<BookFormat> = setOf(
        BookFormat.FB2,
        BookFormat.FB2_ZIP,
        BookFormat.FB3
    )

    override suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val fallbackTitle = source.displayName
                .removeSuffix(".fb2.zip")
                .substringBeforeLast('.')
            when (source.format) {
                BookFormat.FB3 -> parseFb3(openStream(), fallbackTitle, metadataOnly = true).first
                BookFormat.FB2_ZIP -> {
                    val xmlBytes = extractFirstFb2FromZip(openStream())
                    parseFb2Bytes(xmlBytes, fallbackTitle, metadataOnly = true).first
                }
                else -> {
                    val xmlBytes = openStream().use { it.readBytes() }
                    parseFb2Bytes(xmlBytes, fallbackTitle, metadataOnly = true).first
                }
            }
        }
    }

    override suspend fun openDocument(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<OpenedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val fallbackTitle = source.displayName
                .removeSuffix(".fb2.zip")
                .substringBeforeLast('.')
            val (metadata, chapters) = when (source.format) {
                BookFormat.FB3 -> parseFb3(openStream(), fallbackTitle, metadataOnly = false)
                BookFormat.FB2_ZIP -> {
                    val xmlBytes = extractFirstFb2FromZip(openStream())
                    parseFb2Bytes(xmlBytes, fallbackTitle, metadataOnly = false)
                }
                else -> {
                    val xmlBytes = openStream().use { it.readBytes() }
                    parseFb2Bytes(xmlBytes, fallbackTitle, metadataOnly = false)
                }
            }
            val safeChapters = chapters.ifEmpty {
                listOf(ReflowableChapter(0, metadata.title, "<p>Пустой документ FB2.</p>", ""))
            }
            val toc = safeChapters.map { TocItem("fb2_ch_${it.index}", it.title, it.index) }
            InMemoryReflowableDocument(
                metadata = metadata.copy(pageCount = safeChapters.size),
                toc = toc,
                chapters = safeChapters
            )
        }
    }

    private fun extractFirstFb2FromZip(stream: InputStream): ByteArray {
        stream.use { raw ->
            ZipInputStream(raw).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.lowercase().endsWith(".fb2")) {
                        return zis.readBytes()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        error("Файл .fb2 не найден внутри архива .fb2.zip")
    }

    private fun parseFb2Bytes(
        xmlBytes: ByteArray,
        fallbackTitle: String,
        metadataOnly: Boolean
    ): Pair<BookMetadata, List<ReflowableChapter>> {
        val charset = EncodingDetector.detectCharset(xmlBytes)
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(ByteArrayInputStream(xmlBytes), charset.name())
        }

        var bookTitle: String? = null
        val authors = mutableListOf<String>()
        val genres = mutableListOf<String>()
        var seriesName: String? = null
        var seriesIndex: Float? = null
        var language: String? = null
        val annotation = StringBuilder()
        var coverId: String? = null
        var coverBytes: ByteArray? = null

        var inTitleInfo = false
        var inAuthor = false
        var inAnnotation = false
        var inBody = false
        var inSection = false
        var inSectionTitle = false
        var firstName = ""
        var middleName = ""
        var lastName = ""

        val chapters = mutableListOf<ReflowableChapter>()
        val chapterTitleBuf = StringBuilder()
        val chapterHtmlBuf = StringBuilder()
        val chapterPlainBuf = StringBuilder()

        fun flushChapter() {
            if (chapterPlainBuf.isBlank()) return
            val idx = chapters.size
            val title = chapterTitleBuf.toString().trim().ifEmpty {
                if (idx == 0) (bookTitle ?: fallbackTitle) else "Глава ${idx + 1}"
            }
            chapters.add(
                ReflowableChapter(
                    index = idx,
                    title = title,
                    htmlContent = chapterHtmlBuf.toString(),
                    plainText = chapterPlainBuf.toString()
                )
            )
            chapterTitleBuf.clear()
            chapterHtmlBuf.clear()
            chapterPlainBuf.clear()
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase()
                    when (tag) {
                        "title-info" -> inTitleInfo = true
                        "author" -> if (inTitleInfo) {
                            inAuthor = true
                            firstName = ""
                            middleName = ""
                            lastName = ""
                        }
                        "first-name" -> if (inAuthor) firstName = parser.nextText().trim()
                        "middle-name" -> if (inAuthor) middleName = parser.nextText().trim()
                        "last-name" -> if (inAuthor) lastName = parser.nextText().trim()
                        "book-title" -> if (inTitleInfo) bookTitle = parser.nextText().trim()
                        "genre" -> if (inTitleInfo) genres.add(parser.nextText().trim())
                        "lang" -> if (inTitleInfo) language = parser.nextText().trim()
                        "sequence" -> if (inTitleInfo) {
                            seriesName = parser.getAttributeValue(null, "name")
                            seriesIndex = parser.getAttributeValue(null, "number")?.toFloatOrNull()
                        }
                        "annotation" -> if (inTitleInfo) inAnnotation = true
                        "image" -> {
                            val href = (0 until parser.attributeCount)
                                .firstOrNull { parser.getAttributeName(it).endsWith("href") }
                                ?.let { parser.getAttributeValue(it) }
                                ?.removePrefix("#")
                            if (inTitleInfo && coverId == null && href != null) {
                                coverId = href
                            }
                        }
                        "body" -> inBody = true
                        "section" -> if (inBody && !metadataOnly) {
                            flushChapter()
                            inSection = true
                        }
                        "title" -> if (inSection) inSectionTitle = true
                        "p", "v" -> {
                            val text = readInnerText(parser).trim()
                            if (inAnnotation) {
                                annotation.append(text).append("\n")
                            } else if (inBody && !metadataOnly && text.isNotEmpty()) {
                                if (inSectionTitle) {
                                    if (chapterTitleBuf.isNotEmpty()) chapterTitleBuf.append(" ")
                                    chapterTitleBuf.append(text)
                                    chapterHtmlBuf.append("<h2>").append(escapeHtml(text)).append("</h2>\n")
                                } else {
                                    val cssTag = if (tag == "v") "p class=\"verse\"" else "p"
                                    chapterHtmlBuf.append("<$cssTag>").append(escapeHtml(text)).append("</p>\n")
                                }
                                chapterPlainBuf.append(text).append("\n\n")
                            }
                        }
                        "subtitle" -> if (inBody && !metadataOnly) {
                            val text = readInnerText(parser).trim()
                            if (text.isNotEmpty()) {
                                chapterHtmlBuf.append("<h3>").append(escapeHtml(text)).append("</h3>\n")
                                chapterPlainBuf.append(text).append("\n\n")
                            }
                        }
                        "binary" -> {
                            val id = parser.getAttributeValue(null, "id")
                            if (id != null && id == coverId) {
                                val base64Data = parser.nextText().replace("\\s".toRegex(), "")
                                coverBytes = runCatching { Base64.decode(base64Data, Base64.DEFAULT) }.getOrNull()
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.lowercase()) {
                        "title-info" -> inTitleInfo = false
                        "author" -> if (inAuthor) {
                            val fullName = listOf(firstName, middleName, lastName)
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                            if (fullName.isNotBlank()) authors.add(fullName)
                            inAuthor = false
                        }
                        "annotation" -> inAnnotation = false
                        "title" -> inSectionTitle = false
                        "section" -> if (inSection) {
                            flushChapter()
                            inSection = false
                        }
                        "body" -> {
                            flushChapter()
                            inBody = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val metadata = BookMetadata(
            title = bookTitle?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            authors = authors,
            seriesName = seriesName,
            seriesIndex = seriesIndex,
            genres = genres,
            language = language,
            description = annotation.toString().trim().takeIf { it.isNotEmpty() },
            coverBytes = coverBytes
        )
        return metadata to chapters
    }

    private fun parseFb3(
        stream: InputStream,
        fallbackTitle: String,
        metadataOnly: Boolean
    ): Pair<BookMetadata, List<ReflowableChapter>> {
        var descBytes: ByteArray? = null
        var bodyBytes: ByteArray? = null
        var coverBytes: ByteArray? = null

        stream.use { raw ->
            ZipInputStream(raw).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val lower = entry.name.lowercase()
                    when {
                        lower.endsWith("description.xml") -> descBytes = zis.readBytes()
                        lower.endsWith("body.xml") && !metadataOnly -> bodyBytes = zis.readBytes()
                        coverBytes == null && (lower.contains("cover") && (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png"))) -> {
                            coverBytes = zis.readBytes()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        var title = fallbackTitle
        val authors = mutableListOf<String>()
        if (descBytes != null) {
            val parser = Xml.newPullParser().apply { setInput(ByteArrayInputStream(descBytes), "UTF-8") }
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name.lowercase()) {
                        "main" -> title = parser.nextText().trim().ifEmpty { title }
                        "last-name" -> authors.add(parser.nextText().trim())
                    }
                }
                event = parser.next()
            }
        }

        val chapters = mutableListOf<ReflowableChapter>()
        if (bodyBytes != null && !metadataOnly) {
            val parser = Xml.newPullParser().apply { setInput(ByteArrayInputStream(bodyBytes), "UTF-8") }
            val html = StringBuilder()
            val plain = StringBuilder()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name.lowercase() == "p") {
                    val txt = readInnerText(parser).trim()
                    if (txt.isNotEmpty()) {
                        html.append("<p>").append(escapeHtml(txt)).append("</p>\n")
                        plain.append(txt).append("\n\n")
                    }
                }
                event = parser.next()
            }
            chapters.add(ReflowableChapter(0, title, html.toString(), plain.toString()))
        }

        return BookMetadata(title = title, authors = authors, coverBytes = coverBytes) to chapters
    }

    private fun readInnerText(parser: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.TEXT -> sb.append(parser.text)
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return sb.toString()
    }

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}

@Module
@InstallIn(SingletonComponent::class)
abstract class Fb2Module {
    @Binds
    @IntoSet
    abstract fun bindFb2Engine(impl: Fb2DocumentEngine): FormatEngine
}
