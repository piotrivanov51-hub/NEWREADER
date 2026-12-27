package com.ubr.formats.util

import org.mozilla.universalchardet.UniversalDetector
import java.nio.charset.Charset

/**
 * Автоматическое определение кодировки (UTF-8, Windows-1251, KOI8-R, UTF-16).
 */
object EncodingDetector {

    fun detectCharset(bytes: ByteArray): Charset {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return Charsets.UTF_8
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return Charsets.UTF_16LE
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return Charsets.UTF_16BE
        }

        val detector = UniversalDetector(null)
        val sampleLength = minOf(bytes.size, 65_536)
        detector.handleData(bytes, 0, sampleLength)
        detector.dataEnd()
        val detectedName = detector.detectedCharset
        detector.reset()

        return if (detectedName != null) {
            runCatching { Charset.forName(detectedName) }.getOrDefault(Charsets.UTF_8)
        } else {
            Charsets.UTF_8
        }
    }

    fun decodeText(bytes: ByteArray): String {
        val charset = detectCharset(bytes)
        return String(bytes, charset).removePrefix("\uFEFF")
    }
}
