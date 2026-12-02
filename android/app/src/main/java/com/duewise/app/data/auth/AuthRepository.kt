package com.duewise.app.data.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import com.duewise.app.BuildConfig
import com.duewise.app.data.api.ApiException
import com.duewise.app.data.api.DuewiseApi
import com.duewise.app.data.api.MfaCookieStore
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.duewise.app.domain.friendlyApiError
import com.google.firebase.auth.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import retrofit2.HttpException
import java.util.concurrent.atomic.AtomicLong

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
    data class MfaRequired(val user: AuthUser) : Session
}

val previewUser = AuthUser(
    uid = "preview-user",
    email = "preview@duewise.local",
    displayName = "Preview workspace",
    photoUrl = null,
)

internal data class AuthRequestMarker(val uid: String, val revision: Long)

@Singleton
class AuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: DuewiseApi,
    private val cookies: MfaCookieStore,
) {
    val firebaseSupported: Boolean = BuildConfig.FIREBASE_ENABLED
    val googleSupported: Boolean get() = firebaseSupported && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    private val mutableSession = MutableStateFlow<Session>(Session.Loading)
    val session: StateFlow<Session> = mutableSession.asStateFlow()
    private val authRevision = AtomicLong()

    private fun firebase(): FirebaseAuth = FirebaseAuth.getInstance()

    init {
        if (!firebaseSupported) {
            // Clearly-labelled offline preview until a real google-services.json is supplied.
            mutableSession.value = Session.SignedIn(previewUser)
        } else {
            firebase().addIdTokenListener(FirebaseAuth.IdTokenListener { authRevision.incrementAndGet() })
            firebase().addAuthStateListener { auth ->
                authRevision.incrementAndGet()
                val current = auth.currentUser
                if (current == null) {
                    // A restored Firebase user is resolved asynchronously; a null callback is signed out, not loading forever.
                    if (mutableSession.value !is Session.Expired) mutableSession.value = Session.SignedOut
                } else if (mutableSession.value !is Session.SignedIn && mutableSession.value !is Session.MfaRequired) {
                    mutableSession.value = Session.SignedIn(current.toAuthUser())
                }
            }
        }
    }

    private fun FirebaseUser.toAuthUser() = AuthUser(
        uid = uid,
        email = email.orEmpty(),
        displayName = displayName.orEmpty().ifEmpty { email?.substringBefore("@").orEmpty() },
        photoUrl = photoUrl?.toString(),
    )

    internal fun requestMarker(): AuthRequestMarker? {
        if (!firebaseSupported) return null
        val uid = runCatching { firebase().currentUser?.uid }.getOrNull() ?: return null
        return AuthRequestMarker(uid, authRevision.get())
    }

    internal fun handleUnauthorized(marker: AuthRequestMarker?) {
        if (!firebaseSupported || marker == null) return
        val unchanged = runCatching { firebase().currentUser?.uid }.getOrNull() == marker.uid &&
            authRevision.compareAndSet(marker.revision, marker.revision + 1)
        // A response from a previous login/token generation must not clear a newer session.
        if (!unchanged) return
        cookies.clear()
        mutableSession.value = Session.Expired
        firebase().signOut()
    }

    private suspend fun <T> authenticatedRequest(
        invalidateSessionOnUnauthorized: Boolean = true,
        block: suspend () -> T,
    ): T {
        val marker = requestMarker()
        return try {
            block()
        } catch (error: HttpException) {
            if (error.code() == 401 && invalidateSessionOnUnauthorized) handleUnauthorized(marker)
            throw error
        }
    }

    suspend fun signInEmail(email: String, password: String) {
        val result = firebase().signInWithEmailAndPassword(email.trim(), password).await()
        authRevision.incrementAndGet()
        mutableSession.value = Session.SignedIn(result.user!!.toAuthUser())
    }

    suspend fun signUpEmail(name: String, email: String, password: String) {
        val result = firebase().createUserWithEmailAndPassword(email.trim(), password).await()
        result.user!!.updateProfile(userProfileChangeRequest { displayName = name.trim() }).await()
        authRevision.incrementAndGet()
        mutableSession.value = Session.SignedIn(result.user!!.toAuthUser().copy(displayName = name.trim()))
    }

    suspend fun signInWithGoogle(activityContext: Context) {
        val credentialManager = CredentialManager.create(activityContext)
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val response: GetCredentialResponse = credentialManager.getCredential(request = request, context = activityContext)
        val credential = response.credential
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw IllegalStateException("That was not a valid Google credential.")
        }
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        val result = firebase().signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        authRevision.incrementAndGet()
        mutableSession.value = Session.SignedIn(result.user!!.toAuthUser())
    }

    /** Mirrors components/layout/auth-provider.tsx: check MFA, then ensure users/{uid}. */
    suspend fun finishSignIn() {
        if (!firebaseSupported) return
        // Never treat an unknown MFA state as verified. Network/status errors stay visible
        // in the authentication flow rather than silently opening an unverified workspace.
        val status = authenticatedRequest { api.mfaStatus().data }
        val pending = status.enabled && !status.verified
        if (mutableSession.value !is Session.SignedIn) return
        if (pending) {
            (mutableSession.value as? Session.SignedIn)?.let { mutableSession.value = Session.MfaRequired(it.user) }
        } else {
            runCatching { authenticatedRequest { api.syncMe() } }
        }
    }

    /** Firebase Auth persists the account locally; successful native MFA also trusts this device. */
    suspend fun verifyMfa(code: String) {
        try {
            authenticatedRequest(invalidateSessionOnUnauthorized = false) {
                api.mfaVerify(
                    kotlinx.serialization.json.JsonObject(
                        mapOf(
                            "code" to kotlinx.serialization.json.JsonPrimitive(code.trim()),
                            "rememberDevice" to kotlinx.serialization.json.JsonPrimitive(true),
                        ),
                    ),
                )
            }
        } catch (error: HttpException) {
            // This endpoint uses 401 for a mismatching OTP. Keep the Firebase session and
            // challenge intact so the user can retry; a wrong code is not an expired sign-in.
            if (error.code() == 401) throw ApiException(error.code(), "That code didn't match. Check your authenticator app and try again.")
            throw error
        }
        authRevision.incrementAndGet()
        (mutableSession.value as? Session.MfaRequired)?.let { mutableSession.value = Session.SignedIn(it.user) }
        runCatching { authenticatedRequest { api.syncMe() } }
    }

    fun flagMfaRequired() {
        (mutableSession.value as? Session.SignedIn)?.let { mutableSession.value = Session.MfaRequired(it.user) }
    }

    suspend fun signOut() {
        runCatching { authenticatedRequest { api.mfaSignOut() } }
        cookies.clear()
        authRevision.incrementAndGet()
        if (firebaseSupported) firebase().signOut()
        mutableSession.value = if (firebaseSupported) Session.SignedOut else Session.SignedIn(previewUser)
    }

    fun friendlyError(error: Throwable): String = when (error) {
        is FirebaseAuthInvalidUserException, is FirebaseAuthInvalidCredentialsException ->
            "The email or password didn't match. Please try again."
        is FirebaseAuthUserCollisionException -> "An account already exists with that email."
        is FirebaseAuthWeakPasswordException -> "Use a stronger password (at least 6 characters)."
        is com.google.firebase.FirebaseNetworkException -> "Could not reach Firebase. Check your connection."
        is HttpException -> friendlyApiError(error.code())
        is ApiException -> com.duewise.app.domain.friendlyThrowable(error)
        else -> error.message ?: "We couldn't complete that request. Please try again."
    }
}
