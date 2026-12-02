package com.duewise.app.data.api

import android.content.Context
import android.content.SharedPreferences
import com.duewise.app.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.*
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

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
class MfaRequiredException : Exception("Two-factor verification required.")

/** Persistent OkHttp jar keeps both the MFA session and trusted device across app restarts. */
@Singleton
class MfaCookieStore @Inject constructor(@ApplicationContext context: Context) : CookieJar {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("duewise_cookies", Context.MODE_PRIVATE)
    private val lock = Any()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val current = prefs.getString("cookies", null)?.let { decode(it) }?.toMutableList() ?: mutableListOf()
        cookies.forEach { next ->
            current.removeAll { matches(it, next) }
            if (next.expiresAt > System.currentTimeMillis()) current += next
        }
        prefs.edit().putString("cookies", encode(current)).apply()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val stored = prefs.getString("cookies", null)?.let { decode(it) } ?: return emptyList()
        return stored.filter { it.matches(url) }
    }

    fun clear() = synchronized(lock) { prefs.edit().clear().apply() }

    private fun matches(left: Cookie, right: Cookie) =
        left.name == right.name && left.domain == right.domain && left.path == right.path

    private fun encode(cookies: List<Cookie>): String {
        val array = JSONArray()
        cookies.forEach { cookie ->
            array.put(
                JSONObject()
                    .put("name", cookie.name).put("value", cookie.value)
                    .put("expiresAt", cookie.expiresAt).put("domain", cookie.domain)
                    .put("path", cookie.path).put("secure", cookie.secure)
                    .put("httpOnly", cookie.httpOnly).put("hostOnly", cookie.hostOnly)
                    .put("persistent", cookie.persistent),
            )
        }
        return array.toString()
    }

    private fun decode(json: String): List<Cookie> = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val builder = Cookie.Builder()
                .name(obj.optString("name"))
                .value(obj.optString("value"))
                .expiresAt(obj.optLong("expiresAt", System.currentTimeMillis() + 3600_000))
                .path(obj.optString("path", "/"))
            if (obj.optBoolean("hostOnly", false)) builder.hostOnlyDomain(obj.optString("domain"))
            else builder.domain(obj.optString("domain"))
            if (obj.optBoolean("secure", false)) builder.secure()
            if (obj.optBoolean("httpOnly", true)) builder.httpOnly()
            runCatching { builder.build() }.getOrNull()
        }
    }.getOrDefault(emptyList())
}

/** Adds the Firebase ID token exactly like the web browser client does. */
class AuthInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        if (BuildConfig.FIREBASE_ENABLED) {
            runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()?.let { user ->
                val token = runCatching {
                    kotlinx.coroutines.runBlocking { user.getIdToken(false).await() }
                }.getOrNull()?.token
                if (!token.isNullOrEmpty()) {
                    request = request.newBuilder().header("Authorization", "Bearer $token").build()
                }
            }
        }
        return chain.proceed(request)
    }
}
