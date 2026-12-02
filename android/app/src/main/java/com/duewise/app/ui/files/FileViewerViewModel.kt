package com.duewise.app.ui.files

import android.content.Context
import android.graphics.Bitmap
import android.webkit.MimeTypeMap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duewise.app.data.api.ApiException
import com.duewise.app.data.auth.AuthRepository
import com.duewise.app.data.auth.Session
import com.duewise.app.data.files.DownloadedRemoteFile
import com.duewise.app.data.files.FileTooLargeException
import com.duewise.app.data.files.FileViewerDataException
import com.duewise.app.data.files.InvalidFileContentException
import com.duewise.app.data.files.PdfViewerDocument
import com.duewise.app.data.files.RemoteFileDownloader
import com.duewise.app.data.files.RemoteFileIntegrity
import com.duewise.app.data.files.RemoteFileKind
import com.duewise.app.data.files.RemoteImageDecoder
import com.duewise.app.data.files.SignedDownloadHttpException
import com.duewise.app.data.repository.DuewiseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named

internal sealed interface FileViewerContent {
    val download: DownloadedRemoteFile
}

internal data class ImageViewerContent(
    override val download: DownloadedRemoteFile,
    val bitmap: Bitmap,
) : FileViewerContent

internal data class PdfPageBitmap(val index: Int, val bitmap: Bitmap)

internal data class PdfViewerContent(
    override val download: DownloadedRemoteFile,
    val document: PdfViewerDocument,
    val pageIndex: Int = 0,
    val page: PdfPageBitmap? = null,
    val renderingPage: Boolean = false,
    val pageError: String? = null,
) : FileViewerContent {
    val pageCount: Int get() = document.pageCount
}

internal data class UnsupportedViewerContent(
    override val download: DownloadedRemoteFile,
) : FileViewerContent

internal data class FileViewerFailure(
    val message: String,
    val download: DownloadedRemoteFile? = null,
)

internal data class FileViewerUiState(
    val loading: Boolean = false,
    val loadingMessage: String = "Preparing secure file preview…",
    val content: FileViewerContent? = null,
    val failure: FileViewerFailure? = null,
    val externalError: String? = null,
    val externalUnavailable: Boolean = false,
) {
    val download: DownloadedRemoteFile? get() = content?.download ?: failure?.download
}

internal data class ExternalHandoff(
    val file: File,
    val mimeType: String,
    val title: String,
)

