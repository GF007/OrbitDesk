package com.orbitdesk.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import com.orbitdesk.app.domain.Computer
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Only ciphertext is persisted. This private preference file is excluded from backup and transfer.
internal class PasswordVault(context: Context) {
    private val storage = context.getSharedPreferences("orbit.passwords.v1", Context.MODE_PRIVATE)

    fun contains(profile: Computer) = storage.contains(profile.id)

    fun forget(profile: Computer) = storage.edit { remove(profile.id) }

    fun store(profile: Computer, sealed: String) = storage.edit { putString(profile.id, sealed) }

    // Keystore calls run on the connection worker. Never fall back to an unprotected key.
    private fun key(create: Boolean): SecretKey {
        val alias = "orbit.passwords.v1"
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        val spec = KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    fun seal(profile: Computer, password: ByteArray) = PasswordEnvelope.seal(key(true), profile, password)

    fun read(profile: Computer): ByteArray {
        val entry = checkNotNull(storage.getString(profile.id, null))
        return PasswordEnvelope.open(key(false), profile, entry)
    }
}

internal object PasswordEnvelope {
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128

    fun seal(key: SecretKey, profile: Computer, password: ByteArray): String {
        require(password.isNotEmpty())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val nonce = cipher.iv
        check(nonce.size == NONCE_BYTES)
        cipher.updateAAD(profile.id.toByteArray())
        return Base64.getEncoder().encodeToString(nonce + cipher.doFinal(password))
    }

    fun open(key: SecretKey, profile: Computer, entry: String): ByteArray {
        val bytes = Base64.getDecoder().decode(entry)
        require(bytes.size > NONCE_BYTES + TAG_BITS / 8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, NONCE_BYTES))
        cipher.updateAAD(profile.id.toByteArray())
        return cipher.doFinal(bytes, NONCE_BYTES, bytes.size - NONCE_BYTES)
    }
}
