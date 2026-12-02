package com.duewise.app.data.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory

private const val MAX_SOURCE_IMAGE_DIMENSION = 32_768
private const val MAX_SOURCE_IMAGE_PIXELS = 80_000_000L
private const val MAX_DECODED_IMAGE_DIMENSION = 4_096
private const val MAX_DECODED_IMAGE_PIXELS = 16_000_000L

internal object RemoteImageDecoder {
    fun decode(file: java.io.File): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw InvalidFileContentException("The image is incomplete, damaged, or in an unsupported encoding.")
        }
        val sourcePixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
        if (bounds.outWidth > MAX_SOURCE_IMAGE_DIMENSION || bounds.outHeight > MAX_SOURCE_IMAGE_DIMENSION || sourcePixels > MAX_SOURCE_IMAGE_PIXELS) {
            throw InvalidFileContentException("This image's dimensions are too large for an in-app preview. Open it in another app instead.")
        }

        var sampleSize = 1
        while (decodedPixels(bounds.outWidth, bounds.outHeight, sampleSize) > MAX_DECODED_IMAGE_PIXELS ||
            decodedDimension(bounds.outWidth, sampleSize) > MAX_DECODED_IMAGE_DIMENSION ||
            decodedDimension(bounds.outHeight, sampleSize) > MAX_DECODED_IMAGE_DIMENSION
        ) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            throw InvalidFileContentException("This image needs more memory than is available. Open it in another app instead.")
        } catch (_: RuntimeException) {
            throw InvalidFileContentException("Android could not decode this image. Try another app.")
        } ?: throw InvalidFileContentException("The image could not be decoded completely. Try downloading it again.")

        val pixels = bitmap.width.toLong() * bitmap.height.toLong()
        if (bitmap.width <= 0 || bitmap.height <= 0 || pixels > MAX_DECODED_IMAGE_PIXELS) {
            bitmap.recycle()
            throw InvalidFileContentException("The decoded image is outside the safe preview limits. Open it in another app instead.")
        }
        return bitmap
    }

    private fun decodedDimension(source: Int, sampleSize: Int): Int = (source + sampleSize - 1) / sampleSize

    private fun decodedPixels(width: Int, height: Int, sampleSize: Int): Long =
        decodedDimension(width, sampleSize).toLong() * decodedDimension(height, sampleSize)
}
