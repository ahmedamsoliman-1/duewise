package com.duewise.app.data.auth

import com.duewise.app.BuildConfig
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Base64

/**
 * Public OAuth client operations for raqib.
 *
 * Duewise is a raqib "Browser app" client: authorization code + PKCE (S256),
 * no client secret. Tokens are exchanged and revoked directly with raqib; the
 * Duewise BFF never issues a token of its own.
 */
data class RaqibGrant(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

data class RaqibIdentity(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val photoUrl: String?,
)

data class PendingOAuth(
    val verifier: String,
    val state: String,
    val redirectUri: String,
)

class OAuthException(val code: String, message: String) : Exception(message)

object RaqibOAuth {
    val authUrl: String = BuildConfig.RAQIB_AUTH_URL.trimEnd('/')
    val clientId: String = BuildConfig.RAQIB_CLIENT_ID
    val redirectUri: String = BuildConfig.RAQIB_REDIRECT_URI
    private const val SCOPE = "openid profile email offline_access"

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val random = SecureRandom()

    fun newPending(): PendingOAuth {
        val verifier = base64Url(ByteArray(48).also(random::nextBytes))
        return PendingOAuth(
            verifier = verifier,
            state = base64Url(ByteArray(24).also(random::nextBytes)),
            redirectUri = redirectUri,
        )
    }

    fun challengeFor(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64Url(digest)
    }

    fun authorizationUrl(pending: PendingOAuth): String {
        val query = listOf(
            "client_id" to clientId,
            "redirect_uri" to pending.redirectUri,
            "response_type" to "code",
            "scope" to SCOPE,
            "code_challenge" to challengeFor(pending.verifier),
            "code_challenge_method" to "S256",
            "state" to pending.state,
        ).joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        return "$authUrl/v3/oauth/authorize?$query"
    }

    fun exchangeCode(code: String, verifier: String, redirect: String): RaqibGrant =
        tokenRequest(
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("code_verifier", verifier)
                .add("client_id", clientId)
                .add("redirect_uri", redirect)
                .build()
        )

    fun refresh(refreshToken: String): RaqibGrant =
        tokenRequest(
            FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .add("client_id", clientId)
                .build()
        )

    private fun tokenRequest(body: FormBody): RaqibGrant {
        val request = Request.Builder()
            .url("$authUrl/v3/oauth/token")
            .post(body)
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val payload = runCatching { JSONObject(text) }.getOrNull()
            val access = payload?.optString("access_token").orEmpty()
            val refresh = payload?.optString("refresh_token").orEmpty()
            if (!response.isSuccessful || access.isEmpty() || refresh.isEmpty()) {
                val code = payload?.optString("error").orEmpty().ifEmpty { "token_error" }
                throw OAuthException(code, payload?.optString("error_description").orEmpty().ifEmpty {
                    "raqib did not complete sign-in."
                })
            }
            val expiresIn = payload?.optLong("expires_in", 900) ?: 900
            return RaqibGrant(
                accessToken = access,
                refreshToken = refresh,
                // Refresh a minute early rather than racing server expiry.
                expiresAt = System.currentTimeMillis() + (maxOf(30, expiresIn - 60) * 1000),
            )
        }
    }

    fun identity(accessToken: String): RaqibIdentity {
        val request = Request.Builder()
            .url("$authUrl/v3/me")
            .header("Authorization", "Bearer $accessToken")
            .build()
        http.newCall(request).execute().use { response ->
            val payload = JSONObject(response.body?.string().orEmpty())
            if (!response.isSuccessful) throw OAuthException("invalid_token", "raqib could not confirm this account.")
            val uid = payload.optString("id").orEmpty()
            if (uid.isEmpty()) throw OAuthException("invalid_token", "raqib returned no account.")
            val first = payload.optString("firstname").orEmpty()
            val last = payload.optString("lastname").orEmpty()
            return RaqibIdentity(
                uid = uid,
                email = payload.optString("email").takeIf { it.isNotEmpty() },
                displayName = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null },
                photoUrl = null,
            )
        }
    }

    /** Revoking the refresh token ends the family; local cleanup always happens too. */
    fun revoke(refreshToken: String) {
        runCatching {
            val request = Request.Builder()
                .url("$authUrl/v3/oauth/revoke")
                .post(
                    FormBody.Builder()
                        .add("token", refreshToken)
                        .add("token_type_hint", "refresh_token")
                        .build()
                )
                .build()
            http.newCall(request).execute().close()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
