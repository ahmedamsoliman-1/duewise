package com.duewise.app.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ApiErrorsTest {
    @Test
    fun mfaCodeHasActionableMessage() {
        assertThat(friendlyApiError(403, "Denied", "mfa-required"))
            .isEqualTo("Two-factor verification is required to continue.")
    }

    @Test
    fun internalServerDetailsAreNotExposed() {
        assertThat(friendlyApiError(500, "Firestore internals: projects/private/path"))
            .isEqualTo("Duewise is temporarily unavailable. Please try again.")
    }

    @Test
    fun invalidMfaChallengeIsNotSessionExpiry() {
        assertThat(friendlyThrowable(com.duewise.app.data.api.ApiException(401, "That code didn't match. Check your authenticator app and try again.")))
            .isEqualTo("That code didn't match. Check your authenticator app and try again.")
    }

    @Test
    fun validationAndOfflineMessagesAreFriendly() {
        assertThat(friendlyApiError(422, "Validation failed.")).isEqualTo("Validation failed.")
        assertThat(friendlyApiError(401, "Token verbose error")).isEqualTo("Your session has expired. Please sign in again.")
    }
}
