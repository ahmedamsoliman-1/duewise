package com.duewise.app.data.api

import com.duewise.app.data.auth.RaqibSessionStore
import kotlinx.serialization.json.*
import okhttp3.Interceptor
import okhttp3.Response

/** Idempotent JSON body helpers for the BFF resource handlers. */
fun textOrNull(value: String?): JsonElement? =
    value?.trim()?.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) }

fun enumOr(value: String, fallback: String): JsonElement =
    JsonPrimitive(value.trim().ifEmpty { fallback })

fun dateOrNull(value: String?): JsonElement? =
    value?.trim()?.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }?.let { JsonPrimitive(it) }

fun numberOrNull(value: String?): JsonElement? =
    value?.trim()?.toDoubleOrNull()?.let { JsonPrimitive(it) }

fun stringList(values: List<String>): JsonElement = JsonArray(values.map { JsonPrimitive(it) })

fun bodyOf(vararg pairs: Pair<String, JsonElement?>): JsonObject =
    JsonObject(pairs.filter { it.second != null }.associate { it.first to it.second!! })

class ApiException(val httpStatus: Int, message: String) : Exception(message)

/**
 * Adds the raqib OAuth access token. Refreshing happens inside the store so a
 * request never silently goes out unauthenticated with an expired token.
 */
class AuthInterceptor(private val store: RaqibSessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = store.validAccessToken()
        val request = if (token.isNullOrEmpty()) {
            chain.request()
        } else {
            chain.request().newBuilder().header("Authorization", "Bearer $token").build()
        }
        return chain.proceed(request)
    }
}
