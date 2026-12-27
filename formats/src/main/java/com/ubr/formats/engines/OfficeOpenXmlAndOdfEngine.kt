package com.ubr.formats.engines

import android.content.Context
import android.util.Xml
import com.ubr.core.engine.BookSource
import com.ubr.core.engine.FormatEngine
import com.ubr.core.engine.OpenedDocument
import com.ubr.core.engine.ReflowableChapter
import com.ubr.core.model.BookFormat
import com.ubr.core.model.BookMetadata
import com.ubr.core.model.TocItem
import com.ubr.core.security.SafeFileGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Лёгкий потоковый ZIP+XML движок для DOCX, ODT, XLSX и PPTX.
 * Работает на Android без Apache POI и без зависимостей java.awt.
 */
@Singleton
class OfficeOpenXmlAndOdfEngine @Inject constructor() : FormatEngine {

    override val supportedFormats: Set<BookFormat> = setOf(
        BookFormat.DOCX,
        BookFormat.ODT,
        BookFormat.XLSX,
        BookFormat.PPTX
    )

    override suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = readSmallXmlEntries(
                openStream(),
                filter = { it == "docProps/core.xml" || it == "meta.xml" }
            )
            val fallbackTitle = source.displayName.substringBeforeLast('.')
            val xmlBytes = entries["docProps/core.xml"] ?: entries["meta.xml"]
            if (xmlBytes == null) {
                BookMetadata(title = fallbackTitle)
            } else {
                parseCoreMetadata(xmlBytes, fallbackTitle)
            }
        }
    }

    override suspend fun openDocument(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<OpenedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val fallbackTitle = source.displayName.substringBeforeLast('.')
            val entries = readSmallXmlEntries(
                openStream(),
                filter = { path ->
                    path == "docProps/core.xml" ||
                        path == "meta.xml" ||
                        path == "word/document.xml" ||
                        path == "content.xml" ||
                        path == "xl/sharedStrings.xml" ||
                        path.startsWith("xl/worksheets/sheet") ||
                        path.startsWith("ppt/slides/slide")
                }
            )
            val meta = (entries["docProps/core.xml"] ?: entries["meta.xml"])
                ?.let { parseCoreMetadata(it, fallbackTitle) }
                ?: BookMetadata(title = fallbackTitle)

            val chapters = when (source.format) {
                BookFormat.DOCX -> parseDocx(entries["word/document.xml"], meta.title)
                BookFormat.ODT -> parseOdt(entries["content.xml"], meta.title)
                BookFormat.XLSX -> parseXlsx(entries, meta.title)
                BookFormat.PPTX -> parsePptx(entries, meta.title)
                else -> emptyList()
            }

            val safeChapters = chapters.ifEmpty {
                listOf(ReflowableChapter(0, meta.title, "<p>Документ не содержит текстовых данных.</p>", ""))
            }
            val toc = safeChapters.map { TocItem("ch_${it.index}", it.title, it.index) }
            InMemoryReflowableDocument(
                metadata = meta.copy(pageCount = safeChapters.size),
                toc = toc,
                chapters = safeChapters
            )
        }
    }

    private fun parseDocx(xmlBytes: ByteArray?, title: String): List<ReflowableChapter> {
        if (xmlBytes == null) return emptyList()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        }
        val html = StringBuilder()
        val plain = StringBuilder()
        val currentParagraph = StringBuilder()
        var isHeading = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "p" -> {
                            currentParagraph.clear()
                            isHeading = false
                        }
                        "pStyle" -> {
                            val styleVal = parser.getAttributeValue(null, "val").orEmpty()
                            if (styleVal.startsWith("Heading", ignoreCase = true) ||
                                styleVal.startsWith("Title", ignoreCase = true)
                            ) {
                                isHeading = true
                            }
                        }
                        "t" -> currentParagraph.append(parser.nextText())
                        "br" -> currentParagraph.append("\n")
                        "tab" -> currentParagraph.append("    ")
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "p") {
                        val text = currentParagraph.toString().trim()
                        if (text.isNotEmpty()) {
                            val tag = if (isHeading) "h2" else "p"
                            html.append("<$tag>").append(escapeHtml(text).replace("\n", "<br/>")).append("</$tag>\n")
                            plain.append(text).append("\n\n")
                        }
                    }
                }
            }
            event = parser.next()
        }
        return listOf(ReflowableChapter(0, title, html.toString(), plain.toString()))
    }

    private fun parseOdt(xmlBytes: ByteArray?, title: String): List<ReflowableChapter> {
        if (xmlBytes == null) return emptyList()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        }
        val html = StringBuilder()
        val plain = StringBuilder()
        val buffer = StringBuilder()
        var inParagraph = false
        var isHeading = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "p" || parser.name == "h") {
                        inParagraph = true
                        isHeading = parser.name == "h"
                        buffer.clear()
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inParagraph) buffer.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "p" || parser.name == "h") {
                        val text = buffer.toString().trim()
                        if (text.isNotEmpty()) {
                            val tag = if (isHeading) "h2" else "p"
                            html.append("<$tag>").append(escapeHtml(text)).append("</$tag>\n")
                            plain.append(text).append("\n\n")
                        }
                        inParagraph = false
                    }
                }
            }
            event = parser.next()
        }
        return listOf(ReflowableChapter(0, title, html.toString(), plain.toString()))
    }

    private fun parseXlsx(entries: Map<String, ByteArray>, title: String): List<ReflowableChapter> {
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }.orEmpty()
        val sheets = entries.entries
            .filter { it.key.startsWith("xl/worksheets/sheet") && it.key.endsWith(".xml") }
            .sortedBy { it.key }

        return sheets.mapIndexed { idx, (_, bytes) ->
            val rows = parseWorksheetRows(bytes, sharedStrings)
            val html = buildString {
                append("<h2>Лист ${idx + 1}</h2>\n<table>\n")
                for (row in rows) {
                    append("<tr>")
                    for (cell in row) {
                        append("<td>").append(escapeHtml(cell)).append("</td>")
                    }
                    append("</tr>\n")
                }
                append("</table>")
            }
            val plain = rows.joinToString("\n") { it.joinToString(" | ") }
            ReflowableChapter(idx, "$title — Лист ${idx + 1}", html, plain)
        }
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val parser = Xml.newPullParser().apply { setInput(ByteArrayInputStream(bytes), "UTF-8") }
        val strings = mutableListOf<String>()
        val current = StringBuilder()
        var inSi = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") {
                        inSi = true
                        current.clear()
                    } else if (inSi && parser.name == "t") {
                        current.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "si") {
                        strings.add(current.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    private fun parseWorksheetRows(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val parser = Xml.newPullParser().apply { setInput(ByteArrayInputStream(bytes), "UTF-8") }
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        var cellType: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> cellType = parser.getAttributeValue(null, "t")
                        "v" -> {
                            val raw = parser.nextText()
                            val value = if (cellType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            } else {
                                raw
                            }
                            currentRow.add(value)
                        }
                        "t" -> currentRow.add(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "row" && currentRow.isNotEmpty()) {
                        rows.add(currentRow)
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parsePptx(entries: Map<String, ByteArray>, title: String): List<ReflowableChapter> {
        val slides = entries.entries
            .filter { it.key.startsWith("ppt/slides/slide") && it.key.endsWith(".xml") }
            .sortedBy { Regex("\\d+").find(it.key)?.value?.toIntOrNull() ?: 0 }

        return slides.mapIndexed { idx, (_, bytes) ->
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                setInput(ByteArrayInputStream(bytes), "UTF-8")
            }
            val lines = mutableListOf<String>()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "t") {
                    val txt = parser.nextText().trim()
                    if (txt.isNotEmpty()) lines.add(txt)
                }
                event = parser.next()
            }
            val slideTitle = lines.firstOrNull()?.take(60) ?: "Слайд ${idx + 1}"
            val html = buildString {
                append("<h2>Слайд ${idx + 1}: ${escapeHtml(slideTitle)}</h2>\n")
                for (line in lines) {
                    append("<p>").append(escapeHtml(line)).append("</p>\n")
                }
            }
            ReflowableChapter(idx, "Слайд ${idx + 1}", html, lines.joinToString("\n"))
        }
    }

    private fun parseCoreMetadata(xmlBytes: ByteArray, fallbackTitle: String): BookMetadata {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        }
        var title: String? = null
        var creator: String? = null
        var language: String? = null
        var description: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "title" -> title = parser.nextText().trim().takeIf { it.isNotEmpty() }
                    "creator" -> creator = parser.nextText().trim().takeIf { it.isNotEmpty() }
                    "language" -> language = parser.nextText().trim().takeIf { it.isNotEmpty() }
                    "description" -> description = parser.nextText().trim().takeIf { it.isNotEmpty() }
                }
            }
            event = parser.next()
        }
        return BookMetadata(
            title = title ?: fallbackTitle,
            authors = listOfNotNull(creator),
            language = language,
            description = description
        )
    }

    private fun readSmallXmlEntries(
        stream: InputStream,
        filter: (String) -> Boolean
    ): Map<String, ByteArray> {
        val map = linkedMapOf<String, ByteArray>()
        var totalBytes = 0L
        stream.use { raw ->
            ZipInputStream(raw).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && filter(entry.name)) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val r = zis.read(buf)
                            if (r <= 0) break
                            totalBytes += r
                            require(totalBytes <= SafeFileGuard.MAX_ARCHIVE_TOTAL_BYTES) {
                                "Превышен лимит размера офисного документа"
                            }
                            out.write(buf, 0, r)
                        }
                        map[entry.name] = out.toByteArray()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return map
    }

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}
