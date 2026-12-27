package com.duewise.app.data.auth

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted token storage. Access and refresh tokens never touch plain
 * SharedPreferences, DataStore, logs or the filesystem in clear text.
 *
 * Refresh happens here (not in a UI layer) because the OkHttp interceptor needs
 * a valid bearer synchronously. A rotated/revoked token clears the session and
 * notifies [onExpired].
 */
@Singleton
class RaqibSessionStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = run {
        val key = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "duewise_raqib_session",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    @Volatile
    var onExpired: (() -> Unit)? = null

    private val refreshing = AtomicBoolean(false)
    private val lock = Any()

    @Volatile
    private var cached: StoredSession? = read()

    data class StoredSession(
        val accessToken: String,
        val refreshToken: String,
        val expiresAt: Long,
        val uid: String,
        val email: String?,
        val displayName: String?,
        val photoUrl: String?,
    )

    fun current(): StoredSession? = cached

    fun isSignedIn(): Boolean = cached != null

    fun save(grant: RaqibGrant, identity: RaqibIdentity): StoredSession {
        val next = StoredSession(
            accessToken = grant.accessToken,
            refreshToken = grant.refreshToken,
            expiresAt = grant.expiresAt,
            uid = identity.uid,
            email = identity.email,
            displayName = identity.displayName,
            photoUrl = identity.photoUrl,
        )
        prefs.edit()
            .putString(KEY_ACCESS, next.accessToken)
            .putString(KEY_REFRESH, next.refreshToken)
            .putLong(KEY_EXPIRES, next.expiresAt)
            .putString(KEY_UID, next.uid)
            .putString(KEY_EMAIL, next.email ?: "")
            .putString(KEY_NAME, next.displayName ?: "")
            .putString(KEY_PHOTO, next.photoUrl ?: "")
            .apply()
        cached = next
        return next
    }

    fun clear() {
        prefs.edit().clear().apply()
        cached = null
    }

    /**
     * A bearer for the next request. Refreshes once when the access token is
     * near expiry. Returns null after clearing an unusable session.
     */
    fun validAccessToken(): String? {
        val session = cached ?: return null
        if (session.expiresAt - REFRESH_SKEW_MS > System.currentTimeMillis()) return session.accessToken
        return synchronized(lock) {
            val latest = cached ?: return null
            if (latest.expiresAt - REFRESH_SKEW_MS > System.currentTimeMillis()) return latest.accessToken
            try {
                val grant = RaqibOAuth.refresh(latest.refreshToken)
                // Sign-out or another refresh superseded this attempt.
                if (cached?.refreshToken != latest.refreshToken) return null
                val next = latest.copy(
                    accessToken = grant.accessToken,
                    refreshToken = grant.refreshToken,
                    expiresAt = grant.expiresAt,
                )
                prefs.edit()
                    .putString(KEY_ACCESS, next.accessToken)
                    .putString(KEY_REFRESH, next.refreshToken)
                    .putLong(KEY_EXPIRES, next.expiresAt)
                    .apply()
                cached = next
                next.accessToken
            } catch (_: Throwable) {
                clear()
                onExpired?.invoke()
                null
            }
        }
    }

    /** Replace tokens after a refresh performed elsewhere (e.g. repository). */
    fun updateGrant(grant: RaqibGrant): StoredSession? = synchronized(lock) {
        val latest = cached ?: return null
        val next = latest.copy(
            accessToken = grant.accessToken,
            refreshToken = grant.refreshToken,
            expiresAt = grant.expiresAt,
        )
        prefs.edit()
            .putString(KEY_ACCESS, next.accessToken)
            .putString(KEY_REFRESH, next.refreshToken)
            .putLong(KEY_EXPIRES, next.expiresAt)
            .apply()
        cached = next
        next
    }

    // PKCE transaction survives the browser round-trip, including process death.
    fun savePending(pending: PendingOAuth) {
        prefs.edit()
            .putString(KEY_VERIFIER, pending.verifier)
            .putString(KEY_STATE, pending.state)
            .putString(KEY_REDIRECT, pending.redirectUri)
            .apply()
    }

    fun takePending(): PendingOAuth? {
        val verifier = prefs.getString(KEY_VERIFIER, null) ?: return null
        val state = prefs.getString(KEY_STATE, null) ?: return null
        val redirect = prefs.getString(KEY_REDIRECT, null) ?: return null
        prefs.edit()
            .remove(KEY_VERIFIER)
            .remove(KEY_STATE)
            .remove(KEY_REDIRECT)
            .apply()
        return PendingOAuth(verifier, state, redirect)
    }

    private fun read(): StoredSession? {
        val access = prefs.getString(KEY_ACCESS, null) ?: return null
        val refresh = prefs.getString(KEY_REFRESH, null) ?: return null
        val uid = prefs.getString(KEY_UID, null) ?: return null
        return StoredSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = prefs.getLong(KEY_EXPIRES, 0),
            uid = uid,
            email = prefs.getString(KEY_EMAIL, null)?.takeIf { it.isNotEmpty() },
            displayName = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotEmpty() },
            photoUrl = prefs.getString(KEY_PHOTO, null)?.takeIf { it.isNotEmpty() },
        )
    }

    private companion object {
        const val KEY_ACCESS = "access"
        const val KEY_REFRESH = "refresh"
        const val KEY_EXPIRES = "expiresAt"
        const val KEY_UID = "uid"
        const val KEY_EMAIL = "email"
        const val KEY_NAME = "name"
        const val KEY_PHOTO = "photo"
        const val KEY_VERIFIER = "pkceVerifier"
        const val KEY_STATE = "pkceState"
        const val KEY_REDIRECT = "pkceRedirect"
        const val REFRESH_SKEW_MS = 60_000L
    }
}
