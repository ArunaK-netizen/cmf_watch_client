package com.cmfwatch.companion.backup

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.cmfwatch.companion.BuildConfig
import com.cmfwatch.companion.features.WatchSettingsStore
import com.cmfwatch.companion.storage.LocalTelemetryStore
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.storage.UserGoals
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class GoogleUserAccount(
    val displayName: String,
    val email: String,
    val lastCloudBackupMs: Long? = null,
    val lastCloudSizeBytes: Long? = null
) {
    val initials: String
        get() = displayName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifEmpty { email.take(1).uppercase() }
}

data class CloudBackupRevision(
    val id: String,
    val modifiedMs: Long,
    val sizeBytes: Long,
    val isHead: Boolean
)

sealed interface DriveActionState {
    object Idle : DriveActionState
    data class Busy(val label: String) : DriveActionState
    data class Success(val message: String) : DriveActionState
    data class Failed(val message: String, val needsOAuthSetup: Boolean = false) : DriveActionState
}

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsResolution(val intentSender: IntentSender) : DriveAuthOutcome
    data class Error(val message: String, val needsOAuthSetup: Boolean) : DriveAuthOutcome
}

/**
 * Pure Kotlin decision rules preventing a fresh/reinstalled device from overwriting an existing
 * Google Drive backup before its history is restored & merged.
 */
object BackupSyncPolicy {
    enum class SignInAction {
        RESTORE_AND_MERGE,
        UPLOAD_INITIAL,
        NONE
    }

    fun decidePostSignIn(
        cloudFileExists: Boolean,
        cloudRestoredThisInstall: Boolean,
        hasLocalTelemetry: Boolean,
        autoBackupEnabled: Boolean
    ): SignInAction = when {
        cloudFileExists && !cloudRestoredThisInstall -> SignInAction.RESTORE_AND_MERGE
        !cloudFileExists && hasLocalTelemetry && autoBackupEnabled -> SignInAction.UPLOAD_INITIAL
        else -> SignInAction.NONE
    }

    fun canRunAutoBackup(
        cloudRestoredThisInstall: Boolean,
        autoBackupEnabled: Boolean,
        hasLocalTelemetry: Boolean,
        localPayloadBytes: Long,
        existingCloudSizeBytes: Long?
    ): Boolean {
        if (!cloudRestoredThisInstall || !autoBackupEnabled || !hasLocalTelemetry) return false
        if (existingCloudSizeBytes != null &&
            existingCloudSizeBytes > 4096L &&
            localPayloadBytes < (existingCloudSizeBytes * 0.65).toLong()
        ) {
            return false
        }
        return true
    }

    /** Picks the best earlier revision to merge alongside head if head looks overwritten/smaller. */
    fun findLargerEarlierRevision(revisions: List<CloudBackupRevision>): CloudBackupRevision? {
        val head = revisions.firstOrNull { it.isHead } ?: revisions.firstOrNull() ?: return null
        return revisions
            .filter { !it.isHead && it.sizeBytes > (head.sizeBytes * 1.35).toLong() + 1024L }
            .maxByOrNull { it.sizeBytes }
    }
}

/**
 * Signs in with Google via Play Services [AuthorizationClient] (no Firebase/Firestore required)
 * and stores/restores companion backups directly inside the signed-in user's own private
 * Google Drive `appDataFolder` via Drive REST API v3, including revision-level recovery.
 */
