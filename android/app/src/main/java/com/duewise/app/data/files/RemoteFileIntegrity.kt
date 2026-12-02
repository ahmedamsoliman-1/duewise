package com.duewise.app.data.files

import java.io.File
import java.io.RandomAccessFile

/** Container-level checks catch short chunked responses before a tolerant decoder can show a partial file. */
internal object RemoteFileIntegrity {
    fun requireComplete(download: DownloadedRemoteFile) {
        val file = download.file
        when (download.type.mimeType) {
            "application/pdf" -> require(file.readTail(4096).containsAscii("%%EOF")) {
                "The PDF is incomplete or damaged. Try downloading it again."
            }
            "image/jpeg" -> require(file.readTail(8192).containsSequence(0xFF, 0xD9)) {
                "The image is incomplete or damaged. Try downloading it again."
            }
            "image/png" -> {
                val pngEnd = byteArrayOf(0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
                require(file.readTail(8).contentEquals(pngEnd)) { "The PNG image is incomplete or damaged. Try downloading it again." }
            }
            "image/gif" -> require(file.readTail(1).singleOrNull()?.toInt() == 0x3B) {
                "The GIF image is incomplete or damaged. Try downloading it again."
            }
            "image/webp" -> {
                val header = file.readPrefix(16)
                val declared = header.littleEndianUInt(4)
                require(header.size >= 16 && declared != null && declared + 8L == file.length()) {
                    "The WebP image is incomplete or damaged. Try downloading it again."
                }
            }
            "image/bmp" -> {
                val header = file.readPrefix(26)
                val declared = header.littleEndianUInt(2)
                require(declared != null && declared in 26L..file.length()) {
                    "The BMP image is incomplete or damaged. Try downloading it again."
                }
            }
        }
    }

    private inline fun require(condition: Boolean, message: () -> String) {
        if (!condition) throw InvalidFileContentException(message())
    }
}

private fun File.readTail(maximum: Int): ByteArray = RandomAccessFile(this, "r").use { input ->
    val start = (length() - maximum).coerceAtLeast(0L)
    input.seek(start)
    ByteArray((length() - start).toInt()).also(input::readFully)
}

private fun File.readPrefix(maximum: Int): ByteArray = RandomAccessFile(this, "r").use { input ->
    ByteArray(minOf(length(), maximum.toLong()).toInt()).also(input::readFully)
}

private fun ByteArray.littleEndianUInt(offset: Int): Long? {
    if (offset < 0 || offset + 4 > size) return null
    return (0 until 4).fold(0L) { value, index ->
        value or ((this[offset + index].toLong() and 0xFFL) shl (index * 8))
    }
}

private fun ByteArray.containsAscii(value: String): Boolean = containsSequence(*value.encodeToByteArray().map { it.toInt() and 0xFF }.toIntArray())

private fun ByteArray.containsSequence(vararg sequence: Int): Boolean {
    if (sequence.isEmpty()) return true
    if (size < sequence.size) return false
    for (start in 0..(size - sequence.size)) {
        if (sequence.indices.all { (this[start + it].toInt() and 0xFF) == sequence[it] }) return true
    }
    return false
}
