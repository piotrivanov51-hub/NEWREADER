package com.ubr.core.model

import kotlinx.serialization.Serializable

/**
 * Классификация поддерживаемых форматов согласно Стратегии A (Permissive).
 */
@Serializable
enum class BookFormat(
    val extensions: Set<String>,
    val mimeTypes: Set<String>,
    val displayName: String,
    val isFixedLayout: Boolean,
    val isArchive: Boolean = false
) {
    EPUB(
        extensions = setOf("epub"),
        mimeTypes = setOf("application/epub+zip"),
        displayName = "EPUB",
        isFixedLayout = false
    ),
    FB2(
        extensions = setOf("fb2"),
        mimeTypes = setOf("application/x-fictionbook+xml", "text/xml"),
        displayName = "FB2",
        isFixedLayout = false
    ),
    FB2_ZIP(
        extensions = setOf("fb2.zip"),
        mimeTypes = setOf("application/x-zip-compressed-fb2"),
        displayName = "FB2.ZIP",
        isFixedLayout = false
    ),
    FB3(
        extensions = setOf("fb3"),
        mimeTypes = setOf("application/x-fictionbook3+zip"),
        displayName = "FB3",
        isFixedLayout = false
    ),
    PDF(
        extensions = setOf("pdf"),
        mimeTypes = setOf("application/pdf"),
        displayName = "PDF",
        isFixedLayout = true
    ),
    TXT(
        extensions = setOf("txt", "log"),
        mimeTypes = setOf("text/plain"),
        displayName = "TXT",
        isFixedLayout = false
    ),
    MARKDOWN(
        extensions = setOf("md", "markdown"),
        mimeTypes = setOf("text/markdown", "text/x-markdown"),
        displayName = "Markdown",
        isFixedLayout = false
    ),
    HTML(
        extensions = setOf("html", "htm", "xhtml"),
        mimeTypes = setOf("text/html", "application/xhtml+xml"),
        displayName = "HTML",
        isFixedLayout = false
    ),
    XML(
        extensions = setOf("xml"),
        mimeTypes = setOf("application/xml", "text/xml"),
        displayName = "XML",
        isFixedLayout = false
    ),
    RTF(
        extensions = setOf("rtf"),
        mimeTypes = setOf("application/rtf", "text/rtf"),
        displayName = "RTF",
        isFixedLayout = false
    ),
    DOCX(
        extensions = setOf("docx"),
        mimeTypes = setOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        displayName = "DOCX",
        isFixedLayout = false
    ),
    ODT(
        extensions = setOf("odt"),
        mimeTypes = setOf("application/vnd.oasis.opendocument.text"),
        displayName = "ODT",
        isFixedLayout = false
    ),
    XLSX(
        extensions = setOf("xlsx"),
        mimeTypes = setOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        displayName = "XLSX",
        isFixedLayout = false
    ),
    PPTX(
        extensions = setOf("pptx"),
        mimeTypes = setOf("application/vnd.openxmlformats-officedocument.presentationml.presentation"),
        displayName = "PPTX",
        isFixedLayout = false
    ),
    MOBI(
        extensions = setOf("mobi", "azw", "azw3", "prc", "pdb"),
        mimeTypes = setOf("application/x-mobipocket-ebook", "application/vnd.amazon.ebook"),
        displayName = "MOBI/AZW3",
        isFixedLayout = false
    ),
    CBZ(
        extensions = setOf("cbz"),
        mimeTypes = setOf("application/vnd.comicbook+zip", "application/x-cbz"),
        displayName = "CBZ",
        isFixedLayout = true
    ),
    CBR(
        extensions = setOf("cbr"),
        mimeTypes = setOf("application/vnd.comicbook-rar", "application/x-cbr"),
        displayName = "CBR",
        isFixedLayout = true
    ),
    CBT(
        extensions = setOf("cbt"),
        mimeTypes = setOf("application/x-cbt"),
        displayName = "CBT",
        isFixedLayout = true
    ),
    CB7(
        extensions = setOf("cb7"),
        mimeTypes = setOf("application/x-cb7"),
        displayName = "CB7",
        isFixedLayout = true
    ),
    IMAGE(
        extensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif", "tif", "tiff"),
        mimeTypes = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp", "image/heic", "image/avif", "image/tiff"),
        displayName = "Изображение",
        isFixedLayout = true
    ),
    ARCHIVE(
        extensions = setOf("zip", "rar", "7z", "tar", "gz", "tgz"),
        mimeTypes = setOf("application/zip", "application/vnd.rar", "application/x-7z-compressed", "application/x-tar", "application/gzip"),
        displayName = "Архив",
        isFixedLayout = false,
        isArchive = true
    ),
    UNSUPPORTED_DRM_OR_PROPRIETARY(
        extensions = setOf("kfx", "lit", "djvu", "xps", "oxps", "doc", "chm"),
        mimeTypes = emptySet(),
        displayName = "Ограниченный формат",
        isFixedLayout = true
    );

    companion object {
        fun fromFileName(fileName: String): BookFormat? {
            val lower = fileName.lowercase().trim()
            if (lower.endsWith(".fb2.zip")) return FB2_ZIP
            val ext = lower.substringAfterLast('.', "")
            if (ext.isEmpty()) return null
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}
