package com.duewise.app.data.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

internal data class DownloadedRemoteFile(
    val file: File,
    val type: RemoteFileType,
    val byteCount: Long,
)

internal class SignedDownloadHttpException(val status: Int) :
    FileViewerDataException("The secure download request failed.")

internal class RemoteFileDownloader(private val client: OkHttpClient) {
    suspend fun download(httpsUrl: String, directory: File): DownloadedRemoteFile = withContext(Dispatchers.IO) {
        val parsed = httpsUrl.toHttpUrlOrNull()
            ?: throw InvalidFileContentException("This file could not get a valid secure link. Please try again.")
        if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            throw InvalidFileContentException("Duewise only opens files over a secure HTTPS connection.")
        }
        if (!(directory.isDirectory || directory.mkdirs())) {
            throw InvalidFileContentException("Duewise could not prepare private storage for this file.")
        }

        val request = Request.Builder().url(parsed).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw SignedDownloadHttpException(response.code)
            val body = response.body ?: throw TruncatedDownloadException()
            val declaredLength = body.contentLength()
            RemoteFileSizePolicy.checkDeclaredLength(declaredLength)
            val temporary = File.createTempFile("remote-", ".part", directory)
            try {
                val signature = ByteArray(SIGNATURE_BYTES)
                var signatureLength = 0
                var downloaded = 0L
                body.byteStream().use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            downloaded += count
                            RemoteFileSizePolicy.checkDownloadedLength(downloaded)
                            if (signatureLength < signature.size) {
                                val copyCount = min(count, signature.size - signatureLength)
                                buffer.copyInto(signature, signatureLength, 0, copyCount)
                                signatureLength += copyCount
                            }
                            output.write(buffer, 0, count)
                        }
                        output.flush()
                    }
                }
                RemoteFileSizePolicy.verifyCompleteLength(declaredLength, downloaded)
                val type = RemoteFileTypeDetector.detect(response.header("Content-Type"), signature, signatureLength)
                DownloadedRemoteFile(temporary, type, downloaded)
            } catch (error: Throwable) {
                temporary.delete()
                throw error
            }
        }
    }
}

internal fun deleteDownloadedFile(download: DownloadedRemoteFile?) {
    download?.file?.delete()
}
