package com.duewise.app.domain

import java.io.IOException

/** Pure, Firebase-independent message mapping kept testable on the JVM. */
fun friendlyApiError(status: Int? = null, serverMessage: String? = null, code: String? = null): String {
    if (code == "mfa-required") return "Two-factor verification is required to continue."
    val server = serverMessage?.trim()?.takeIf { it.isNotEmpty() && it.length <= 240 }
    if (server != null && status != 401 && status != 403 && status != 404 && status != 500) return server
    return when (status) {
        400, 422 -> server ?: "Check the highlighted details and try again."
        401 -> "Your session has expired. Please sign in again."
        403 -> "You don't have permission to do that."
        404 -> "That item could not be found. Refresh and try again."
        409 -> server ?: "That change conflicts with newer information. Refresh and try again."
        413 -> "That file is too large to upload."
        429 -> "Too many requests. Please wait a moment and try again."
        in 500..599 -> "Duewise is temporarily unavailable. Please try again."
        else -> server ?: "We couldn't complete that request. Please try again."
    }
}

fun friendlyThrowable(error: Throwable): String = when (error) {
    is IOException -> "Can't reach Duewise. Check your connection and try again."
    else -> error.message?.takeIf { it.isNotBlank() && it.length <= 240 }
        ?: "We couldn't complete that request. Please try again."
}
