package com.duewise.app.data.files

import java.io.IOException
import java.util.Locale

const val MAX_REMOTE_FILE_BYTES: Long = 50L * 1024L * 1024L
private const val MIN_SIGNATURE_BYTES = 16

internal enum class RemoteFileKind { IMAGE, PDF, UNSUPPORTED }

internal data class RemoteFileType(
    val kind: RemoteFileKind,
    val mimeType: String,
)

/** Magic bytes decide renderability; the HTTP type only supplies a label for unknown content. */
internal object RemoteFileTypeDetector {
    fun detect(contentType: String?, signature: ByteArray, length: Int = signature.size): RemoteFileType {
        val available = length.coerceIn(0, signature.size)
        if (available < 4) return RemoteFileType(RemoteFileKind.UNSUPPORTED, normalizedMime(contentType))
        val bytes = signature.copyOf(available)
        return when {
            bytes.startsWith(0x25, 0x50, 0x44, 0x46, 0x2D) ->
                RemoteFileType(RemoteFileKind.PDF, "application/pdf")
            bytes.startsWith(0xFF, 0xD8, 0xFF) ->
                RemoteFileType(RemoteFileKind.IMAGE, "image/jpeg")
            bytes.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) ->
                RemoteFileType(RemoteFileKind.IMAGE, "image/png")
            bytes.startsWithAscii("GIF87a") || bytes.startsWithAscii("GIF89a") ->
                RemoteFileType(RemoteFileKind.IMAGE, "image/gif")
            available >= 12 && bytes.startsWithAscii("RIFF") && bytes.sliceArray(8 until 12).contentEquals("WEBP".encodeToByteArray()) ->
                RemoteFileType(RemoteFileKind.IMAGE, "image/webp")
            bytes.startsWithAscii("BM") ->
                RemoteFileType(RemoteFileKind.IMAGE, "image/bmp")
            else -> RemoteFileType(RemoteFileKind.UNSUPPORTED, normalizedMime(contentType))
        }
    }

    private fun normalizedMime(contentType: String?): String {
        val mime = contentType.orEmpty().substringBefore(';').trim().lowercase(Locale.US)
        return mime.takeIf { it.length <= 100 && it.matches(Regex("[a-z0-9!#$&^_.+\\-]+/[a-z0-9!#$&^_.+\\-]+")) }
            ?: "application/octet-stream"
    }

    private fun ByteArray.startsWith(vararg prefix: Int): Boolean {
        if (size < prefix.size) return false
        return prefix.indices.all { index -> (this[index].toInt() and 0xFF) == prefix[index] }
    }

    private fun ByteArray.startsWithAscii(prefix: String): Boolean {
        val expected = prefix.encodeToByteArray()
        if (size < expected.size) return false
        return expected.indices.all { this[it] == expected[it] }
    }
}

internal open class FileViewerDataException(message: String) : IOException(message)
internal class FileTooLargeException : FileViewerDataException("This file is larger than 50 MiB. Use Download or open it in another app.")
internal class TruncatedDownloadException : FileViewerDataException("The download was incomplete. Check your connection and try again.")
internal class InvalidFileContentException(message: String) : FileViewerDataException(message)

internal object RemoteFileSizePolicy {
    fun checkDeclaredLength(length: Long) {
        if (length > MAX_REMOTE_FILE_BYTES) throw FileTooLargeException()
    }

    fun checkDownloadedLength(length: Long) {
        if (length > MAX_REMOTE_FILE_BYTES) throw FileTooLargeException()
    }

    fun verifyCompleteLength(declaredLength: Long, downloadedLength: Long) {
        checkDownloadedLength(downloadedLength)
        if (downloadedLength == 0L) throw InvalidFileContentException("The downloaded file is empty.")
        if (declaredLength >= 0L && downloadedLength != declaredLength) {
            if (downloadedLength < declaredLength) throw TruncatedDownloadException()
            throw InvalidFileContentException("The file changed during download. Please try again.")
        }
    }
}

internal const val SIGNATURE_BYTES: Int = MIN_SIGNATURE_BYTES
