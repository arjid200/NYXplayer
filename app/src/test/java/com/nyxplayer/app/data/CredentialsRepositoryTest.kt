package com.nyxplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CredentialsRepositoryTest {

    @Test
    fun serializeAndDeserialize_roundTripsValidCredentials() {
        val original = UserCredentials(
            apiId = 123456,
            apiHash = "0123456789abcdef0123456789abcdef",
            botToken = "999999:AAH-test-token",
            allowedUserId = 424242L
        )

        val json = CredentialsRepository.serializeCredentials(original)
        val decoded = CredentialsRepository.deserializeCredentials(json)

        assertEquals(original, decoded)
    }

    @Test
    fun deserialize_returnsNullForInvalidOrIncompleteData() {
        assertNull(CredentialsRepository.deserializeCredentials("not-valid-credentials"))
        assertNull(
            CredentialsRepository.deserializeCredentials(
                "apiId=0\napiHash=abc\nbotToken=123:xyz"
            )
        )
        assertNull(
            CredentialsRepository.deserializeCredentials(
                "apiId=123\napiHash=\nbotToken=123:xyz"
            )
        )
        assertNull(
            CredentialsRepository.deserializeCredentials(
                "apiId=123\napiHash=abc\nbotToken="
            )
        )
    }
}
