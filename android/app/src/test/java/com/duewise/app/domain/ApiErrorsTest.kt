package com.duewise.app.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ApiErrorsTest {
    @Test
    fun internalServerDetailsAreNotExposed() {
        assertThat(friendlyApiError(500, "Firestore internals: projects/private/path"))
            .isEqualTo("Duewise is temporarily unavailable. Please try again.")
    }

    @Test
    fun membershipDenialIsActionable() {
        assertThat(friendlyApiError(403, "You do not have Duewise access yet.", "no_membership"))
            .isEqualTo("You don't have permission to do that.")
    }

    @Test
    fun validationAndOfflineMessagesAreFriendly() {
        assertThat(friendlyApiError(422, "Validation failed.")).isEqualTo("Validation failed.")
        assertThat(friendlyApiError(401, "Token verbose error")).isEqualTo("Your session has expired. Please sign in again.")
    }
}
