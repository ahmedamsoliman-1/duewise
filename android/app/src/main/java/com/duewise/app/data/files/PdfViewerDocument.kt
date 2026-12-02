package com.duewise.app.data.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException

/** Serializes native page access and delays renderer close until an in-flight render has returned. */
internal class PdfViewerDocument private constructor(
    val download: DownloadedRemoteFile,
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    val pageCount: Int = renderer.pageCount
    private val pageLock = Mutex()
    @Volatile private var closed = false

    suspend fun renderPage(index: Int, viewportWidth: Int, viewportHeight: Int): Bitmap = pageLock.withLock {
        currentCoroutineContext().ensureActive()
        if (closed) throw CancellationException("PDF closed")
        if (index !in 0 until pageCount) throw InvalidFileContentException("That PDF page is unavailable.")
        var bitmap: Bitmap? = null
        try {
            renderer.openPage(index).use { page ->
                val size = boundedPdfPageSize(page.width, page.height, viewportWidth, viewportHeight)
                val rendered = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.WHITE)
                }
                bitmap = rendered
                page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                currentCoroutineContext().ensureActive()
                rendered
            }
        } catch (error: Throwable) {
            bitmap?.recycle()
            throw error
        }
    }

    suspend fun close() {
        if (closed) return
        closed = true
        pageLock.withLock {
            try {
                renderer.close()
            } finally {
                descriptor.close()
            }
        }
    }

    companion object {
        fun open(download: DownloadedRemoteFile): PdfViewerDocument {
            val descriptor = try {
                ParcelFileDescriptor.open(download.file, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (_: IOException) {
                throw InvalidFileContentException("The PDF could not be opened from private storage. Please try again.")
            }
            return try {
                val renderer = PdfRenderer(descriptor)
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    throw InvalidFileContentException("This PDF has no readable pages.")
                }
                PdfViewerDocument(download, descriptor, renderer)
            } catch (_: SecurityException) {
                descriptor.close()
                throw InvalidFileContentException("This PDF is password-protected or cannot be read by Android. Try another app.")
            } catch (error: Throwable) {
                descriptor.close()
                if (error is FileViewerDataException || error is CancellationException) throw error
                throw InvalidFileContentException("This PDF is incomplete, damaged, or uses unsupported features. Try another app.")
            }
        }
    }
}
