package com.ubr.core.model

import kotlinx.serialization.Serializable

/**
 * Семантический локатор позиции чтения.
 * Устойчив к изменению размера шрифта, полей и ориентации экрана.
 */
@Serializable
data class BookLocator(
    val chapterIndex: Int = 0,
    val chapterHref: String? = null,
    val chapterTitle: String? = null,
    val charOffset: Int = 0,
    val pageIndex: Int = 0,
    val totalPages: Int = 0,
    val totalProgression: Float = 0f, // 0.0f .. 1.0f
    val cfi: String? = null
)

@Serializable
data class TocItem(
    val id: String,
    val title: String,
    val chapterIndex: Int,
    val href: String? = null,
    val pageIndex: Int? = null,
    val level: Int = 0
)

@Serializable
data class BookMetadata(
    val title: String,
    val authors: List<String> = emptyList(),
    val seriesName: String? = null,
    val seriesIndex: Float? = null,
    val genres: List<String> = emptyList(),
    val language: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    val pageCount: Int = 0,
    val coverBytes: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BookMetadata) return false
        return title == other.title &&
            authors == other.authors &&
            seriesName == other.seriesName &&
            seriesIndex == other.seriesIndex &&
            genres == other.genres &&
            language == other.language &&
            description == other.description &&
            publisher == other.publisher &&
            pageCount == other.pageCount &&
            coverBytes.contentEquals(other.coverBytes)
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + authors.hashCode()
        result = 31 * result + (seriesName?.hashCode() ?: 0)
        result = 31 * result + (seriesIndex?.hashCode() ?: 0)
        result = 31 * result + genres.hashCode()
        result = 31 * result + (language?.hashCode() ?: 0)
        result = 31 * result + (description?.hashCode() ?: 0)
        result = 31 * result + (publisher?.hashCode() ?: 0)
        result = 31 * result + pageCount
        result = 31 * result + (coverBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class BookSummary(
    val id: Long,
    val uri: String,
    val archiveEntryPath: String?,
    val format: BookFormat,
    val title: String,
    val authors: List<String>,
    val seriesName: String?,
    val seriesIndex: Float?,
    val coverPath: String?,
    val fileSizeBytes: Long,
    val progressPercent: Float,
    val isFavorite: Boolean,
    val addedAtEpochMs: Long,
    val lastOpenedAtEpochMs: Long?
)
