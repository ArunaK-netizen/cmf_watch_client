package com.cmfwatch.companion.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSyncPolicyTest {

    @Test
    fun freshInstallMergesCloudBackupEvenWhenWatchSyncedTodayFirst() {
        assertEquals(
            BackupSyncPolicy.SignInAction.RESTORE_AND_MERGE,
            BackupSyncPolicy.decidePostSignIn(
                cloudFileExists = true,
                cloudRestoredThisInstall = false,
                hasLocalTelemetry = true,
                autoBackupEnabled = true
            )
        )
        assertEquals(
            BackupSyncPolicy.SignInAction.UPLOAD_INITIAL,
            BackupSyncPolicy.decidePostSignIn(
                cloudFileExists = false,
                cloudRestoredThisInstall = false,
                hasLocalTelemetry = true,
                autoBackupEnabled = true
            )
        )
        assertEquals(
            BackupSyncPolicy.SignInAction.NONE,
            BackupSyncPolicy.decidePostSignIn(
                cloudFileExists = true,
                cloudRestoredThisInstall = true,
                hasLocalTelemetry = true,
                autoBackupEnabled = true
            )
        )
    }

    @Test
    fun autoBackupBlocksBeforeCloudRestoreAndRejectsShrinkingCloudSnapshot() {
        assertFalse(
            BackupSyncPolicy.canRunAutoBackup(
                cloudRestoredThisInstall = false,
                autoBackupEnabled = true,
                hasLocalTelemetry = true,
                localPayloadBytes = 4_000L,
                existingCloudSizeBytes = 50_000L
            )
        )
        assertFalse(
            BackupSyncPolicy.canRunAutoBackup(
                cloudRestoredThisInstall = true,
                autoBackupEnabled = true,
                hasLocalTelemetry = true,
                localPayloadBytes = 4_000L,
                existingCloudSizeBytes = 50_000L
            )
        )
        assertTrue(
            BackupSyncPolicy.canRunAutoBackup(
                cloudRestoredThisInstall = true,
                autoBackupEnabled = true,
                hasLocalTelemetry = true,
                localPayloadBytes = 52_000L,
                existingCloudSizeBytes = 50_000L
            )
        )
    }

    @Test
    fun findsLargerEarlierRevisionAfterPartialOverwrite() {
        val revisions = listOf(
            CloudBackupRevision("rev2", modifiedMs = 2_000L, sizeBytes = 4_200L, isHead = true),
            CloudBackupRevision("rev1", modifiedMs = 1_000L, sizeBytes = 48_000L, isHead = false)
        )
        val recovered = BackupSyncPolicy.findLargerEarlierRevision(revisions)
        assertNotNull(recovered)
        assertEquals("rev1", recovered!!.id)

        val healthy = listOf(
            CloudBackupRevision("rev2", modifiedMs = 2_000L, sizeBytes = 50_000L, isHead = true),
            CloudBackupRevision("rev1", modifiedMs = 1_000L, sizeBytes = 48_000L, isHead = false)
        )
        assertNull(BackupSyncPolicy.findLargerEarlierRevision(healthy))
    }
}
