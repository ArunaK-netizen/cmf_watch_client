package com.cmfwatch.companion.backup

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM AES-256-GCM encryption for Google Drive AppData backups (no Android SDK dependency).
 * Ensures stored Drive snapshots contain no plaintext health telemetry, settings, or goals,
 * while deriving keys deterministically from the user's Google account identity + per-backup salt
 * so auto-restore works seamlessly across reinstalls and other devices signed into the same account.
 */
object BackupCrypto {

    private const val ENVELOPE_VERSION = 1
    private const val ALGORITHM = "AES-256-GCM"
    private const val CIPHER_TRANSFORM = "AES/GCM/NoPadding"
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val KDF_ITERATIONS = 60_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val AAD_CONTEXT = "cmf-companion-drive-backup-v1"
    private const val APP_PEPPER = "cmf.watch.companion::drive.appdata::key-derivation-v1"

    private val secureRandom = SecureRandom()
    private val encryptedVersionRegex = Regex("""^\s*\{\s*"cmfEncrypted"\s*:\s*(\d+)""")
    private val iterRegex = Regex(""""iter"\s*:\s*(\d+)""")
    private val saltRegex = Regex(""""salt"\s*:\s*"([^"]+)"""")
    private val ivRegex = Regex(""""iv"\s*:\s*"([^"]+)"""")
    private val ciphertextRegex = Regex(""""ciphertext"\s*:\s*"([^"]+)"""")

    fun isEncryptedEnvelope(raw: String): Boolean {
        val version = encryptedVersionRegex.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return version >= 1 && ciphertextRegex.containsMatchIn(raw)
    }

    fun encrypt(plainJson: String, accountId: String): String {
        val cleanId = accountId.trim()
        require(cleanId.isNotEmpty()) { "Missing Google account identifier for backup encryption." }

        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_BYTES).also(secureRandom::nextBytes)
        val key = deriveKey(cleanId, salt, KDF_ITERATIONS)

        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(AAD_CONTEXT.toByteArray(StandardCharsets.UTF_8))
        val ciphertext = cipher.doFinal(plainJson.toByteArray(StandardCharsets.UTF_8))

        val b64 = Base64.getEncoder()
        return buildString(ciphertext.size + 256) {
            append("""{"cmfEncrypted":$ENVELOPE_VERSION""")
            append(""","alg":"$ALGORITHM"""")
            append(""","kdf":"$KDF_ALGORITHM"""")
            append(""","iter":$KDF_ITERATIONS""")
            append(""","salt":"${b64.encodeToString(salt)}"""")
            append(""","iv":"${b64.encodeToString(iv)}"""")
            append(""","ciphertext":"${b64.encodeToString(ciphertext)}"""")
            append('}')
        }
    }

    /**
     * Decrypts an encrypted backup envelope using any matching [candidateAccountKeys] (e.g. Google `sub`
     * or lowercase `email`). Legacy unencrypted JSON snapshots pass through untouched so older cloud
     * backups upgrade cleanly on next sync.
     */
    fun decryptIfEncrypted(rawPayload: String, candidateAccountKeys: List<String>): String {
        if (!isEncryptedEnvelope(rawPayload)) {
            return rawPayload
        }

        val saltB64 = saltRegex.find(rawPayload)?.groupValues?.get(1)
            ?: error("Missing encryption salt in backup.")
        val ivB64 = ivRegex.find(rawPayload)?.groupValues?.get(1)
            ?: error("Missing encryption IV in backup.")
        val cipherB64 = ciphertextRegex.find(rawPayload)?.groupValues?.get(1)
            ?: error("Missing ciphertext in backup.")
        val iter = (iterRegex.find(rawPayload)?.groupValues?.get(1)?.toIntOrNull() ?: KDF_ITERATIONS)
            .coerceIn(10_000, 300_000)

        val dec = Base64.getDecoder()
        val salt = dec.decode(saltB64)
        val iv = dec.decode(ivB64)
        val ciphertext = dec.decode(cipherB64)

        val keys = candidateAccountKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        require(keys.isNotEmpty()) { "Sign in with Google to decrypt this backup." }

        var lastError: Exception? = null
        for (accountKey in keys) {
            try {
                val key = deriveKey(accountKey, salt, iter)
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
                cipher.updateAAD(AAD_CONTEXT.toByteArray(StandardCharsets.UTF_8))
                val plainBytes = cipher.doFinal(ciphertext)
                return String(plainBytes, StandardCharsets.UTF_8)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw IllegalStateException("Could not decrypt backup with this Google account.", lastError)
    }

    private fun deriveKey(accountId: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
        val spec = PBEKeySpec("$accountId::$APP_PEPPER".toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        val encoded = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(encoded, "AES")
    }
}
