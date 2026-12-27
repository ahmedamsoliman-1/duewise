package com.duewise.app.data.auth

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.duewise.app.BuildConfig
import com.duewise.app.data.api.ApiException
import com.duewise.app.data.api.DuewiseApi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import retrofit2.HttpException

data class AuthUser(
    val uid: String,
    val email: String,
    val displayName: String,
    val photoUrl: String?,
)

sealed interface Session {
    data object Loading : Session
    data object SignedOut : Session
    data object Expired : Session
    data class SignedIn(val user: AuthUser) : Session
}

val previewUser = AuthUser(
    uid = "preview-user",
    email = "preview@duewise.local",
    displayName = "Preview workspace",
    photoUrl = null,
)

internal data class AuthRequestMarker(val uid: String, val accessToken: String)

/**
 * raqib sign-in for the Android app.
 *
 * The app opens the system browser (Custom Tabs) at raqib's OAuth authorize
 * endpoint with PKCE, and receives `duewise://auth/callback`. It never embeds a
 * webview, never sees the password, and never stores a Firebase credential.
 * MFA, Google, invitations and membership checks all happen on raqib's pages.
 */
@Singleton
class AuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: DuewiseApi,
    private val store: RaqibSessionStore,
) {
    val authEnabled: Boolean = BuildConfig.AUTH_ENABLED

    private val mutableSession = MutableStateFlow<Session>(Session.Loading)
    val session: StateFlow<Session> = mutableSession.asStateFlow()

    init {
        if (!authEnabled) {
            mutableSession.value = Session.SignedIn(previewUser)
        } else {
            store.onExpired = { mutableSession.value = Session.Expired }
            val stored = store.current()
            if (stored == null) {
                mutableSession.value = Session.SignedOut
            } else {
                mutableSession.value = Session.SignedIn(stored.toAuthUser())
                // Validate/refresh in the background without hiding the cached UI.
                if (store.validAccessToken() == null) {
                    mutableSession.value = Session.Expired
                }
            }
        }
    }

    private fun RaqibSessionStore.StoredSession.toAuthUser() = AuthUser(
        uid = uid,
        email = email.orEmpty(),
        displayName = displayName?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore("@").orEmpty(),
        photoUrl = photoUrl,
    )

    internal fun requestMarker(): AuthRequestMarker? {
        if (!authEnabled) return null
        val stored = store.current() ?: return null
        return AuthRequestMarker(stored.uid, stored.accessToken)
    }

    internal fun handleUnauthorized(marker: AuthRequestMarker?) {
        if (!authEnabled || marker == null) return
        val stored = store.current() ?: return
        // A response from an older token generation must not clear a newer session.
        if (stored.uid != marker.uid || stored.accessToken != marker.accessToken) return
        store.clear()
        mutableSession.value = Session.Expired
    }

    /** Open raqib's hosted sign-in in the system browser. */
    fun signIn() {
        if (!authEnabled) return
        val pending = RaqibOAuth.newPending()
        store.savePending(pending)
        val intent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        intent.launchUrl(context, Uri.parse(RaqibOAuth.authorizationUrl(pending)))
    }

    /** Called from MainActivity for `duewise://auth/callback?...`. */
    suspend fun handleRedirect(uri: Uri) {
        if (!authEnabled) return
        if (!isCallback(uri)) return
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrEmpty()) {
            throw OAuthException(
                error,
                uri.getQueryParameter("error_description") ?: readableOAuthError(error)
            )
        }
        val code = uri.getQueryParameter("code") ?: throw OAuthException("invalid_request", "The sign-in callback had no code.")
        val state = uri.getQueryParameter("state")
        val pending = store.takePending()
            ?: throw OAuthException("expired", "This sign-in link has expired. Start again.")
        if (state != pending.state) {
            throw OAuthException("invalid_state", "This sign-in attempt could not be verified. Start again.")
        }
        val grant = RaqibOAuth.exchangeCode(code, pending.verifier, pending.redirectUri)
        val identity = RaqibOAuth.identity(grant.accessToken)
        val stored = store.save(grant, identity)
        mutableSession.value = Session.SignedIn(stored.toAuthUser())
    }

    private fun isCallback(uri: Uri): Boolean {
        val expected = Uri.parse(RaqibOAuth.redirectUri)
        return uri.scheme == expected.scheme && uri.host == expected.host &&
            (uri.path ?: "") == (expected.path ?: "")
    }

    /** Confirm the account with the BFF and sync its shallow profile document. */
    suspend fun finishSignIn() {
        if (!authEnabled) return
        val marker = requestMarker()
        try {
            api.syncMe()
        } catch (error: HttpException) {
            if (error.code() == 401) handleUnauthorized(marker)
            throw error
        }
    }

    suspend fun signOut() {
        if (!authEnabled) return
        val refresh = store.current()?.refreshToken
        if (!refresh.isNullOrEmpty()) RaqibOAuth.revoke(refresh)
        store.clear()
        mutableSession.value = Session.SignedOut
    }

    fun friendlyError(error: Throwable): String = when (error) {
        is OAuthException -> readableOAuthError(error.code)
        is ApiException -> error.message ?: "We couldn't complete that request."
        is HttpException -> when (error.code()) {
            401 -> "Your session expired. Sign in again."
            403 -> "This raqib account does not have Duewise access yet."
            else -> "Duewise is temporarily unavailable. Try again."
        }
        is IOException -> "Could not reach raqib. Check your connection."
        else -> error.message ?: "We couldn't complete that request. Please try again."
    }

}

fun readableOAuthError(code: String): String = when (code) {
    "access_denied" -> "This raqib account has no Duewise access."
    "login_required" -> "Sign-in was interrupted. Try again."
    "invalid_grant" -> "That sign-in attempt expired. Try again."
    "invalid_client" -> "This app is not registered for raqib sign-in."
    "invalid_scope" -> "This app requested a permission raqib does not allow."
    "temporarily_unavailable" -> "raqib is temporarily unavailable. Try again shortly."
    else -> "Sign-in failed ($code)."
}
