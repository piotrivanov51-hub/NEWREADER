package com.ubr.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Локальное хранилище сжатых обложек книг в приватном каталоге приложения.
 */
@Singleton
class CoverStorage @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val coversDir: File
        get() = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }

    suspend fun saveCover(fingerprint: String, rawBytes: ByteArray): String? = withContext(Dispatchers.IO) {
        runCatching {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) return@runCatching null

            val targetWidth = 420
            var sampleSize = 1
            while (options.outWidth / (sampleSize * 2) >= targetWidth) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@runCatching null

            val targetFile = File(coversDir, "$fingerprint.jpg")
            FileOutputStream(targetFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)
            }
            bitmap.recycle()
            targetFile.absolutePath
        }.getOrNull()
    }
}
