package com.ubr.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ubr.core.model.BookFormat

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["file_fingerprint"], unique = true),
        Index(value = ["title"]),
        Index(value = ["last_opened_at"]),
        Index(value = ["added_at"]),
        Index(value = ["format"])
    ]
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "uri") val uri: String,
    @ColumnInfo(name = "archive_entry_path") val archiveEntryPath: String? = null,
    @ColumnInfo(name = "file_fingerprint") val fileFingerprint: String,
    @ColumnInfo(name = "format") val format: BookFormat,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "authors_display") val authorsDisplay: String,
    @ColumnInfo(name = "series_name") val seriesName: String? = null,
    @ColumnInfo(name = "series_index") val seriesIndex: Float? = null,
    @ColumnInfo(name = "genres_display") val genresDisplay: String = "",
    @ColumnInfo(name = "language") val language: String? = null,
    @ColumnInfo(name = "description") val description: String? = null,
    @ColumnInfo(name = "cover_path") val coverPath: String? = null,
    @ColumnInfo(name = "file_size_bytes") val fileSizeBytes: Long,
    @ColumnInfo(name = "page_count") val pageCount: Int = 0,
    @ColumnInfo(name = "progress_percent") val progressPercent: Float = 0f,
    @ColumnInfo(name = "last_locator_json") val lastLocatorJson: String? = null,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean = false,
    @ColumnInfo(name = "is_finished") val isFinished: Boolean = false,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    @ColumnInfo(name = "last_opened_at") val lastOpenedAt: Long? = null
)

@Entity(
    tableName = "collections",
    indices = [Index(value = ["name"], unique = true)]
)
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(
    tableName = "book_collections",
    primaryKeys = ["book_id", "collection_id"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collection_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("collection_id")]
)
data class BookCollectionCrossRef(
    @ColumnInfo(name = "book_id") val bookId: Long,
    @ColumnInfo(name = "collection_id") val collectionId: Long,
    @ColumnInfo(name = "added_at") val addedAt: Long
)

enum class AnnotationType {
    BOOKMARK,
    HIGHLIGHT,
    NOTE
}

@Entity(
    tableName = "bookmarks_annotations",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("book_id"), Index("created_at")]
)
data class BookmarkAnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "book_id") val bookId: Long,
    @ColumnInfo(name = "type") val type: AnnotationType,
    @ColumnInfo(name = "locator_json") val locatorJson: String,
    @ColumnInfo(name = "chapter_title") val chapterTitle: String? = null,
    @ColumnInfo(name = "quote_text") val quoteText: String? = null,
    @ColumnInfo(name = "note_text") val noteText: String? = null,
    @ColumnInfo(name = "color_argb") val colorArgb: Long = 0xFFFFEB3B,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(
    tableName = "book_reader_settings",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BookReaderSettingsEntity(
    @PrimaryKey @ColumnInfo(name = "book_id") val bookId: Long,
    @ColumnInfo(name = "font_size_sp") val fontSizeSp: Float? = null,
    @ColumnInfo(name = "font_family") val fontFamily: String? = null,
    @ColumnInfo(name = "line_height_multiplier") val lineHeightMultiplier: Float? = null,
    @ColumnInfo(name = "horizontal_margin_dp") val horizontalMarginDp: Int? = null,
    @ColumnInfo(name = "theme_preset") val themePreset: String? = null,
    @ColumnInfo(name = "scroll_mode") val scrollMode: String? = null
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("book_id"), Index("started_at")]
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "book_id") val bookId: Long,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Long,
    @ColumnInfo(name = "pages_read") val pagesRead: Int,
    @ColumnInfo(name = "words_read") val wordsRead: Int
)

@Entity(tableName = "reading_goals")
data class ReadingGoalEntity(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "daily_minutes_target") val dailyMinutesTarget: Int = 30,
    @ColumnInfo(name = "yearly_books_target") val yearlyBooksTarget: Int = 24
)

@Entity(
    tableName = "scanned_folders",
    indices = [Index(value = ["tree_uri"], unique = true)]
)
data class ScannedFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "tree_uri") val treeUri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "auto_scan_enabled") val autoScanEnabled: Boolean = true,
    @ColumnInfo(name = "last_scanned_at") val lastScannedAt: Long? = null
)
