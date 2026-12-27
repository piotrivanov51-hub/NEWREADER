package com.ubr.reader.translate

import android.content.Context
import android.content.Intent
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Офлайн-переводчик выделенного текста на базе ML Kit On-Device Translation
 * (русский, английский, румынский и другие языки) + переход во внешние переводчики.
 */
@Singleton
class OfflineTranslator @Inject constructor() {

    val supportedLanguages: Map<String, String> = linkedMapOf(
        TranslateLanguage.RUSSIAN to "Русский",
        TranslateLanguage.ENGLISH to "Английский",
        TranslateLanguage.ROMANIAN to "Румынский",
        TranslateLanguage.GERMAN to "Немецкий",
        TranslateLanguage.FRENCH to "Французский",
        TranslateLanguage.SPANISH to "Испанский"
    )

    suspend fun translateOffline(
        text: String,
        sourceLang: String = TranslateLanguage.ENGLISH,
        targetLang: String = TranslateLanguage.RUSSIAN
    ): Result<String> = suspendCancellableCoroutine { cont ->
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceLang)
            .setTargetLanguage(targetLang)
            .build()
        val translator = Translation.getClient(options)
        val conditions = DownloadConditions.Builder().build()

        translator.downloadModelIfNeeded(conditions)
            .addOnSuccessListener {
                translator.translate(text)
                    .addOnSuccessListener { translated ->
                        translator.close()
                        if (cont.isActive) cont.resume(Result.success(translated))
                    }
                    .addOnFailureListener { err ->
                        translator.close()
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }
            .addOnFailureListener { err ->
                translator.close()
                if (cont.isActive) cont.resume(Result.failure(err))
            }
    }

    fun openInExternalTranslator(context: Context, selectedText: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, selectedText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Перевести в другом приложении"))
    }
}
