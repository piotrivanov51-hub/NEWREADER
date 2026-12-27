package com.ubr.core.security

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Защита от уязвимостей архивов (Zip-Slip, Zip-Bomb) и вычисление хеша для дедупликации книг.
 */
object SafeFileGuard {

    const val MAX_ARCHIVE_ENTRY_BYTES: Long = 100L * 1024L * 1024L // 100 МБ на одну запись
    const val MAX_ARCHIVE_TOTAL_BYTES: Long = 512L * 1024L * 1024L // 512 МБ суммарно

    /**
     * Проверяет, что распакованный путь не выходит за пределы целевой директории (защита от Zip-Slip).
     */
    fun resolveSafeChild(targetDir: File, entryName: String): File {
        val normalized = entryName.replace('\\', '/').trimStart('/')
        val candidate = File(targetDir, normalized)
        val canonicalDir = targetDir.canonicalPath + File.separator
        val canonicalCandidate = candidate.canonicalPath
        require(canonicalCandidate.startsWith(canonicalDir)) {
            "Небезопасный путь в архиве (Zip-Slip): $entryName"
        }
        return candidate
    }

    /**
     * Вычисляет быстрый SHA-256 от первых 64 КБ + размера файла для надёжной дедупликации в библиотеке.
     */
    fun computeFastFingerprint(inputStream: InputStream, fileSize: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var remaining = 65536
        while (remaining > 0) {
            val read = inputStream.read(buffer, 0, minOf(buffer.size, remaining))
            if (read <= 0) break
            digest.update(buffer, 0, read)
            remaining -= read
        }
        digest.update(fileSize.toString().toByteArray())
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
