package com.duewise.app.data.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileViewerTypeDetectionTest {
    @Test
    fun pdfMagicIsNotConfusedWithArbitraryBytesOrMisleadingMime() {
        val pdf = "%PDF-1.7\n".encodeToByteArray()
        val detected = RemoteFileTypeDetector.detect("image/png", pdf)
        assertThat(detected.kind).isEqualTo(RemoteFileKind.PDF)
        assertThat(detected.mimeType).isEqualTo("application/pdf")

        val notPdf = RemoteFileTypeDetector.detect("application/pdf", "<html>not a pdf</html>".encodeToByteArray())
        assertThat(notPdf.kind).isEqualTo(RemoteFileKind.UNSUPPORTED)
    }

    @Test
    fun supportedImageMagicHasCanonicalMimeNames() {
        val cases = listOf(
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16) to "image/jpeg",
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) to "image/png",
            "GIF89a".encodeToByteArray() to "image/gif",
            "RIFFxxxxWEBP".encodeToByteArray() to "image/webp",
            byteArrayOf(0x42, 0x4D, 0, 0, 0, 0) to "image/bmp",
        )
        cases.forEach { (signature, expectedMime) ->
            val detected = RemoteFileTypeDetector.detect("application/octet-stream", signature)
            assertThat(detected.kind).isEqualTo(RemoteFileKind.IMAGE)
            assertThat(detected.mimeType).isEqualTo(expectedMime)
        }
    }

    @Test
    fun mimeParametersAreHandledButCannotPromoteUnknownContentToPreview() {
        val detected = RemoteFileTypeDetector.detect("Application/JSON; charset=utf-8", "{\"a\":1}".encodeToByteArray())
        assertThat(detected.kind).isEqualTo(RemoteFileKind.UNSUPPORTED)
        assertThat(detected.mimeType).isEqualTo("application/json")

        assertThat(RemoteFileTypeDetector.detect(null, byteArrayOf(1, 2, 3)).kind)
            .isEqualTo(RemoteFileKind.UNSUPPORTED)
    }
}
