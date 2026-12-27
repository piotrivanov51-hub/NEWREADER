package com.ubr.formats.engines

import android.content.Context
import com.ubr.core.engine.BookSource
import com.ubr.core.engine.FormatEngine
import com.ubr.core.engine.OpenedDocument
import com.ubr.core.engine.ReflowableChapter
import com.ubr.core.model.BookFormat
import com.ubr.core.model.BookMetadata
import com.ubr.core.model.TocItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Нативный Kotlin-парсер RTF с поддержкой кириллических кодовых страниц (\ansicpg1251),
 * Unicode-последовательностей (\uN), абзацев и фильтрацией служебных групп (fonttbl, colortbl, stylesheet).
 */
@Singleton
class RtfDocumentEngine @Inject constructor() : FormatEngine {

    override val supportedFormats: Set<BookFormat> = setOf(BookFormat.RTF)

    override suspend fun extractMetadata(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<BookMetadata> = Result.success(
        BookMetadata(title = source.displayName.substringBeforeLast('.'))
    )

    override suspend fun openDocument(
        context: Context,
        source: BookSource,
        openStream: suspend () -> InputStream
    ): Result<OpenedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = openStream().use { it.readBytes() }.toString(Charsets.ISO_8859_1)
            val plain = parseRtfToPlainText(raw)
            val title = source.displayName.substringBeforeLast('.')
            val paragraphs = plain.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
            val html = buildString {
                for (p in paragraphs) {
                    append("<p>")
                    append(p.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
                    append("</p>\n")
                }
            }
            val chapter = ReflowableChapter(0, title, html, plain)
            InMemoryReflowableDocument(
                metadata = BookMetadata(title = title, pageCount = 1),
                toc = listOf(TocItem("ch_0", title, 0)),
                chapters = listOf(chapter)
            )
        }
    }

    internal fun parseRtfToPlainText(rtf: String): String {
        val ignoredDestinations = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
            "header", "footer", "headerl", "headerr", "footerl", "footerr",
            "listtable", "listoverridetable", "revtbl", "rsidtbl", "generator",
            "themedata", "colorschememapping", "datastore", "latentstyles"
        )
        var charset: Charset = Charset.forName("windows-1251")
        var ucSkip = 1
        var i = 0
        val n = rtf.length
        val out = StringBuilder()
        val hexBuf = ByteArrayOutputStream()

        data class GroupState(val uc: Int, val skip: Boolean)
        val stack = ArrayDeque<GroupState>()
        var skipping = false

        fun flushHex() {
            if (hexBuf.size() > 0) {
                if (!skipping) {
                    out.append(String(hexBuf.toByteArray(), charset))
                }
                hexBuf.reset()
            }
        }

        while (i < n) {
            val c = rtf[i]
            when (c) {
                '{' -> {
                    flushHex()
                    stack.addLast(GroupState(ucSkip, skipping))
                    i++
                }
                '}' -> {
                    flushHex()
                    if (stack.isNotEmpty()) {
                        val prev = stack.removeLast()
                        ucSkip = prev.uc
                        skipping = prev.skip
                    }
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= n) break
                    val next = rtf[i]
                    when {
                        next == '\'' && i + 2 < n -> {
                            val hex = rtf.substring(i + 1, i + 3).toIntOrNull(16)
                            if (hex != null) hexBuf.write(hex)
                            i += 3
                        }
                        next == '*' -> {
                            flushHex()
                            skipping = true
                            i++
                        }
                        next == '\\' || next == '{' || next == '}' -> {
                            flushHex()
                            if (!skipping) out.append(next)
                            i++
                        }
                        next == '~' -> {
                            flushHex()
                            if (!skipping) out.append('\u00A0')
                            i++
                        }
                        next == '\n' || next == '\r' -> {
                            flushHex()
                            if (!skipping) out.append('\n')
                            i++
                        }
                        next.isLetter() -> {
                            flushHex()
                            val wordStart = i
                            while (i < n && rtf[i].isLetter()) i++
                            val word = rtf.substring(wordStart, i)
                            var sign = 1
                            if (i < n && rtf[i] == '-') {
                                sign = -1
                                i++
                            }
                            val numStart = i
                            while (i < n && rtf[i].isDigit()) i++
                            val param = if (i > numStart) rtf.substring(numStart, i).toIntOrNull()?.times(sign) else null
                            if (i < n && rtf[i] == ' ') i++

                            when (word) {
                                "ansicpg" -> {
                                    if (param != null) {
                                        charset = runCatching { Charset.forName("windows-$param") }
                                            .getOrDefault(charset)
                                    }
                                }
                                "uc" -> if (param != null && param >= 0) ucSkip = param
                                "u" -> {
                                    if (param != null && !skipping) {
                                        val code = if (param < 0) param + 65536 else param
                                        out.append(code.toChar())
                                    }
                                    var toSkip = ucSkip
                                    while (toSkip > 0 && i < n) {
                                        if (rtf[i] == '\\' && i + 3 < n && rtf[i + 1] == '\'') {
                                            i += 4
                                        } else {
                                            i++
                                        }
                                        toSkip--
                                    }
                                }
                                "par", "line" -> if (!skipping) out.append('\n')
                                "tab" -> if (!skipping) out.append('\t')
                                "emdash" -> if (!skipping) out.append('—')
                                "endash" -> if (!skipping) out.append('–')
                                "lquote" -> if (!skipping) out.append('‘')
                                "rquote" -> if (!skipping) out.append('’')
                                "ldblquote" -> if (!skipping) out.append('«')
                                "rdblquote" -> if (!skipping) out.append('»')
                                else -> if (word in ignoredDestinations) skipping = true
                            }
                        }
                        else -> i++
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    flushHex()
                    if (!skipping) out.append(c)
                    i++
                }
            }
        }
        flushHex()
        return out.toString().trim()
    }
}
