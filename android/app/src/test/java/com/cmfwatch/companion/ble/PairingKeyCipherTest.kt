package com.cmfwatch.companion.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.KeyGenerator

class PairingKeyCipherTest {

    @Test
    fun encryptAndDecryptRoundTrip() {
        val key = aesKey()
        val pairingKey = ByteArray(16) { it.toByte() }

        val encrypted = PairingKeyCipher.encrypt(pairingKey, key)

        assertFalse(pairingKey.contentEquals(encrypted))
        assertArrayEquals(pairingKey, PairingKeyCipher.decrypt(encrypted, key))
    }

    @Test
    fun encryptionUsesFreshIvForEachEnvelope() {
        val key = aesKey()
        val pairingKey = ByteArray(16) { it.toByte() }

        val first = PairingKeyCipher.encrypt(pairingKey, key)
        val second = PairingKeyCipher.encrypt(pairingKey, key)

        assertNotEquals(first.toList(), second.toList())
    }

    @Test
    fun decryptRejectsTamperedEnvelope() {
        val key = aesKey()
        val encrypted = PairingKeyCipher.encrypt(ByteArray(16) { it.toByte() }, key)
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()

        assertThrows(Exception::class.java) {
            PairingKeyCipher.decrypt(encrypted, key)
        }
    }

    private fun aesKey() = KeyGenerator.getInstance("AES").apply {
        init(256)
    }.generateKey()
}
