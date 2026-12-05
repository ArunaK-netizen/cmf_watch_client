package com.cmfwatch.companion.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {

    @Test
    fun encryptsAndDecryptsAcrossDevicesWithoutLeakingPlaintext() {
        val plain = """{"schemaVersion":1,"goals":{"stepGoal":9000,"caloriesGoal":550},"watchSettings":{"raiseToWake":true},"telemetry":{"sleep":"sensitive-sleep-data-85"}}"""

        val encrypted = BackupCrypto.encrypt(plain, accountId = "108456789012345678901")

        assertTrue(BackupCrypto.isEncryptedEnvelope(encrypted))
        assertFalse(encrypted.contains("sensitive-sleep-data-85"))
        assertFalse(encrypted.contains("raiseToWake"))
        assertFalse(encrypted.contains("schemaVersion"))

        // Second encryption produces distinct salt & IV
        val encrypted2 = BackupCrypto.encrypt(plain, accountId = "108456789012345678901")
        assertNotEquals(encrypted, encrypted2)

        val decrypted = BackupCrypto.decryptIfEncrypted(
            encrypted,
            listOf("108456789012345678901", "user@example.com")
        )
        assertEquals(plain, decrypted)
    }

    @Test(expected = IllegalStateException::class)
    fun wrongAccountFailsDecryptionWithAuthenticationError() {
        val encrypted = BackupCrypto.encrypt("{\"schemaVersion\":1}", accountId = "account-A")
        BackupCrypto.decryptIfEncrypted(encrypted, listOf("account-B"))
    }

    @Test
    fun legacyPlaintextSnapshotsPassThroughCleanly() {
        val legacy = "{\"schemaVersion\":1,\"telemetry\":{}}"
        assertFalse(BackupCrypto.isEncryptedEnvelope(legacy))
        assertEquals(legacy, BackupCrypto.decryptIfEncrypted(legacy, listOf("any-id")))
    }
}
