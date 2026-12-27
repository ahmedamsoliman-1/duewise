package com.duewise.app.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.duewise.app.data.api.ApiException
import com.duewise.app.data.api.DuewiseApi
import com.duewise.app.data.api.bodyOf
import com.duewise.app.data.auth.AuthRepository
import com.duewise.app.data.model.*
import com.duewise.app.domain.friendlyApiError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class UploadedAsset(
    val upload: UploadResultDto,
    val fileName: String,
    val contentType: String,
)

@Singleton
class DuewiseRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: DuewiseApi,
    @Named("media") private val mediaClient: OkHttpClient,
    private val auth: AuthRepository,
    private val json: Json,
) {
    private suspend fun <T> request(block: suspend () -> T): T {
        val authMarker = auth.requestMarker()
        return try {
            block()
        } catch (error: HttpException) {
            val payload = runCatching { error.response()?.errorBody()?.string() }.getOrNull()
            val parsed = payload?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
            val serverMessage = parsed?.get("error")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
            val code = parsed?.get("code")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
            if (error.code() == 401) auth.handleUnauthorized(authMarker)
            throw ApiException(error.code(), friendlyApiError(error.code(), serverMessage, code))
        }
    }

    suspend fun dashboard() = request { api.dashboard().data }
    suspend fun timeline() = request { api.timeline().data }
    suspend fun me() = request { api.me().data }
    suspend fun stream() = request { api.stream().data }
    suspend fun options() = request { api.options().data }
    suspend fun notificationPreferences() = request { api.notificationPreferences().data }
    suspend fun exportAll() = request { api.exportAll() }

    suspend fun tasks() = request { api.tasks().data }
    suspend fun documents() = request { api.documents().data }
    suspend fun subscriptions() = request { api.subscriptions().data }
    suspend fun inventory() = request { api.inventory().data }
    suspend fun family() = request { api.family().data }
    suspend fun lifeEvents() = request { api.lifeEvents().data }

    suspend fun save(draft: ResourceDraft) {
        val body = resourceBody(draft)
        when (draft.kind) {
            ResourceKind.TASKS -> request { if (draft.id == null) api.createTask(body) else api.updateTask(body) }
            ResourceKind.DOCUMENTS -> request { if (draft.id == null) api.createDocument(body) else api.updateDocument(body) }
            ResourceKind.SUBSCRIPTIONS -> request { if (draft.id == null) api.createSubscription(body) else api.updateSubscription(body) }
            ResourceKind.INVENTORY -> request { if (draft.id == null) api.createInventory(body) else api.updateInventory(body) }
            ResourceKind.FAMILY -> request { if (draft.id == null) api.createFamily(body) else api.updateFamily(body) }
            ResourceKind.LIFE_EVENTS -> request { if (draft.id == null) api.createLifeEvent(body) else api.updateLifeEvent(body) }
            ResourceKind.STREAM -> error("Use sendStream for stream posts")
        }
    }

    suspend fun setTaskCompleted(task: TaskDto, completed: Boolean) {
        val body = bodyOf(
            "id" to JsonPrimitive(task.id),
            "status" to JsonPrimitive(if (completed) "completed" else com.duewise.app.domain.calculateTaskStatus(task.dueDate)),
        )
        request { api.updateTask(body) }
    }

    suspend fun delete(kind: ResourceKind, id: String) {
        request {
            when (kind) {
                ResourceKind.TASKS -> api.deleteTask(id)
                ResourceKind.DOCUMENTS -> api.deleteDocument(id)
                ResourceKind.SUBSCRIPTIONS -> api.deleteSubscription(id)
                ResourceKind.INVENTORY -> api.deleteInventory(id)
                ResourceKind.FAMILY -> api.deleteFamily(id)
                ResourceKind.LIFE_EVENTS -> api.deleteLifeEvent(id)
                ResourceKind.STREAM -> api.deleteStreamItem(id)
            }
        }
    }

    suspend fun sendStream(message: String, attachment: UploadedAsset?): StreamItemDto = request {
        api.createStreamItem(
            bodyOf(
                "message" to JsonPrimitive(message.trim()),
                "storagePath" to attachment?.upload?.storagePath?.let(::JsonPrimitive),
                "fileName" to attachment?.fileName?.let(::JsonPrimitive),
                "contentType" to attachment?.contentType?.let(::JsonPrimitive),
            ),
        ).data
    }

    suspend fun signedUrl(storagePath: String, download: Boolean = false): String = request {
        val body = bodyOf("storagePath" to JsonPrimitive(storagePath))
        if (download) api.storageDownloadUrl(body).data.url else api.storageReadUrl(body).data.url
    }

    suspend fun saveOptions(options: WorkspaceOptions): WorkspaceOptions = request {
        api.updateOptions(
            bodyOf(
                "taskCategories" to com.duewise.app.data.api.stringList(options.taskCategories),
                "documentTypes" to com.duewise.app.data.api.stringList(options.documentTypes),
                "subscriptionCategories" to com.duewise.app.data.api.stringList(options.subscriptionCategories),
                "inventoryCategories" to com.duewise.app.data.api.stringList(options.inventoryCategories),
            ),
        ).data
    }

    suspend fun saveNotificationPreferences(preferences: NotificationsPrefs): NotificationsPrefs = request {
        api.updateNotificationPreferences(
            bodyOf(
                // Send both: the web endpoint merges defaults rather than preserving the omitted field.
                "browserPushEnabled" to JsonPrimitive(preferences.browserPushEnabled),
                "dailyDigestEnabled" to JsonPrimitive(preferences.dailyDigestEnabled),
            ),
        ).data
    }

    suspend fun uploadAsset(kind: ResourceKind, uri: Uri): UploadedAsset {
        require(kind in setOf(ResourceKind.DOCUMENTS, ResourceKind.INVENTORY, ResourceKind.STREAM)) { "This resource does not support uploads." }
        val resolver = context.contentResolver
        val contentType = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val fileName = queryDisplayName(uri) ?: "duewise-upload.${android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(contentType) ?: "bin"}"
        // Reserve with the exact byte count raqib needs; content URIs do not
        // always report a length, so stage the bytes in a private cache file.
        val staged = withContext(Dispatchers.IO) {
            val file = File.createTempFile("duewise-upload-", ".bin", context.cacheDir)
            resolver.openInputStream(uri)?.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
                ?: throw IOException("Could not read the selected file.")
            file
        }
        try {
            val body = bodyOf(
                "fileName" to JsonPrimitive(fileName),
                "contentType" to JsonPrimitive(contentType),
                "size" to JsonPrimitive(staged.length()),
            )
            val signed = request {
                when (kind) {
                    ResourceKind.DOCUMENTS -> api.documentUploadUrl(body).data
                    ResourceKind.INVENTORY -> api.inventoryUploadUrl(body).data
                    ResourceKind.STREAM -> api.streamUploadUrl(body).data
                    else -> error("Unsupported upload")
                }
            }
            withContext(Dispatchers.IO) {
                val mediaType = contentType.toMediaType()
                if (signed.resumable) {
                    val start = Request.Builder()
                        .url(signed.uploadUrl)
                        .post(ByteArray(0).toRequestBody(null))
                        .header("x-goog-resumable", "start")
                        .apply { signed.headers.forEach { (key, value) -> header(key, value) } }
                        .build()
                    val location = mediaClient.newCall(start).execute().use { response ->
                        if (!response.isSuccessful) throw ApiException(response.code, uploadError(response))
                        response.header("Location") ?: throw ApiException(502, "Storage did not start the upload.")
                    }
                    val write = Request.Builder()
                        .url(location)
                        .put(staged.asRequestBody(mediaType))
                        .header("Content-Range", "bytes 0-${maxOf(0, staged.length() - 1)}/${staged.length()}")
                        .build()
                    mediaClient.newCall(write).execute().use { response ->
                        if (!response.isSuccessful) throw ApiException(response.code, uploadError(response))
                    }
                } else {
                    val write = Request.Builder()
                        .url(signed.uploadUrl)
                        .method(signed.method.ifBlank { "PUT" }, staged.asRequestBody(mediaType))
                        .apply { signed.headers.forEach { (key, value) -> header(key, value) } }
                        .build()
                    mediaClient.newCall(write).execute().use { response ->
                        if (!response.isSuccessful) throw ApiException(response.code, uploadError(response))
                    }
                }
            }
            request {
                api.completeUpload(
                    bodyOf(
                        "uploadId" to JsonPrimitive(signed.uploadId),
                        "storagePath" to JsonPrimitive(signed.storagePath),
                    )
                )
            }
            return UploadedAsset(signed, fileName, contentType)
        } finally {
            staged.delete()
        }
    }

    private fun uploadError(response: Response): String {
        val details = runCatching { response.body?.string()?.take(160).orEmpty() }.getOrDefault("")
        return "Storage upload failed (${response.code}). ${details.ifBlank { "Check your connection and try again." }}"
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index)?.take(255) else null
        }
    }.getOrNull()
}