class GoogleDriveBackupManager private constructor(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("google_drive_backup", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _account = MutableStateFlow(loadSavedAccount())
    val account: StateFlow<GoogleUserAccount?> = _account.asStateFlow()

    private val _autoBackupEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_BACKUP, true))
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

    private val _revisions = MutableStateFlow<List<CloudBackupRevision>>(emptyList())
    val revisions: StateFlow<List<CloudBackupRevision>> = _revisions.asStateFlow()

    private val _actionState = MutableStateFlow<DriveActionState>(DriveActionState.Idle)
    val actionState: StateFlow<DriveActionState> = _actionState.asStateFlow()

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var lastAutoBackupAttemptMs: Long = 0L

    private var pendingAutoJob: Job? = null
    private val driveMutex = Mutex()

    private var cloudRestoredThisInstall: Boolean
        get() = prefs.getBoolean(KEY_CLOUD_SYNCED_THIS_INSTALL, false)
        set(value) = prefs.edit().putBoolean(KEY_CLOUD_SYNCED_THIS_INSTALL, value).apply()

    fun clearActionState() {
        _actionState.value = DriveActionState.Idle
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        _autoBackupEnabled.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_BACKUP, enabled).apply()
        if (enabled && _account.value != null && cloudRestoredThisInstall) {
            scheduleAutoBackup(minIntervalMs = 0L)
        }
    }

    /**
     * Coalesces sync/settings changes and silently backs up to Google Drive AppData in the background
     * ONLY after this install has already synced/merged with Google Drive (never overwriting pre-existing
     * cloud backups from a fresh install).
     */
    fun scheduleAutoBackup(minIntervalMs: Long = 10 * 60 * 1000L) {
        if (_account.value == null || !_autoBackupEnabled.value || !cloudRestoredThisInstall) return
        val lastSuccess = _account.value?.lastCloudBackupMs ?: 0L
        val now = System.currentTimeMillis()
        if (minIntervalMs > 0 && now - maxOf(lastSuccess, lastAutoBackupAttemptMs) < minIntervalMs) return

        pendingAutoJob?.cancel()
        pendingAutoJob = scope.launch {
            delay(3_000L)
            runAutoBackupInternal()
        }
    }

    private suspend fun runAutoBackupInternal() = driveMutex.withLock {
        if (_account.value == null || !_autoBackupEnabled.value) return@withLock
        lastAutoBackupAttemptMs = System.currentTimeMillis()

        val token = cachedToken ?: acquireSilentToken() ?: return@withLock
        val store = LocalTelemetryStore.getInstance(app)
        val hasTelemetry = store.hasAnyTelemetry()
        val payload = buildEncryptedBackupPayload(token)
        val payloadBytes = payload.toByteArray(Charsets.UTF_8).size.toLong()

        val cloudMeta = runCatching { findBackupFileInfo(token) }.getOrNull()
        if (!BackupSyncPolicy.canRunAutoBackup(
                cloudRestoredThisInstall = cloudRestoredThisInstall,
                autoBackupEnabled = _autoBackupEnabled.value,
                hasLocalTelemetry = hasTelemetry,
                localPayloadBytes = payloadBytes,
                existingCloudSizeBytes = cloudMeta?.sizeBytes
            )
        ) {
            Log.w(TAG, "Auto-backup blocked to protect existing cloud snapshot (cloud=${cloudMeta?.sizeBytes}, local=$payloadBytes)")
            return@withLock
        }

        runCatching {
            val size = if (cloudMeta != null) {
                updateDriveFile(token, cloudMeta.fileId, payload)
            } else {
                createDriveAppDataFile(token, payload)
            }
            val now = System.currentTimeMillis()
            updateCloudMetadata(now, size)
            refreshRevisionsInternal(token, cloudMeta?.fileId ?: findBackupFileId(token))
            Log.i(TAG, "Auto-backed up ${size / 1024} KB to Google Drive AppData")
        }.onFailure { err ->
            Log.w(TAG, "Silent auto-backup skipped: ${err.message}")
            if (err.message?.contains("401") == true) cachedToken = null
        }
    }

    private suspend fun acquireSilentToken(): String? {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(
                    listOf(
                        Scope(SCOPE_DRIVE_APPDATA),
                        Scope(SCOPE_PROFILE),
                        Scope(SCOPE_EMAIL)
                    )
                )
                .build()
            val result: AuthorizationResult = suspendCancellableCoroutine { cont ->
                Identity.getAuthorizationClient(app)
                    .authorize(request)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
            }
            if (result.hasResolution()) null
            else result.accessToken?.also { cachedToken = it }
        } catch (_: Exception) {
            null
        }
    }

    fun getAppSigningSha1(): String {
        return runCatching {
            val pm = app.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                info.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            val cert = signatures?.firstOrNull()?.toByteArray() ?: return "Unavailable"
            val digest = MessageDigest.getInstance("SHA-1").digest(cert)
            digest.joinToString(":") { "%02X".format(it) }
        }.getOrElse { "Unavailable" }
    }

    suspend fun signInAndAutoRestore(
        activity: Activity,
        onNeedsResolution: (IntentSender) -> Unit,
        onRestored: () -> Unit
    ): DriveAuthOutcome {
        _actionState.value = DriveActionState.Busy("Signing in with Google…")
        return when (val auth = requestAuthorization(activity)) {
            is DriveAuthOutcome.Authorized -> {
                handlePostSignInSync(auth.accessToken, onRestored)
                auth
            }
            is DriveAuthOutcome.NeedsResolution -> {
                _actionState.value = DriveActionState.Idle
                withContext(Dispatchers.Main) { onNeedsResolution(auth.intentSender) }
                auth
            }
            is DriveAuthOutcome.Error -> {
                _actionState.value = DriveActionState.Failed(auth.message, auth.needsOAuthSetup)
                auth
            }
        }
    }

    suspend fun completeSignInAndAutoRestore(
        activity: Activity,
        data: Intent?,
        onRestored: () -> Unit
    ): DriveAuthOutcome {
        _actionState.value = DriveActionState.Busy("Completing Google sign-in…")
        val outcome = completeResolution(activity, data)
        when (outcome) {
            is DriveAuthOutcome.Authorized -> handlePostSignInSync(outcome.accessToken, onRestored)
            is DriveAuthOutcome.Error -> _actionState.value = DriveActionState.Failed(outcome.message, outcome.needsOAuthSetup)
            is DriveAuthOutcome.NeedsResolution -> _actionState.value = DriveActionState.Idle
        }
        return outcome
    }

    private suspend fun handlePostSignInSync(token: String, onRestored: () -> Unit) = driveMutex.withLock {
        val store = LocalTelemetryStore.getInstance(app)
        val hasLocalData = store.hasAnyTelemetry()
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val cloudInfo = findBackupFileInfo(token)
                val revisionsList = if (cloudInfo != null) listBackupRevisions(token, cloudInfo.fileId) else emptyList()
                _revisions.value = revisionsList
                cloudInfo?.let { updateCloudMetadata(it.modifiedMs, it.sizeBytes) }

                when (
                    BackupSyncPolicy.decidePostSignIn(
                        cloudFileExists = cloudInfo != null,
                        cloudRestoredThisInstall = cloudRestoredThisInstall,
                        hasLocalTelemetry = hasLocalData,
                        autoBackupEnabled = _autoBackupEnabled.value
                    )
                ) {
                    BackupSyncPolicy.SignInAction.RESTORE_AND_MERGE -> {
                        val info = cloudInfo!!
                        _actionState.value = DriveActionState.Busy("Restoring & merging cloud backup…")
                        val largerEarlier = BackupSyncPolicy.findLargerEarlierRevision(revisionsList)
                        var mergedBytes = info.sizeBytes
                        if (largerEarlier != null) {
                            // Recover larger earlier revision first (preserving older history & settings),
                            // then merge current head telemetry on top so nothing is lost.
                            val earlierPayload = downloadDriveRevision(token, info.fileId, largerEarlier.id)
                            restoreFromBackupPayload(earlierPayload, token, preferExistingSettings = false)
                            mergedBytes = largerEarlier.sizeBytes
                        }
                        val headPayload = downloadDriveFile(token, info.fileId)
                        val preferLocalSettings = largerEarlier != null || WatchSettingsStore.getInstance(app).hasCustomConfig()
                        restoreFromBackupPayload(headPayload, token, preferExistingSettings = preferLocalSettings)
                        cloudRestoredThisInstall = true
                        val note = if (largerEarlier != null) {
                            "Signed in & recovered earlier backup (${(mergedBytes / 1024).coerceAtLeast(1)} KB) merged with latest data."
                        } else {
                            "Signed in & merged ${(mergedBytes / 1024).coerceAtLeast(1)} KB from Google Drive."
                        }
                        note to true
                    }
                    BackupSyncPolicy.SignInAction.UPLOAD_INITIAL -> {
                        _actionState.value = DriveActionState.Busy("Encrypting & backing up to Google Drive…")
                        val payload = buildEncryptedBackupPayload(token)
                        val bytes = createDriveAppDataFile(token, payload)
                        updateCloudMetadata(System.currentTimeMillis(), bytes)
                        cloudRestoredThisInstall = true
                        "Signed in & encrypted ${(bytes / 1024).coerceAtLeast(1)} KB to Google Drive." to false
                    }
                    BackupSyncPolicy.SignInAction.NONE -> {
                        cloudRestoredThisInstall = true
                        if (cloudInfo != null) "Signed in. Cloud backup (${(cloudInfo.sizeBytes / 1024).coerceAtLeast(1)} KB) ready." to false
                        else "Signed in. Auto-backup is active." to false
                    }
                }
            }
        }
        result.onSuccess { (msg, restored) ->
            if (restored) {
                withContext(Dispatchers.Main) { onRestored() }
            }
            _actionState.value = DriveActionState.Success(msg)
        }.onFailure { err ->
            Log.w(TAG, "Post sign-in sync note: ${err.message}")
            _actionState.value = DriveActionState.Failed("Could not sync with Google Drive: ${err.message ?: "Retry Restore"}")
        }
    }

    suspend fun loadRevisionsIfSignedIn(activity: Activity) {
        if (_account.value == null) return
        val token = cachedToken ?: when (val auth = requestAuthorization(activity)) {
            is DriveAuthOutcome.Authorized -> auth.accessToken
            else -> return
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val info = findBackupFileInfo(token)
                if (info != null) {
                    updateCloudMetadata(info.modifiedMs, info.sizeBytes)
                    _revisions.value = listBackupRevisions(token, info.fileId)
                }
            }
        }
    }

    suspend fun requestAuthorization(activity: Activity): DriveAuthOutcome {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(SCOPE_DRIVE_APPDATA),
                    Scope(SCOPE_PROFILE),
                    Scope(SCOPE_EMAIL)
                )
            )
            .build()
        return try {
            val result: AuthorizationResult = suspendCancellableCoroutine { cont ->
                Identity.getAuthorizationClient(activity)
                    .authorize(request)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
            }
            val token = result.accessToken
            when {
                result.hasResolution() -> DriveAuthOutcome.NeedsResolution(result.pendingIntent!!.intentSender)
                !token.isNullOrBlank() -> {
                    cachedToken = token
                    refreshUserInfo(token)
                    DriveAuthOutcome.Authorized(token)
                }
                else -> DriveAuthOutcome.Error("Google did not return an access token.", needsOAuthSetup = false)
            }
        } catch (e: ApiException) {
            Log.w(TAG, "Google authorization failed status=${e.statusCode}: ${e.message}")
            when (e.statusCode) {
                CommonStatusCodes.CANCELED ->
                    DriveAuthOutcome.Error("Sign-in cancelled.", needsOAuthSetup = false)
                CommonStatusCodes.DEVELOPER_ERROR, 10, 12500 ->
                    DriveAuthOutcome.Error(
                        "Google Drive OAuth client isn't configured yet for this app's signing SHA-1.",
                        needsOAuthSetup = true
                    )
                else ->
                    DriveAuthOutcome.Error(
                        "Google sign-in failed (code ${e.statusCode}). Make sure Google Drive API & OAuth client are configured in Google Cloud Console.",
                        needsOAuthSetup = e.statusCode in setOf(8, 10, 17, 12500)
                    )
            }
        } catch (e: Exception) {
            DriveAuthOutcome.Error("Couldn't connect to Google: ${e.message ?: "Unknown error"}", needsOAuthSetup = false)
        }
    }

    suspend fun completeResolution(activity: Activity, data: Intent?): DriveAuthOutcome {
        return try {
            val result = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (token.isNullOrBlank()) {
                DriveAuthOutcome.Error("Authorization was not completed.", needsOAuthSetup = false)
            } else {
                cachedToken = token
                refreshUserInfo(token)
                DriveAuthOutcome.Authorized(token)
            }
        } catch (e: ApiException) {
            Log.w(TAG, "Resolution failed status=${e.statusCode}: ${e.message}")
            DriveAuthOutcome.Error(
                if (e.statusCode == CommonStatusCodes.CANCELED) "Sign-in cancelled."
                else "Couldn't complete Google sign-in (code ${e.statusCode}).",
                needsOAuthSetup = e.statusCode == CommonStatusCodes.DEVELOPER_ERROR
            )
        } catch (e: Exception) {
            DriveAuthOutcome.Error("Sign-in failed: ${e.message ?: "Unknown error"}", needsOAuthSetup = false)
        }
    }

    suspend fun backupNow(activity: Activity, onNeedsResolution: (IntentSender) -> Unit) = driveMutex.withLock {
        _actionState.value = DriveActionState.Busy("Authorizing Google Drive…")
        val token = ensureToken(activity, onNeedsResolution) ?: return@withLock
        _actionState.value = DriveActionState.Busy("Encrypting & uploading backup…")
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildEncryptedBackupPayload(token)
                val existingId = findBackupFileId(token)
                val size = if (existingId != null) {
                    updateDriveFile(token, existingId, payload)
                } else {
                    createDriveAppDataFile(token, payload)
                }
                cloudRestoredThisInstall = true
                updateCloudMetadata(System.currentTimeMillis(), size)
                refreshRevisionsInternal(token, existingId ?: findBackupFileId(token))
                size
            }
        }
        outcome.onSuccess { bytes ->
            _actionState.value = DriveActionState.Success("Encrypted & backed up ${(bytes / 1024).coerceAtLeast(1)} KB to Google Drive.")
        }.onFailure { err ->
            Log.e(TAG, "Backup upload failed", err)
            if (err.message?.contains("401") == true) cachedToken = null
            _actionState.value = DriveActionState.Failed("Backup failed: ${err.message ?: "Check connection"}")
        }
    }

    suspend fun restoreNow(
        activity: Activity,
        onNeedsResolution: (IntentSender) -> Unit,
        onRestored: () -> Unit,
        revisionId: String? = null
    ) = driveMutex.withLock {
        _actionState.value = DriveActionState.Busy("Checking Google Drive backup…")
        val token = ensureToken(activity, onNeedsResolution) ?: return@withLock
        _actionState.value = DriveActionState.Busy(
            if (revisionId != null) "Downloading snapshot $revisionId…" else "Downloading & merging backup…"
        )
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val info = findBackupFileInfo(token)
                    ?: throw IOException("No CMF Companion backup found in your Google Drive yet.")
                val revisionsList = listBackupRevisions(token, info.fileId)
                _revisions.value = revisionsList

                val payloadText = if (revisionId != null) {
                    downloadDriveRevision(token, info.fileId, revisionId)
                } else {
                    // Check if an earlier revision was larger before head was overwritten
                    val largerEarlier = BackupSyncPolicy.findLargerEarlierRevision(revisionsList)
                    if (largerEarlier != null) {
                        val earlierPayload = downloadDriveRevision(token, info.fileId, largerEarlier.id)
                        restoreFromBackupPayload(earlierPayload, token, preferExistingSettings = false)
                    }
                    downloadDriveFile(token, info.fileId)
                }
                val preferLocalSettings = revisionId == null && BackupSyncPolicy.findLargerEarlierRevision(revisionsList) != null
                restoreFromBackupPayload(payloadText, token, preferExistingSettings = preferLocalSettings)
                cloudRestoredThisInstall = true
                updateCloudMetadata(info.modifiedMs, info.sizeBytes)
                payloadText.toByteArray(Charsets.UTF_8).size.toLong()
            }
        }
        outcome.onSuccess { bytes ->
            withContext(Dispatchers.Main) { onRestored() }
            _actionState.value = DriveActionState.Success(
                if (revisionId != null) "Recovered snapshot (${(bytes / 1024).coerceAtLeast(1)} KB) and merged history."
                else "Backup restored & merged from Google Drive."
            )
        }.onFailure { err ->
            Log.e(TAG, "Backup restore failed", err)
            if (err.message?.contains("401") == true) cachedToken = null
            _actionState.value = DriveActionState.Failed(err.message ?: "Couldn't restore backup.")
        }
    }

    fun exportBackupJsonString(): String = buildBackupJson()

    fun importBackupJsonString(jsonText: String): Result<Unit> = runCatching {
        restoreFromBackupJson(jsonText, preferExistingSettings = false)
        cloudRestoredThisInstall = true
    }

    fun signOut() {
        cachedToken = null
        prefs.edit().clear().apply()
        _account.value = null
        _revisions.value = emptyList()
        _actionState.value = DriveActionState.Idle
    }

    private suspend fun ensureToken(activity: Activity, onNeedsResolution: (IntentSender) -> Unit): String? {
        cachedToken?.let { return it }
        return when (val auth = requestAuthorization(activity)) {
            is DriveAuthOutcome.Authorized -> auth.accessToken
            is DriveAuthOutcome.NeedsResolution -> {
                _actionState.value = DriveActionState.Idle
                withContext(Dispatchers.Main) { onNeedsResolution(auth.intentSender) }
                null
            }
            is DriveAuthOutcome.Error -> {
                _actionState.value = DriveActionState.Failed(auth.message, auth.needsOAuthSetup)
                null
            }
        }
    }

    suspend fun refreshUserInfo(accessToken: String) {
        withContext(Dispatchers.IO) {
            runCatching { fetchAndCacheUserInfo(accessToken) }
                .onFailure { Log.w(TAG, "Could not fetch Google userinfo: ${it.message}") }
        }
    }

    private fun fetchAndCacheUserInfo(accessToken: String) {
        val infoJson = httpGet("https://www.googleapis.com/oauth2/v3/userinfo", accessToken)
        val obj = JSONObject(infoJson)
        val sub = obj.optString("sub").trim()
        val email = obj.optString("email").ifBlank { "Google Account" }.trim()
        val name = obj.optString("name").ifBlank { email.substringBefore('@') }
        if (sub.isNotEmpty()) {
            prefs.edit().putString(KEY_ACCOUNT_SUB, sub).apply()
        }
        val cloudInfo = runCatching { findBackupFileInfo(accessToken) }.getOrNull()
        val updated = GoogleUserAccount(
            displayName = name,
            email = email,
            lastCloudBackupMs = cloudInfo?.modifiedMs ?: _account.value?.lastCloudBackupMs,
            lastCloudSizeBytes = cloudInfo?.sizeBytes ?: _account.value?.lastCloudSizeBytes
        )
        saveAccount(updated)
        _account.value = updated
    }

    private fun resolveAccountKeys(token: String): List<String> {
        var sub = prefs.getString(KEY_ACCOUNT_SUB, null).orEmpty().trim()
        var email = prefs.getString(KEY_EMAIL, null).orEmpty().trim()
        if (sub.isEmpty()) {
            runCatching { fetchAndCacheUserInfo(token) }
            sub = prefs.getString(KEY_ACCOUNT_SUB, null).orEmpty().trim()
            email = prefs.getString(KEY_EMAIL, null).orEmpty().trim()
        }
        return listOf(sub, email.lowercase(), email).filter { it.isNotBlank() }.distinct()
    }

    // ------------------------------------------------------------------------------------
    // Serialization & Restore
    // ------------------------------------------------------------------------------------

    private fun buildEncryptedBackupPayload(token: String): String {
        val accountKey = resolveAccountKeys(token).firstOrNull()
            ?: throw IOException("Google account identifier missing for encryption.")
        return BackupCrypto.encrypt(buildBackupJson(), accountKey)
    }

    private fun restoreFromBackupPayload(rawPayload: String, token: String, preferExistingSettings: Boolean) {
        val keys = resolveAccountKeys(token)
        val jsonText = BackupCrypto.decryptIfEncrypted(rawPayload, keys)
        restoreFromBackupJson(jsonText, preferExistingSettings)
    }

    private fun buildBackupJson(): String {
        val goals = UserGoalStore(app).getGoals()
        val settings = WatchSettingsStore.getInstance(app).exportToJson()
        val telemetry = LocalTelemetryStore.getInstance(app).exportBackupJson()
        return BackupSnapshotCodec.encode(
            appVersion = BuildConfig.VERSION_NAME,
            goals = goals,
            settingsJson = settings,
            telemetryJson = telemetry
        )
    }

    private fun restoreFromBackupJson(raw: String, preferExistingSettings: Boolean) {
        val decoded = BackupSnapshotCodec.decode(raw)
        if (!preferExistingSettings || !WatchSettingsStore.getInstance(app).hasCustomConfig()) {
            UserGoalStore(app).saveGoals(decoded.goals)
        }
        WatchSettingsStore.getInstance(app).importFromJson(decoded.settingsJson, onlyIfMissing = preferExistingSettings)
        LocalTelemetryStore.getInstance(app).importBackupJson(decoded.telemetryJson)
    }

    // ------------------------------------------------------------------------------------
    // Drive REST v3 (`drive.appdata` + revisions)
    // ------------------------------------------------------------------------------------

    private data class CloudFileInfo(val fileId: String, val modifiedMs: Long, val sizeBytes: Long)

    private fun findBackupFileId(token: String): String? = findBackupFileInfo(token)?.fileId

    private fun findBackupFileInfo(token: String): CloudFileInfo? {
        val q = URLEncoder.encode("name='$BACKUP_FILE_NAME' and trashed=false", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&fields=files(id,name,modifiedTime,size)"
        val resp = JSONObject(httpGet(url, token))
        val files = resp.optJSONArray("files") ?: return null
        if (files.length() == 0) return null
        val f = files.getJSONObject(0)
        val id = f.optString("id").ifBlank { return null }
        val ms = runCatching { java.time.Instant.parse(f.optString("modifiedTime")).toEpochMilli() }.getOrDefault(0L)
        val size = f.optString("size").toLongOrNull() ?: 0L
        return CloudFileInfo(id, ms, size)
    }

    private fun listBackupRevisions(token: String, fileId: String): List<CloudBackupRevision> {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId/revisions?fields=revisions(id,modifiedTime,size)"
        val resp = JSONObject(httpGet(url, token))
        val arr = resp.optJSONArray("revisions") ?: return emptyList()
        val parsed = (0 until arr.length()).mapNotNull { idx ->
            val r = arr.optJSONObject(idx) ?: return@mapNotNull null
            val revId = r.optString("id").ifBlank { return@mapNotNull null }
            val ms = runCatching { java.time.Instant.parse(r.optString("modifiedTime")).toEpochMilli() }.getOrDefault(0L)
            val size = r.optString("size").toLongOrNull() ?: 0L
            CloudBackupRevision(revId, ms, size, isHead = false)
        }.sortedByDescending { it.modifiedMs }
        return parsed.mapIndexed { idx, rev -> rev.copy(isHead = idx == 0) }
    }

    private fun refreshRevisionsInternal(token: String, fileId: String?) {
        fileId ?: return
        runCatching { _revisions.value = listBackupRevisions(token, fileId) }
    }

    private fun downloadDriveFile(token: String, fileId: String): String =
        httpGet("https://www.googleapis.com/drive/v3/files/$fileId?alt=media", token)

    private fun downloadDriveRevision(token: String, fileId: String, revisionId: String): String =
        httpGet("https://www.googleapis.com/drive/v3/files/$fileId/revisions/$revisionId?alt=media", token)

    private fun updateDriveFile(token: String, fileId: String, json: String): Long {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val c = (URL("https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "PATCH"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            c.outputStream.use { it.write(bytes) }
            if (c.responseCode !in 200..299) {
                throw IOException("HTTP ${c.responseCode}: ${c.errorStream?.bufferedReader()?.readText().orEmpty()}")
            }
            return bytes.size.toLong()
        } finally {
            c.disconnect()
        }
    }

    private fun createDriveAppDataFile(token: String, json: String): Long {
        val boundary = "CmfCompanionBoundary${System.currentTimeMillis()}"
        val metadata = JSONObject()
            .put("name", BACKUP_FILE_NAME)
            .put("parents", org.json.JSONArray().put("appDataFolder"))
            .toString()
        val body = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata)
            append("\r\n--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(json)
            append("\r\n--$boundary--\r\n")
        }.toByteArray(Charsets.UTF_8)

        val c = (URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }
        try {
            c.outputStream.use { it.write(body) }
            if (c.responseCode !in 200..299) {
                throw IOException("HTTP ${c.responseCode}: ${c.errorStream?.bufferedReader()?.readText().orEmpty()}")
            }
            return json.toByteArray(Charsets.UTF_8).size.toLong()
        } finally {
            c.disconnect()
        }
    }

    private fun httpGet(url: String, token: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            if (c.responseCode !in 200..299) {
                throw IOException("HTTP ${c.responseCode}")
            }
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun LocalTelemetryStore.hasAnyTelemetry(): Boolean =
        getHeartRateSamples().isNotEmpty() ||
            getStepIntervals().isNotEmpty() ||
            getSleepSessions().isNotEmpty() ||
            getSavedWorkouts().isNotEmpty()

    // ------------------------------------------------------------------------------------
    // Local cache of account info
    // ------------------------------------------------------------------------------------

    private fun updateCloudMetadata(timestampMs: Long, sizeBytes: Long) {
        val current = _account.value ?: return
        val next = current.copy(lastCloudBackupMs = timestampMs, lastCloudSizeBytes = sizeBytes)
        saveAccount(next)
        _account.value = next
    }

    private fun saveAccount(account: GoogleUserAccount) {
        prefs.edit()
            .putString(KEY_NAME, account.displayName)
            .putString(KEY_EMAIL, account.email)
            .apply {
                if (account.lastCloudBackupMs != null) putLong(KEY_LAST_BACKUP_MS, account.lastCloudBackupMs)
                if (account.lastCloudSizeBytes != null) putLong(KEY_LAST_BACKUP_BYTES, account.lastCloudSizeBytes)
            }
            .apply()
    }

    private fun loadSavedAccount(): GoogleUserAccount? {
        val email = prefs.getString(KEY_EMAIL, null) ?: return null
        val name = prefs.getString(KEY_NAME, null) ?: email.substringBefore('@')
        val ms = prefs.getLong(KEY_LAST_BACKUP_MS, -1L).takeIf { it > 0L }
        val bytes = prefs.getLong(KEY_LAST_BACKUP_BYTES, -1L).takeIf { it > 0L }
        return GoogleUserAccount(name, email, ms, bytes)
    }

    companion object {
        private const val TAG = "GoogleDriveBackup"
        private const val TIMEOUT_MS = 20_000
        private const val BACKUP_FILE_NAME = "cmf_companion_backup.json"
        private const val SCOPE_DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        private const val SCOPE_PROFILE = "https://www.googleapis.com/auth/userinfo.profile"
        private const val SCOPE_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
        private const val KEY_NAME = "name"
        private const val KEY_EMAIL = "email"
        private const val KEY_ACCOUNT_SUB = "account_sub"
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
        private const val KEY_LAST_BACKUP_BYTES = "last_backup_bytes"
        private const val KEY_AUTO_BACKUP = "auto_backup_enabled"
        private const val KEY_CLOUD_SYNCED_THIS_INSTALL = "cloud_restored_this_install"

        @Volatile private var instance: GoogleDriveBackupManager? = null
        fun getInstance(context: Context): GoogleDriveBackupManager =
            instance ?: synchronized(this) { instance ?: GoogleDriveBackupManager(context).also { instance = it } }
    }
}

/** Pure Kotlin JSON serializer/deserializer for backup snapshots (unit-tested). */
object BackupSnapshotCodec {
    private const val SCHEMA_VERSION = 1

    data class DecodedBackup(
        val schemaVersion: Int,
        val exportedAtMs: Long,
        val goals: UserGoals,
        val settingsJson: JSONObject,
        val telemetryJson: JSONObject
    )

    fun encode(
        appVersion: String,
        goals: UserGoals,
        settingsJson: JSONObject,
        telemetryJson: JSONObject,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val goalsObj = JSONObject()
            .put("stepGoal", goals.stepGoal)
            .put("caloriesGoal", goals.caloriesGoal)
            .put("distanceGoalKm", goals.distanceGoalKm.toDouble())
            .put("exerciseMinutesGoal", goals.exerciseMinutesGoal)
            .put("standHoursGoal", goals.standHoursGoal)
            .put("weeklyDistanceGoalKm", goals.weeklyDistanceGoalKm.toDouble())
            .put("sleepGoalMinutes", goals.sleepGoalMinutes)
            .put("stressGoalMax", goals.stressGoalMax)
        return JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("appVersion", appVersion)
            .put("exportedAtMs", nowMs)
            .put("goals", goalsObj)
            .put("watchSettings", settingsJson)
            .put("telemetry", telemetryJson)
            .toString()
    }

    fun decode(raw: String): DecodedBackup {
        val root = JSONObject(raw)
        val version = root.optInt("schemaVersion", 0)
        require(version >= 1) { "Unsupported backup file format." }
        val g = root.optJSONObject("goals") ?: JSONObject()
        val goals = UserGoals(
            stepGoal = g.optInt("stepGoal", 10000),
            caloriesGoal = g.optInt("caloriesGoal", 650),
            distanceGoalKm = g.optDouble("distanceGoalKm", 8.0).toFloat(),
            exerciseMinutesGoal = g.optInt("exerciseMinutesGoal", 45),
            standHoursGoal = g.optInt("standHoursGoal", 12),
            weeklyDistanceGoalKm = g.optDouble("weeklyDistanceGoalKm", 30.0).toFloat(),
            sleepGoalMinutes = g.optInt("sleepGoalMinutes", 480),
            stressGoalMax = g.optInt("stressGoalMax", 59)
        )
        return DecodedBackup(
            schemaVersion = version,
            exportedAtMs = root.optLong("exportedAtMs", 0L),
            goals = goals,
            settingsJson = root.optJSONObject("watchSettings") ?: JSONObject(),
            telemetryJson = root.optJSONObject("telemetry") ?: JSONObject()
        )
    }
}