@HiltViewModel
class FileViewerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DuewiseRepository,
    private val auth: AuthRepository,
    @Named("media") mediaClient: OkHttpClient,
) : ViewModel() {
    private val downloader = RemoteFileDownloader(mediaClient)
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(FileViewerUiState())
    internal val state: StateFlow<FileViewerUiState> = mutableState.asStateFlow()

    private var activeTarget: FileViewerTarget? = null
    private var generation = 0L
    private var observedUid: String? = (auth.session.value as? Session.SignedIn)?.user?.uid
    private var loadJob: Job? = null
    private var pageJob: Job? = null
    private var pdfViewportWidth = 0
    private var pdfViewportHeight = 0

    init {
        viewModelScope.launch {
            auth.session.collectLatest { session ->
                val nextUid = (session as? Session.SignedIn)?.user?.uid
                if (nextUid != observedUid) {
                    observedUid = nextUid
                    activeTarget?.let(::open)
                }
            }
        }
    }

    internal fun open(target: FileViewerTarget) {
        generation += 1
        val requestGeneration = generation
        loadJob?.cancel()
        pageJob?.cancel()
        releaseResources(mutableState.value)
        activeTarget = target
        pdfViewportWidth = 0
        pdfViewportHeight = 0
        mutableState.value = FileViewerUiState(loading = true)
        loadJob = viewModelScope.launch { performOpen(target, requestGeneration) }
    }

    internal fun retry() = activeTarget?.let(::open) ?: Unit

    private suspend fun performOpen(target: FileViewerTarget, requestGeneration: Long) {
        var pendingDownload: DownloadedRemoteFile? = null
        var pendingDocument: PdfViewerDocument? = null
        var ownerUid: String? = null
        try {
            ownerUid = signedInUid()
                ?: throw InvalidFileContentException("Sign in to your Duewise account before opening this file.")
            if (target.url.isBlank() && target.path.isBlank()) {
                throw InvalidFileContentException("This attachment has no storage path. Refresh the item and try again.")
            }
            val signedUrl = target.url.trim().ifEmpty { repository.signedUrl(target.path) }
            if (!requestIsCurrent(requestGeneration, ownerUid)) return

            mutableState.update {
                it.copy(loadingMessage = if (target.url.isBlank()) "Downloading file securely…" else "Downloading from the signed HTTPS link…")
            }
            val directory = File(context.cacheDir, "file-viewer")
            removeExpiredDownloads(directory)
            val downloaded = downloader.download(signedUrl, directory)
            pendingDownload = downloaded
            if (!requestIsCurrent(requestGeneration, ownerUid)) {
                releasePending(pendingDocument, pendingDownload)
                return
            }
            if (downloaded.type.kind != RemoteFileKind.UNSUPPORTED) RemoteFileIntegrity.requireComplete(downloaded)

            when (downloaded.type.kind) {
                RemoteFileKind.IMAGE -> {
                    val bitmap = withContext(Dispatchers.IO) { RemoteImageDecoder.decode(downloaded.file) }
                    if (!requestIsCurrent(requestGeneration, ownerUid)) {
                        releasePending(null, pendingDownload)
                        return
                    }
                    mutableState.value = FileViewerUiState(content = ImageViewerContent(downloaded, bitmap))
                    pendingDownload = null
                }
                RemoteFileKind.PDF -> {
                    val document = withContext(Dispatchers.IO) { PdfViewerDocument.open(downloaded) }
                    pendingDocument = document
                    if (!requestIsCurrent(requestGeneration, ownerUid)) {
                        releasePending(pendingDocument, pendingDownload)
                        return
                    }
                    mutableState.value = FileViewerUiState(content = PdfViewerContent(downloaded, document))
                    pendingDownload = null
                    pendingDocument = null
                    renderPdfPage(pdfViewportWidth, pdfViewportHeight)
                }
                RemoteFileKind.UNSUPPORTED -> {
                    mutableState.value = FileViewerUiState(content = UnsupportedViewerContent(downloaded))
                    pendingDownload = null
                }
            }
        } catch (error: CancellationException) {
            releasePending(pendingDocument, pendingDownload)
            throw error
        } catch (error: Throwable) {
            if (!requestIsCurrent(requestGeneration, ownerUid)) {
                releasePending(pendingDocument, pendingDownload)
                return
            }
            // Close a not-yet-published renderer, but retain its bytes for the external-app fallback.
            if (pendingDocument != null) releasePending(pendingDocument, null)
            mutableState.value = FileViewerUiState(
                failure = FileViewerFailure(error.viewerMessage(), pendingDownload),
                externalUnavailable = false,
            )
            pendingDocument = null
            pendingDownload = null
        }
    }

    internal fun selectPage(index: Int) {
        val pdf = mutableState.value.content as? PdfViewerContent ?: return
        if (pdf.pageCount == 0) return
        val next = index.coerceIn(0, pdf.pageCount - 1)
        if (next == pdf.pageIndex) return
        updatePdf(pdf.document) { it.copy(pageIndex = next, renderingPage = true, pageError = null) }
        renderPdfPage(pdfViewportWidth, pdfViewportHeight)
    }

    internal fun renderPdfPage(viewportWidth: Int, viewportHeight: Int) {
        if (viewportWidth > 0 && viewportHeight > 0) {
            pdfViewportWidth = viewportWidth
            pdfViewportHeight = viewportHeight
        }
        val pdf = mutableState.value.content as? PdfViewerContent ?: return
        if (pdfViewportWidth <= 0 || pdfViewportHeight <= 0) return
        pageJob?.cancel()
        updatePdf(pdf.document) { it.copy(renderingPage = true, pageError = null) }
        val requestGeneration = generation
        val index = pdf.pageIndex
        val width = pdfViewportWidth
        val height = pdfViewportHeight
        pageJob = viewModelScope.launch {
            try {
                val bitmap = pdf.document.renderPage(index, width, height)
                currentCoroutineContext().ensureActive()
                if (requestGeneration == generation) {
                    updatePdf(pdf.document) {
                        it.copy(page = PdfPageBitmap(index, bitmap), renderingPage = false, pageError = null)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (requestGeneration == generation) {
                    updatePdf(pdf.document) {
                        it.copy(renderingPage = false, pageError = error.pdfPageMessage())
                    }
                }
            }
        }
    }

    private fun updatePdf(document: PdfViewerDocument, transform: (PdfViewerContent) -> PdfViewerContent) {
        mutableState.update { state ->
            val current = state.content as? PdfViewerContent
            if (current?.document === document) state.copy(content = transform(current)) else state
        }
    }

    internal suspend fun prepareExternalFile(): ExternalHandoff? = withContext(Dispatchers.IO) {
        val source = mutableState.value.download
        if (source == null) {
            reportExternalError("No downloaded file is available to hand off. Try opening it again.")
            return@withContext null
        }
        val title = fileViewerTitle(activeTarget?.path.orEmpty())
        mutableState.update { it.copy(externalError = null) }
        val directory = File(context.filesDir, "downloads")
        var partialFile: File? = null
        val output = try {
            if (!(directory.isDirectory || directory.mkdirs())) throw IOException("Private storage unavailable")
            removeExpiredHandoffs(directory)
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(source.type.mimeType)
                ?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) } ?: "bin"
            val file = File(directory, "duewise-viewer-${UUID.randomUUID()}.$extension")
            partialFile = file
            source.file.inputStream().use { input ->
                file.outputStream().use { stream ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > 0) stream.write(buffer, 0, count)
                    }
                }
            }
            ExternalHandoff(file, source.type.mimeType, title).also { partialFile = null }
        } catch (error: CancellationException) {
            partialFile?.delete()
            throw error
        } catch (_: Throwable) {
            partialFile?.delete()
            null
        }
        if (output == null) {
            reportExternalError("Duewise could not prepare a private copy for another app. Please try again.")
        }
        output
    }

    private fun removeExpiredDownloads(directory: File) {
        val expiry = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".part") && file.lastModified() < expiry) file.delete()
        }
    }

    /** Receiving apps may read lazily, so handoff copies expire on a later handoff rather than at viewer close. */
    private fun removeExpiredHandoffs(directory: File) {
        val expiry = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        directory.listFiles()?.forEach { file ->
            if (file.name.startsWith("duewise-viewer-") && file.lastModified() < expiry) file.delete()
        }
    }

    internal fun reportExternalError(message: String, unavailable: Boolean = false) {
        mutableState.update { it.copy(externalError = message, externalUnavailable = unavailable) }
    }

    internal fun clearExternalError() {
        mutableState.update { it.copy(externalError = null) }
    }

    internal fun close() {
        generation += 1
        activeTarget = null
        loadJob?.cancel()
        pageJob?.cancel()
        releaseResources(mutableState.value)
        mutableState.value = FileViewerUiState()
    }

    private fun releaseResources(state: FileViewerUiState) {
        val pdf = state.content as? PdfViewerContent
        releasePending(pdf?.document, state.download)
    }

    private fun releasePending(document: PdfViewerDocument?, download: DownloadedRemoteFile?) {
        if (document == null && download == null) return
        cleanupScope.launch {
            try {
                document?.close()
            } finally {
                download?.file?.delete()
            }
        }
    }

    private fun requestIsCurrent(requestGeneration: Long, ownerUid: String?): Boolean =
        requestGeneration == generation && (ownerUid == null || signedInUid() == ownerUid)

    private fun signedInUid(): String? = (auth.session.value as? Session.SignedIn)?.user?.uid

    private fun Throwable.viewerMessage(): String = when (this) {
        is FileTooLargeException -> message ?: "This file is larger than 50 MiB. Use Download or open it in another app."
        is SignedDownloadHttpException -> when (status) {
            401, 403 -> "The secure link expired or access was denied. Try again to get a new link."
            404 -> "This file is no longer available. Refresh the item and try again."
            413 -> "This file is larger than 50 MiB. Use Download or open it in another app."
            429 -> "The file service is receiving too many requests. Wait a moment and try again."
            in 500..599 -> "The file service is temporarily unavailable. Please try again."
            else -> "The secure download failed. Check your connection and try again."
        }
        is FileViewerDataException -> message ?: "The downloaded file is not valid. Please try again."
        is ApiException -> message ?: "Duewise could not resolve a secure file link. Please try again."
        is IOException -> "Could not download the file. Check your connection and try again."
        else -> "Duewise could not open this file. Please try again."
    }

    private fun Throwable.pdfPageMessage(): String = when (this) {
        is FileViewerDataException -> message ?: "This PDF could not be read. Try another app."
        is OutOfMemoryError -> "This PDF page needs more memory than is available. Try another app."
        else -> "Android could not render this PDF page. Try again or open the PDF in another app."
    }

    override fun onCleared() {
        close()
        super.onCleared()
    }
}
