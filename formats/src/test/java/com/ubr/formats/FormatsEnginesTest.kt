package com.ubr.formats

import com.ubr.formats.engines.RtfDocumentEngine
import com.ubr.formats.util.EncodingDetector
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class FormatsEnginesTest {

    @Test
    fun `RtfDocumentEngine decodes Cyrillic windows-1251 escapes and skips fonttbl`() {
        val engine = RtfDocumentEngine()
        val sampleRtf = """
            {\rtf1\ansi\ansicpg1251{\fonttbl{\f0 Times New Roman;}}
            \pard \'cf\'f0\'e8\'e2\'e5\'f2, \'ec\'e8\'f0!\par
            Вторая строка\par}
        """.trimIndent()
        val parsed = engine.parseRtfToPlainText(sampleRtf)
        assertTrue("Expected decoded Russian text, got: $parsed", parsed.contains("Привет, мир!"))
        assertTrue("Font table should be skipped", !parsed.contains("Times New Roman"))
    }

    @Test
    fun `EncodingDetector decodes UTF-8 BOM cleanly`() {
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "Книга в UTF-8".toByteArray(Charsets.UTF_8)
        val decoded = EncodingDetector.decodeText(utf8Bom)
        assertTrue(decoded == "Книга в UTF-8")
    }

    @Test
    fun `EncodingDetector decodes Windows-1251 Russian text`() {
        val cp1251 = Charset.forName("windows-1251")
        val sample = "Война и мир. Глава первая. Санкт-Петербург, июль 1805 года. " +
            "Русский текст в кодировке Windows-1251 для проверки автоопределения."
        val bytes = sample.toByteArray(cp1251)
        val decoded = EncodingDetector.decodeText(bytes)
        assertTrue("Expected Russian decoding, got: $decoded", decoded.contains("Война и мир"))
    }
}
