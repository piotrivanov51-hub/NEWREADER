package com.ubr.archive

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.ubr.core.security.SafeFileGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ArchiveEntryInfo(
    val path: String,
    val sizeBytes: Long,
    val isDirectory: Boolean
)

/**
 * Безопасное чтение архивов ZIP, RAR/RAR5, 7Z, TAR, GZ.
 * Использует java.util.zip для ZIP, Apache Commons Compress для TAR/GZ и нативный libarchive (BSD-2) для RAR/7Z.
 */
@Singleton
class ArchiveReader @Inject constructor() {

    suspend fun listEntries(
        context: Context,
        uri: Uri,
        fileName: String
    ): Result<List<ArchiveEntryInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val lower = fileName.lowercase()
            when {
                lower.endsWith(".zip") || lower.endsWith(".cbz") || lower.endsWith(".fb2.zip") -> {
                    listZipEntries(context, uri)
                }
                lower.endsWith(".tar") || lower.endsWith(".cbt") -> {
                    listTarEntries(context, uri, gzipped = false)
                }
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
                    listTarEntries(context, uri, gzipped = true)
                }
                else -> {
                    listLibArchiveEntries(context, uri)
                }
            }
        }
    }

    suspend fun openEntryStream(
        context: Context,
        uri: Uri,
        fileName: String,
        entryPath: String
    ): Result<InputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val lower = fileName.lowercase()
            val bytes = when {
                lower.endsWith(".zip") || lower.endsWith(".cbz") || lower.endsWith(".fb2.zip") -> {
                    readZipEntryBytes(context, uri, entryPath)
                }
                lower.endsWith(".tar") || lower.endsWith(".cbt") -> {
                    readTarEntryBytes(context, uri, entryPath, gzipped = false)
                }
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
                    readTarEntryBytes(context, uri, entryPath, gzipped = true)
                }
                else -> {
                    readLibArchiveEntryBytes(context, uri, entryPath)
                }
            }
            ByteArrayInputStream(bytes)
        }
    }

    private fun listZipEntries(context: Context, uri: Uri): List<ArchiveEntryInfo> {
        val result = mutableListOf<ArchiveEntryInfo>()
        val tempGuard = File(context.cacheDir, "archive_guard")
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val safeName = entry.name
                    SafeFileGuard.resolveSafeChild(tempGuard, safeName)
                    result.add(
                        ArchiveEntryInfo(
                            path = safeName,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            isDirectory = entry.isDirectory
                        )
                    )
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return result
    }

    private fun readZipEntryBytes(context: Context, uri: Uri, entryPath: String): ByteArray {
        val tempGuard = File(context.cacheDir, "archive_guard")
        SafeFileGuard.resolveSafeChild(tempGuard, entryPath)
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == entryPath) {
                        return readBoundedBytes(zis, SafeFileGuard.MAX_ARCHIVE_ENTRY_BYTES)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        error("Запись '$entryPath' не найдена в ZIP-архиве")
    }

    private fun listTarEntries(context: Context, uri: Uri, gzipped: Boolean): List<ArchiveEntryInfo> {
        val result = mutableListOf<ArchiveEntryInfo>()
        val tempGuard = File(context.cacheDir, "archive_guard")
        context.contentResolver.openInputStream(uri)?.use { raw ->
            val buffered = BufferedInputStream(raw)
            val stream = if (gzipped) GzipCompressorInputStream(buffered) else buffered
            TarArchiveInputStream(stream).use { tis ->
                var entry = tis.nextEntry
                while (entry != null) {
                    SafeFileGuard.resolveSafeChild(tempGuard, entry.name)
                    result.add(
                        ArchiveEntryInfo(
                            path = entry.name,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            isDirectory = entry.isDirectory
                        )
                    )
                    entry = tis.nextEntry
                }
            }
        }
        return result
    }

    private fun readTarEntryBytes(
        context: Context,
        uri: Uri,
        entryPath: String,
        gzipped: Boolean
    ): ByteArray {
        val tempGuard = File(context.cacheDir, "archive_guard")
        SafeFileGuard.resolveSafeChild(tempGuard, entryPath)
        context.contentResolver.openInputStream(uri)?.use { raw ->
            val buffered = BufferedInputStream(raw)
            val stream = if (gzipped) GzipCompressorInputStream(buffered) else buffered
            TarArchiveInputStream(stream).use { tis ->
                var entry = tis.nextEntry
                while (entry != null) {
                    if (entry.name == entryPath) {
                        return readBoundedBytes(tis, SafeFileGuard.MAX_ARCHIVE_ENTRY_BYTES)
                    }
                    entry = tis.nextEntry
                }
            }
        }
        error("Запись '$entryPath' не найдена в TAR-архиве")
    }

    private fun listLibArchiveEntries(context: Context, uri: Uri): List<ArchiveEntryInfo> {
        val result = mutableListOf<ArchiveEntryInfo>()
        val tempGuard = File(context.cacheDir, "archive_guard")
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: error("Не удалось открыть архив через SAF")
        pfd.use { descriptor ->
            val archive = Archive.readNew()
            try {
                Archive.readSupportFilterAll(archive)
                Archive.readSupportFormatAll(archive)
                Archive.readOpenFd(archive, descriptor.fd, 65536)
                while (true) {
                    val entry = Archive.readNextHeader(archive)
                    if (entry == 0L) break
                    val path = ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.decodeToString() ?: continue
                    SafeFileGuard.resolveSafeChild(tempGuard, path)
                    val isDir = (ArchiveEntry.filetype(entry) and 0xF000) == 0x4000
                    val size = ArchiveEntry.size(entry).coerceAtLeast(0L)
                    result.add(ArchiveEntryInfo(path = path, sizeBytes = size, isDirectory = isDir))
                    Archive.readDataSkip(archive)
                }
            } finally {
                Archive.readFree(archive)
            }
        }
        return result
    }

    private fun readLibArchiveEntryBytes(
        context: Context,
        uri: Uri,
        entryPath: String
    ): ByteArray {
        val tempGuard = File(context.cacheDir, "archive_guard")
        SafeFileGuard.resolveSafeChild(tempGuard, entryPath)
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: error("Не удалось открыть архив через SAF")
        pfd.use { descriptor ->
            val archive = Archive.readNew()
            try {
                Archive.readSupportFilterAll(archive)
                Archive.readSupportFormatAll(archive)
                Archive.readOpenFd(archive, descriptor.fd, 65536)
                while (true) {
                    val entry = Archive.readNextHeader(archive)
                    if (entry == 0L) break
                    val path = ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.decodeToString()
                    if (path == entryPath) {
                        val out = ByteArrayOutputStream()
                        val buffer = ByteBuffer.allocateDirect(16384)
                        val chunk = ByteArray(16384)
                        var total = 0L
                        while (true) {
                            buffer.clear()
                            val read = Archive.readData(archive, buffer)
                            if (read <= 0L) break
                            total += read
                            require(total <= SafeFileGuard.MAX_ARCHIVE_ENTRY_BYTES) {
                                "Превышен безопасный лимит размера файла в архиве"
                            }
                            buffer.flip()
                            val count = read.toInt()
                            buffer.get(chunk, 0, count)
                            out.write(chunk, 0, count)
                        }
                        return out.toByteArray()
                    }
                    Archive.readDataSkip(archive)
                }
            } finally {
                Archive.readFree(archive)
            }
        }
        error("Запись '$entryPath' не найдена в архиве")
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            require(total <= maxBytes) {
                "Превышен безопасный лимит распаковки файла ($maxBytes байт)"
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
