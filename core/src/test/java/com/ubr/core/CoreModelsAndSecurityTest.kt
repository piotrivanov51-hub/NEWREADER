package com.ubr.core

import com.ubr.core.model.BookFormat
import com.ubr.core.security.SafeFileGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

class CoreModelsAndSecurityTest {

    @Test
    fun `BookFormat resolves compound fb2 zip and standard extensions`() {
        assertEquals(BookFormat.FB2_ZIP, BookFormat.fromFileName("WarAndPeace.fb2.zip"))
        assertEquals(BookFormat.EPUB, BookFormat.fromFileName("book.EPUB"))
        assertEquals(BookFormat.PDF, BookFormat.fromFileName("manual.pdf"))
        assertEquals(BookFormat.CBZ, BookFormat.fromFileName("manga_vol1.cbz"))
        assertEquals(BookFormat.UNSUPPORTED_DRM_OR_PROPRIETARY, BookFormat.fromFileName("kindle.kfx"))
        assertNull(BookFormat.fromFileName("no_extension_file"))
    }

    @Test
    fun `SafeFileGuard blocks zip slip traversal`() {
        val baseDir = File("/tmp/ubr_test_safe_dir")
        assertThrows(IllegalArgumentException::class.java) {
            SafeFileGuard.resolveSafeChild(baseDir, "../../etc/passwd")
        }
    }

    @Test
    fun `SafeFileGuard computes deterministic fingerprint`() {
        val data = "Universal Book Reader test payload".toByteArray()
        val fp1 = SafeFileGuard.computeFastFingerprint(ByteArrayInputStream(data), data.size.toLong())
        val fp2 = SafeFileGuard.computeFastFingerprint(ByteArrayInputStream(data), data.size.toLong())
        assertEquals(fp1, fp2)
        assertEquals(64, fp1.length)
    }
}
