package com.ubr.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.ubr.core.model.BookFormat
import com.ubr.database.entity.AnnotationType
import com.ubr.database.entity.BookCollectionCrossRef
import com.ubr.database.entity.BookEntity
import com.ubr.database.entity.BookReaderSettingsEntity
import com.ubr.database.entity.BookmarkAnnotationEntity
import com.ubr.database.entity.CollectionEntity
import com.ubr.database.entity.ReadingGoalEntity
import com.ubr.database.entity.ReadingSessionEntity
import com.ubr.database.entity.ScannedFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY COALESCE(last_opened_at, added_at) DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE last_opened_at IS NOT NULL ORDER BY last_opened_at DESC LIMIT :limit")
    fun observeRecentlyOpened(limit: Int = 20): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE progress_percent > 0.0 AND is_finished = 0 ORDER BY last_opened_at DESC")
    fun observeContinueReading(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE is_favorite = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE format = :format ORDER BY title COLLATE NOCASE ASC")
    fun observeByFormat(format: BookFormat): Flow<List<BookEntity>>

    @Query(
        """
        SELECT * FROM books
        WHERE title LIKE '%' || :query || '%'
           OR authors_display LIKE '%' || :query || '%'
           OR series_name LIKE '%' || :query || '%'
        ORDER BY title COLLATE NOCASE ASC
        """
    )
    fun searchBooks(query: String): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getById(bookId: Long): BookEntity?

    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeById(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE file_fingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(book: BookEntity): Long

    @Query(
        """
        UPDATE books
        SET progress_percent = :progressPercent,
            last_locator_json = :locatorJson,
            last_opened_at = :openedAt,
            is_finished = :isFinished
        WHERE id = :bookId
        """
    )
    suspend fun updateReadingProgress(
        bookId: Long,
        progressPercent: Float,
        locatorJson: String,
        openedAt: Long,
        isFinished: Boolean
    )

    @Query("UPDATE books SET is_favorite = :favorite WHERE id = :bookId")
    suspend fun setFavorite(bookId: Long, favorite: Boolean)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteFromLibrary(bookId: Long)

    @Query("SELECT COUNT(*) FROM books WHERE is_finished = 1")
    fun observeFinishedBooksCount(): Flow<Int>
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun createCollection(collection: CollectionEntity): Long

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addBookToCollection(crossRef: BookCollectionCrossRef)

    @Query("DELETE FROM book_collections WHERE book_id = :bookId AND collection_id = :collectionId")
    suspend fun removeBookFromCollection(bookId: Long, collectionId: Long)

    @Query(
        """
        SELECT b.* FROM books b
        INNER JOIN book_collections bc ON b.id = bc.book_id
        WHERE bc.collection_id = :collectionId
        ORDER BY bc.added_at DESC
        """
    )
    fun observeBooksInCollection(collectionId: Long): Flow<List<BookEntity>>
}

@Dao
interface BookmarkAnnotationDao {
    @Query("SELECT * FROM bookmarks_annotations WHERE book_id = :bookId ORDER BY created_at DESC")
    fun observeForBook(bookId: Long): Flow<List<BookmarkAnnotationEntity>>

    @Query("SELECT * FROM bookmarks_annotations WHERE book_id = :bookId AND type = :type ORDER BY created_at DESC")
    fun observeForBookByType(bookId: Long, type: AnnotationType): Flow<List<BookmarkAnnotationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BookmarkAnnotationEntity): Long

    @Query("DELETE FROM bookmarks_annotations WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BookReaderSettingsDao {
    @Query("SELECT * FROM book_reader_settings WHERE book_id = :bookId")
    fun observeForBook(bookId: Long): Flow<BookReaderSettingsEntity?>

    @Upsert
    suspend fun upsert(settings: BookReaderSettingsEntity)

    @Query("DELETE FROM book_reader_settings WHERE book_id = :bookId")
    suspend fun clearForBook(bookId: Long)
}

@Dao
interface StatisticsDao {
    @Insert
    suspend fun insertSession(session: ReadingSessionEntity): Long

    @Query("SELECT COALESCE(SUM(duration_seconds), 0) FROM reading_sessions")
    fun observeTotalReadingSeconds(): Flow<Long>

    @Query("SELECT COALESCE(SUM(pages_read), 0) FROM reading_sessions")
    fun observeTotalPagesRead(): Flow<Int>

    @Query("SELECT COALESCE(SUM(words_read), 0) FROM reading_sessions")
    fun observeTotalWordsRead(): Flow<Long>

    @Query("SELECT * FROM reading_sessions WHERE started_at >= :sinceEpochMs ORDER BY started_at DESC")
    fun observeSessionsSince(sinceEpochMs: Long): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_goals WHERE id = 1")
    fun observeGoal(): Flow<ReadingGoalEntity?>

    @Upsert
    suspend fun upsertGoal(goal: ReadingGoalEntity)
}

@Dao
interface ScannedFolderDao {
    @Query("SELECT * FROM scanned_folders ORDER BY display_name ASC")
    fun observeFolders(): Flow<List<ScannedFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: ScannedFolderEntity): Long

    @Query("UPDATE scanned_folders SET last_scanned_at = :timestamp WHERE id = :id")
    suspend fun markScanned(id: Long, timestamp: Long)

    @Query("DELETE FROM scanned_folders WHERE id = :id")
    suspend fun deleteFolder(id: Long)
}
