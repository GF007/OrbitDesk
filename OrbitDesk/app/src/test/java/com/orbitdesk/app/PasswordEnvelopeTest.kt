package com.orbitdesk.app

import com.orbitdesk.app.data.PasswordEnvelope
import com.orbitdesk.app.domain.Computer
import com.orbitdesk.app.domain.DisplayPlan
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.KeyGenerator

class PasswordEnvelopeTest {
    private val profile = Computer("desk.example", "3389", "office\\demo")
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val sample = ByteArray(48).also { SecureRandom().nextBytes(it) }

    @Test fun uniqueNonceAndStableAcrossDisplayChanges() {
        val encoded = PasswordEnvelope.seal(key, profile, sample)
        assertNotEquals(encoded, PasswordEnvelope.seal(key, profile, sample))
        val dual = profile.copy(display = DisplayPlan(2560, 1440, 2))
        assertArrayEquals(sample, PasswordEnvelope.open(key, dual, encoded))
    }

    @Test fun anotherAccountPortOrHostCannotUseTheSameRecord() {
        val encoded = PasswordEnvelope.seal(key, profile, sample)
        for (other in listOf(profile.copy(user = "other"), profile.copy(port = "3390"),
            profile.copy(host = "new.example"), profile.copy(user = "another\\demo"))) {
            assertTrue(runCatching { PasswordEnvelope.open(key, other, encoded) }.isFailure)
        }
    }

    @Test fun tamperingTruncationAndWrongKeyAreRejected() {
        val encoded = PasswordEnvelope.seal(key, profile, sample)
        val bytes = Base64.getDecoder().decode(encoded)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        for (bad in listOf(Base64.getEncoder().encodeToString(bytes), "", "invalid!", encoded.take(16))) {
            assertTrue(runCatching { PasswordEnvelope.open(key, profile, bad) }.isFailure)
        }
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertTrue(runCatching { PasswordEnvelope.open(other, profile, encoded) }.isFailure)
        assertTrue(runCatching { PasswordEnvelope.seal(key, profile, byteArrayOf()) }.isFailure)
    }
}
