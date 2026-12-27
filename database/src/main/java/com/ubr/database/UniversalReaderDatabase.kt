package com.ubr.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.ubr.core.model.BookFormat
import com.ubr.database.dao.BookDao
import com.ubr.database.dao.BookReaderSettingsDao
import com.ubr.database.dao.BookmarkAnnotationDao
import com.ubr.database.dao.CollectionDao
import com.ubr.database.dao.ScannedFolderDao
import com.ubr.database.dao.StatisticsDao
import com.ubr.database.entity.AnnotationType
import com.ubr.database.entity.BookCollectionCrossRef
import com.ubr.database.entity.BookEntity
import com.ubr.database.entity.BookReaderSettingsEntity
import com.ubr.database.entity.BookmarkAnnotationEntity
import com.ubr.database.entity.CollectionEntity
import com.ubr.database.entity.ReadingGoalEntity
import com.ubr.database.entity.ReadingSessionEntity
import com.ubr.database.entity.ScannedFolderEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

class UbrTypeConverters {
    @TypeConverter
    fun fromBookFormat(value: BookFormat): String = value.name

    @TypeConverter
    fun toBookFormat(value: String): BookFormat =
        runCatching { BookFormat.valueOf(value) }.getOrDefault(BookFormat.TXT)

    @TypeConverter
    fun fromAnnotationType(value: AnnotationType): String = value.name

    @TypeConverter
    fun toAnnotationType(value: String): AnnotationType =
        runCatching { AnnotationType.valueOf(value) }.getOrDefault(AnnotationType.BOOKMARK)
}

@Database(
    entities = [
        BookEntity::class,
        CollectionEntity::class,
        BookCollectionCrossRef::class,
        BookmarkAnnotationEntity::class,
        BookReaderSettingsEntity::class,
        ReadingSessionEntity::class,
        ReadingGoalEntity::class,
        ScannedFolderEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(UbrTypeConverters::class)
abstract class UniversalReaderDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun collectionDao(): CollectionDao
    abstract fun bookmarkAnnotationDao(): BookmarkAnnotationDao
    abstract fun bookReaderSettingsDao(): BookReaderSettingsDao
    abstract fun statisticsDao(): StatisticsDao
    abstract fun scannedFolderDao(): ScannedFolderDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): UniversalReaderDatabase =
        Room.databaseBuilder(
            context,
            UniversalReaderDatabase::class.java,
            "universal_book_reader.db"
        ).build()

    @Provides fun provideBookDao(db: UniversalReaderDatabase): BookDao = db.bookDao()
    @Provides fun provideCollectionDao(db: UniversalReaderDatabase): CollectionDao = db.collectionDao()
    @Provides fun provideBookmarkAnnotationDao(db: UniversalReaderDatabase): BookmarkAnnotationDao = db.bookmarkAnnotationDao()
    @Provides fun provideBookReaderSettingsDao(db: UniversalReaderDatabase): BookReaderSettingsDao = db.bookReaderSettingsDao()
    @Provides fun provideStatisticsDao(db: UniversalReaderDatabase): StatisticsDao = db.statisticsDao()
    @Provides fun provideScannedFolderDao(db: UniversalReaderDatabase): ScannedFolderDao = db.scannedFolderDao()
}
