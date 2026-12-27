package com.ubr.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.ubr.archive.ArchiveReader
import com.ubr.core.engine.BookSource
import com.ubr.core.model.BookFormat
import com.ubr.core.security.SafeFileGuard
import com.ubr.database.dao.BookDao
import com.ubr.database.entity.BookEntity
import com.ubr.formats.FormatRegistry
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ImportSummary(
    val importedCount: Int,
    val skippedDuplicates: Int,
    val unsupportedCount: Int,
    val errorMessages: List<String>
)

/**
 * Импортёр книг и архивов через Android Storage Access Framework (SAF).
 * Поддерживает индексацию книг напрямую внутри ZIP/RAR/7Z/TAR/GZ архивов без копирования файлов.
 */
@Singleton
class BookImportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val formatRegistry: FormatRegistry,
    private val archiveReader: ArchiveReader,
    private val coverStorage: CoverStorage
) {
    suspend fun importUris(uris: List<Uri>): ImportSummary = withContext(Dispatchers.IO) {
        var imported = 0
        var duplicates = 0
        var unsupported = 0
        val errors = mutableListOf<String>()

        for (uri in uris) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val (displayName, sizeBytes) = queryFileMeta(uri)
            val format = BookFormat.fromFileName(displayName)
            if (format == null || format == BookFormat.UNSUPPORTED_DRM_OR_PROPRIETARY) {
                unsupported++
                continue
            }

            if (format.isArchive) {
                val entriesResult = archiveReader.listEntries(context, uri, displayName)
                entriesResult.onFailure { err ->
                    errors.add("$displayName: ${err.localizedMessage ?: "ошибка чтения архива"}")
                }.onSuccess { entries ->
                    val bookEntries = entries.filter { !it.isDirectory }.filter { entry ->
                        val entryFormat = BookFormat.fromFileName(entry.path)
                        entryFormat != null && !entryFormat.isArchive && entryFormat != BookFormat.UNSUPPORTED_DRM_OR_PROPRIETARY
                    }
                    if (bookEntries.isEmpty()) {
                        unsupported++
                    } else {
                        for (entry in bookEntries) {
                            val entryName = entry.path.substringAfterLast('/')
                            val entryFormat = BookFormat.fromFileName(entryName) ?: continue
                            val result = importSingleSource(
                                uri = uri,
                                displayName = entryName,
                                fileSize = entry.sizeBytes,
                                format = entryFormat,
                                archiveEntryPath = entry.path,
                                openStream = {
                                    archiveReader.openEntryStream(context, uri, displayName, entry.path).getOrThrow()
                                }
                            )
                            when (result) {
                                SingleImportOutcome.IMPORTED -> imported++
                                SingleImportOutcome.DUPLICATE -> duplicates++
                                is SingleImportOutcome.ERROR -> errors.add("$entryName: ${result.reason}")
                            }
                        }
                    }
                }
            } else {
                val result = importSingleSource(
                    uri = uri,
                    displayName = displayName,
                    fileSize = sizeBytes,
                    format = format,
                    archiveEntryPath = null,
                    openStream = {
                        context.contentResolver.openInputStream(uri)
                            ?: error("Не удалось открыть файл")
                    }
                )
                when (result) {
                    SingleImportOutcome.IMPORTED -> imported++
                    SingleImportOutcome.DUPLICATE -> duplicates++
                    is SingleImportOutcome.ERROR -> errors.add("$displayName: ${result.reason}")
                }
            }
        }

        ImportSummary(
            importedCount = imported,
            skippedDuplicates = duplicates,
            unsupportedCount = unsupported,
            errorMessages = errors
        )
    }

    private sealed interface SingleImportOutcome {
        data object IMPORTED : SingleImportOutcome
        data object DUPLICATE : SingleImportOutcome
        data class ERROR(val reason: String) : SingleImportOutcome
    }

    private suspend fun importSingleSource(
        uri: Uri,
        displayName: String,
        fileSize: Long,
        format: BookFormat,
        archiveEntryPath: String?,
        openStream: suspend () -> java.io.InputStream
    ): SingleImportOutcome = runCatching {
        val fingerprint = openStream().use { stream ->
            SafeFileGuard.computeFastFingerprint(stream, fileSize)
        }
        if (bookDao.findByFingerprint(fingerprint) != null) {
            return SingleImportOutcome.DUPLICATE
        }

        val source = BookSource(
            uri = uri,
            displayName = displayName,
            format = format,
            archiveEntryPath = archiveEntryPath
        )
        val engine = formatRegistry.engineFor(format)
        val metadata = engine?.extractMetadata(context, source, openStream)?.getOrNull()
        val title = metadata?.title?.takeIf { it.isNotBlank() }
            ?: displayName.removeSuffix(".fb2.zip").substringBeforeLast('.')
        val authorsDisplay = metadata?.authors?.joinToString(", ").orEmpty()
        val coverPath = metadata?.coverBytes?.let { coverStorage.saveCover(fingerprint, it) }

        val entity = BookEntity(
            uri = uri.toString(),
            archiveEntryPath = archiveEntryPath,
            fileFingerprint = fingerprint,
            format = format,
            title = title,
            authorsDisplay = authorsDisplay,
            seriesName = metadata?.seriesName,
            seriesIndex = metadata?.seriesIndex,
            genresDisplay = metadata?.genres?.joinToString(", ").orEmpty(),
            language = metadata?.language,
            description = metadata?.description,
            coverPath = coverPath,
            fileSizeBytes = fileSize,
            pageCount = metadata?.pageCount ?: 0,
            addedAt = System.currentTimeMillis()
        )
        val rowId = bookDao.insert(entity)
        if (rowId == -1L) SingleImportOutcome.DUPLICATE else SingleImportOutcome.IMPORTED
    }.getOrElse { err ->
        SingleImportOutcome.ERROR(err.localizedMessage ?: "неизвестная ошибка")
    }

    private fun queryFileMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "book"
        var size = 0L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }
}
