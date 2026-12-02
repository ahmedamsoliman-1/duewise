package com.duewise.app.data.files

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class FileViewerLimitsTest {
    @Test
    fun exactLimitIsAllowedButOneMoreByteIsRejected() {
        RemoteFileSizePolicy.checkDeclaredLength(MAX_REMOTE_FILE_BYTES)
        RemoteFileSizePolicy.checkDownloadedLength(MAX_REMOTE_FILE_BYTES)

        assertThrows(FileTooLargeException::class.java) {
            RemoteFileSizePolicy.checkDeclaredLength(MAX_REMOTE_FILE_BYTES + 1)
        }
        assertThrows(FileTooLargeException::class.java) {
            RemoteFileSizePolicy.checkDownloadedLength(MAX_REMOTE_FILE_BYTES + 1)
        }
    }

    @Test
    fun declaredLengthMismatchAndEmptyBodiesAreNotSuccessfulDownloads() {
        assertThrows(TruncatedDownloadException::class.java) {
            RemoteFileSizePolicy.verifyCompleteLength(1024L, 512L)
        }
        assertThrows(InvalidFileContentException::class.java) {
            RemoteFileSizePolicy.verifyCompleteLength(100L, 101L)
        }
        assertThrows(InvalidFileContentException::class.java) {
            RemoteFileSizePolicy.verifyCompleteLength(-1L, 0L)
        }
        RemoteFileSizePolicy.verifyCompleteLength(1024L, 1024L)
    }

    @Test
    fun pdfBitmapSizingHasHardDimensionAndPixelBudgets() {
        val ordinary = boundedPdfPageSize(612, 792, 1080, 1920)
        assertThat(ordinary.width).isGreaterThan(0)
        assertThat(ordinary.height).isGreaterThan(0)
        assertThat(ordinary.width.toLong() * ordinary.height).isAtMost(12_000_000L)

        val extreme = boundedPdfPageSize(20_000, 40_000, Int.MAX_VALUE, Int.MAX_VALUE)
        assertThat(maxOf(extreme.width, extreme.height)).isAtMost(4_096)
        assertThat(extreme.width.toLong() * extreme.height).isAtMost(12_000_000L)
        assertThat(extreme.width.toDouble() / extreme.height).isWithin(0.01).of(0.5)
    }
}
