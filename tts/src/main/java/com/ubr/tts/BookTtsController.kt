package com.ubr.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class TtsState(
    val isInitialized: Boolean = false,
    val isSpeaking: Boolean = false,
    val isPaused: Boolean = false,
    val speechRate: Float = 1.0f,
    val currentParagraphIndex: Int = 0,
    val totalParagraphs: Int = 0,
    val availableOfflineVoices: List<String> = emptyList(),
    val selectedVoiceName: String? = null
)

/**
 * Контроллер озвучивания книг через системный Android TextToSpeech.
 * Поддерживает выбор офлайн-голосов, настройку скорости, паузу и навигацию по абзацам.
 */
@Singleton
class BookTtsController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var paragraphs: List<String> = emptyList()
    private var voiceMap: Map<String, Voice> = emptyMap()

    fun initialize(onReady: (() -> Unit)? = null) {
        if (tts != null && _state.value.isInitialized) {
            onReady?.invoke()
            return
        }
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.language = Locale("ru", "RU")
                val offlineVoices = engine.voices
                    ?.filter { !it.isNetworkConnectionRequired }
                    ?.sortedBy { it.name }
                    .orEmpty()
                voiceMap = offlineVoices.associateBy { it.name }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        val idx = utteranceId?.removePrefix("p_")?.toIntOrNull() ?: return
                        _state.update { it.copy(isSpeaking = true, isPaused = false, currentParagraphIndex = idx) }
                    }

                    override fun onDone(utteranceId: String?) {
                        val idx = utteranceId?.removePrefix("p_")?.toIntOrNull() ?: return
                        if (!_state.value.isPaused && idx + 1 < paragraphs.size) {
                            speakParagraph(idx + 1)
                        } else if (idx + 1 >= paragraphs.size) {
                            _state.update { it.copy(isSpeaking = false, isPaused = false) }
                        }
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onError(utteranceId: String?) {
                        _state.update { it.copy(isSpeaking = false) }
                    }
                })
                _state.update {
                    it.copy(
                        isInitialized = true,
                        availableOfflineVoices = offlineVoices.map { v -> v.name },
                        selectedVoiceName = engine.voice?.name
                    )
                }
                onReady?.invoke()
            }
        }
    }

    fun startReading(plainText: String, startParagraph: Int = 0) {
        paragraphs = plainText
            .split(Regex("\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return

        _state.update {
            it.copy(
                totalParagraphs = paragraphs.size,
                currentParagraphIndex = startParagraph.coerceIn(0, paragraphs.lastIndex),
                isPaused = false
            )
        }
        initialize {
            speakParagraph(_state.value.currentParagraphIndex)
        }
    }

    fun pause() {
        _state.update { it.copy(isPaused = true, isSpeaking = false) }
        tts?.stop()
    }

    fun resume() {
        if (paragraphs.isEmpty()) return
        _state.update { it.copy(isPaused = false) }
        speakParagraph(_state.value.currentParagraphIndex)
    }

    fun nextParagraph() {
        val next = (_state.value.currentParagraphIndex + 1).coerceAtMost((paragraphs.size - 1).coerceAtLeast(0))
        speakParagraph(next)
    }

    fun previousParagraph() {
        val prev = (_state.value.currentParagraphIndex - 1).coerceAtLeast(0)
        speakParagraph(prev)
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.5f)
        tts?.setSpeechRate(clamped)
        _state.update { it.copy(speechRate = clamped) }
    }

    fun selectVoice(voiceName: String) {
        val voice = voiceMap[voiceName] ?: return
        tts?.voice = voice
        _state.update { it.copy(selectedVoiceName = voiceName) }
    }

    fun stop() {
        tts?.stop()
        _state.update { it.copy(isSpeaking = false, isPaused = false, currentParagraphIndex = 0) }
    }

    private fun speakParagraph(index: Int) {
        val engine = tts ?: return
        if (index !in paragraphs.indices) return
        engine.setSpeechRate(_state.value.speechRate)
        engine.speak(paragraphs[index], TextToSpeech.QUEUE_FLUSH, null, "p_$index")
    }
}
