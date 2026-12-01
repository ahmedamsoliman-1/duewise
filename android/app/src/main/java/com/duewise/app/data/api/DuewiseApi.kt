package com.duewise.app.data.api

import com.duewise.app.data.model.*
import kotlinx.serialization.json.JsonElement
import retrofit2.http.*

/**
 * Mirrors the web BFF 1:1. Firebase ID tokens minted by the native SDK pass the
 * exact same `adminAuth().verifyIdToken()` checks the web client already uses.
 * MFA session cookies ride OkHttp's CookieJar.
 */
interface DuewiseApi {

    @GET("api/dashboard") suspend fun dashboard(): Envelope<DashboardDto>
    @GET("api/timeline") suspend fun timeline(): Envelope<List<TimelineEventDto>>

    @GET("api/tasks") suspend fun tasks(): Envelope<List<TaskDto>>
    // Keep task writes tolerant of the older deployed raw-Timestamp representation.
    // The ViewModel refreshes the typed task list after each successful mutation.
    @POST("api/tasks") suspend fun createTask(@Body body: JsonElement): JsonElement
    @PATCH("api/tasks") suspend fun updateTask(@Body body: JsonElement): JsonElement
    @DELETE("api/tasks") suspend fun deleteTask(@Query("id") id: String): JsonElement
    @POST("api/documents") suspend fun createDocument(@Body body: JsonElement): Envelope<DocumentDto>
    @GET("api/documents") suspend fun documents(): Envelope<List<DocumentDto>>
    @PATCH("api/documents") suspend fun updateDocument(@Body body: JsonElement): Envelope<DocumentDto>
    @DELETE("api/documents") suspend fun deleteDocument(@Query("id") id: String): JsonElement
    @POST("api/documents/upload-url") suspend fun documentUploadUrl(@Body body: JsonElement): Envelope<UploadResultDto>

    @GET("api/subscriptions") suspend fun subscriptions(): Envelope<List<SubscriptionDto>>
    // The current production site may still return raw Firestore timestamps on writes.
    @POST("api/subscriptions") suspend fun createSubscription(@Body body: JsonElement): JsonElement
    @PATCH("api/subscriptions") suspend fun updateSubscription(@Body body: JsonElement): JsonElement
    @DELETE("api/subscriptions") suspend fun deleteSubscription(@Query("id") id: String): JsonElement

    @GET("api/inventory") suspend fun inventory(): Envelope<List<InventoryDto>>
    @POST("api/inventory") suspend fun createInventory(@Body body: JsonElement): Envelope<InventoryDto>
    @PATCH("api/inventory") suspend fun updateInventory(@Body body: JsonElement): Envelope<InventoryDto>
    @DELETE("api/inventory") suspend fun deleteInventory(@Query("id") id: String): JsonElement
    @POST("api/inventory/upload-url") suspend fun inventoryUploadUrl(@Body body: JsonElement): Envelope<UploadResultDto>

    @GET("api/family") suspend fun family(): Envelope<List<FamilyMemberDto>>
    @POST("api/family") suspend fun createFamily(@Body body: JsonElement): Envelope<FamilyMemberDto>
    @PATCH("api/family") suspend fun updateFamily(@Body body: JsonElement): Envelope<FamilyMemberDto>
    @DELETE("api/family") suspend fun deleteFamily(@Query("id") id: String): JsonElement

    @GET("api/life-events") suspend fun lifeEvents(): Envelope<List<LifeEventDto>>
    @POST("api/life-events") suspend fun createLifeEvent(@Body body: JsonElement): Envelope<LifeEventDto>
    @PATCH("api/life-events") suspend fun updateLifeEvent(@Body body: JsonElement): Envelope<LifeEventDto>
    @DELETE("api/life-events") suspend fun deleteLifeEvent(@Query("id") id: String): JsonElement

    @GET("api/stream") suspend fun stream(): Envelope<List<StreamItemDto>>
    @POST("api/stream") suspend fun createStreamItem(@Body body: JsonElement): Envelope<StreamItemDto>
    @DELETE("api/stream") suspend fun deleteStreamItem(@Query("id") id: String): JsonElement
    @POST("api/stream/upload-url") suspend fun streamUploadUrl(@Body body: JsonElement): Envelope<UploadResultDto>

    @GET("api/me") suspend fun me(): Envelope<UserProfileDto>
    @POST("api/me") suspend fun syncMe(): Envelope<UserProfileDto>

    @GET("api/settings/options") suspend fun options(): Envelope<WorkspaceOptions>
    @PATCH("api/settings/options") suspend fun updateOptions(@Body body: JsonElement): Envelope<WorkspaceOptions>

    @GET("api/mfa/status") suspend fun mfaStatus(): Envelope<MfaStatusDto>
    @POST("api/mfa/verify") suspend fun mfaVerify(@Body body: JsonElement): Envelope<JsonElement>
    @DELETE("api/mfa/session") suspend fun mfaSignOut(): JsonElement

    @GET("api/notifications/preferences") suspend fun notificationPreferences(): Envelope<NotificationsPrefs>
    @PATCH("api/notifications/preferences") suspend fun updateNotificationPreferences(@Body body: JsonElement): Envelope<NotificationsPrefs>

    @POST("api/storage/read-url") suspend fun storageReadUrl(@Body body: JsonElement): Envelope<SignedUrlDto>
    @POST("api/storage/download-url") suspend fun storageDownloadUrl(@Body body: JsonElement): Envelope<SignedUrlDto>

    @GET("api/export") suspend fun exportAll(): ExportPayload
}
