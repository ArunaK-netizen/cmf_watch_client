package com.cmfwatch.companion.ble

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class PairingKeyStorage(
    private val preferences: SharedPreferences
) {
    fun hasSavedKey(): Boolean =
        preferences.contains(KEY_ENCRYPTED_AUTH) || preferences.contains(KEY_LEGACY_AUTH)

    fun load(): ByteArray? {
        val encrypted = preferences.getString(KEY_ENCRYPTED_AUTH, null)
        if (encrypted != null) {
            return try {
                PairingKeyCipher.decrypt(Base64.decode(encrypted, Base64.NO_WRAP), getOrCreateKey())
                    .also(::validateKey)
            } catch (e: PairingKeyStorageException) {
                throw e
            } catch (e: Exception) {
                throw PairingKeyStorageException(
                    "Saved pairing data couldn't be decrypted. Unpair the watch and pair it again.",
                    e
                )
            }
        }

        val legacyHex = preferences.getString(KEY_LEGACY_AUTH, null) ?: return null
        val legacyKey = try {
            legacyHex.hexToBytes().also(::validateKey)
        } catch (e: Exception) {
            throw PairingKeyStorageException(
                "Saved pairing data is invalid. Unpair the watch and pair it again.",
                e
            )
        }
        save(legacyKey)
        return legacyKey
    }

    fun save(authKey: ByteArray) {
        validateKey(authKey)
        val encoded = try {
            Base64.encodeToString(PairingKeyCipher.encrypt(authKey, getOrCreateKey()), Base64.NO_WRAP)
        } catch (e: PairingKeyStorageException) {
            throw e
        } catch (e: Exception) {
            throw PairingKeyStorageException("Couldn't securely save watch pairing data.", e)
        }
        val saved = preferences.edit()
            .putString(KEY_ENCRYPTED_AUTH, encoded)
            .remove(KEY_LEGACY_AUTH)
            .commit()
        if (!saved) throw PairingKeyStorageException("Couldn't save watch pairing data.")
    }

    fun clear() {
        preferences.edit()
            .remove(KEY_ENCRYPTED_AUTH)
            .remove(KEY_LEGACY_AUTH)
            .apply()
    }

    private fun getOrCreateKey(): SecretKey = synchronized(KEY_LOCK) {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@synchronized it }

            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE).run {
                init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .build()
                )
                generateKey()
            }
        } catch (e: Exception) {
            throw PairingKeyStorageException("Couldn't access secure storage for watch pairing data.", e)
        }
    }

    private fun validateKey(key: ByteArray) {
        if (key.size != AUTH_KEY_LENGTH) throw IOException("Pairing key must be 16 bytes.")
    }

    private fun String.hexToBytes(): ByteArray {
        if (length % 2 != 0 || any { it.digitToIntOrNull(16) == null }) {
            throw IOException("Invalid pairing key encoding.")
        }
        return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "cmf_watch_pairing_key_aes_gcm_v1"
        const val KEY_ENCRYPTED_AUTH = "auth_key_aes_gcm_v1"
        const val KEY_LEGACY_AUTH = "auth_key_hex"
        const val AUTH_KEY_LENGTH = 16
        val KEY_LOCK = Any()
    }
}

internal class PairingKeyStorageException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

internal object PairingKeyCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12
    private const val TAG_LENGTH_BITS = 128

    fun encrypt(plaintext: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ciphertext = cipher.doFinal(plaintext)
        return cipher.iv + ciphertext
    }

    fun decrypt(envelope: ByteArray, key: SecretKey): ByteArray {
        if (envelope.size <= IV_LENGTH + TAG_LENGTH_BITS / 8) {
            throw IOException("Encrypted pairing data is incomplete.")
        }
        val iv = envelope.copyOfRange(0, IV_LENGTH)
        val ciphertext = envelope.copyOfRange(IV_LENGTH, envelope.size)
        return Cipher.getInstance(TRANSFORMATION).run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            doFinal(ciphertext)
        }
    }
}
