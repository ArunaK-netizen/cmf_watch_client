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
 * Signs in with Google via Play Services [AuthorizationClient] (no Firebase/Firestore required)
 * and stores/restores companion backups directly inside the signed-in user's own private
 * Google Drive `appDataFolder` via Drive REST API v3.
 */
class GoogleDriveBackupManager private constructor(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("google_drive_backup", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _account = MutableStateFlow(loadSavedAccount())
    val account: StateFlow<GoogleUserAccount?> = _account.asStateFlow()

    private val _autoBackupEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_BACKUP, true))
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

    private val _actionState = MutableStateFlow<DriveActionState>(DriveActionState.Idle)
    val actionState: StateFlow<DriveActionState> = _actionState.asStateFlow()

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var lastAutoBackupAttemptMs: Long = 0L

    private var pendingAutoJob: Job? = null
    private val driveMutex = Mutex()

    fun clearActionState() {
        _actionState.value = DriveActionState.Idle
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        _autoBackupEnabled.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_BACKUP, enabled).apply()
        if (enabled && _account.value != null) {
            scheduleAutoBackup(minIntervalMs = 0L)
        }
    }

    /**
     * Coalesces sync/settings changes and silently backs up to Google Drive AppData in the background
     * whenever the user is signed in and auto-backup is enabled.
     */
    fun scheduleAutoBackup(minIntervalMs: Long = 10 * 60 * 1000L) {
        if (_account.value == null || !_autoBackupEnabled.value) return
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
        val store = LocalTelemetryStore.getInstance(app)
        val hasTelemetry = store.getHeartRateSamples().isNotEmpty() ||
            store.getStepIntervals().isNotEmpty() ||
            store.getSleepSessions().isNotEmpty() ||
            store.getSavedWorkouts().isNotEmpty()
        val existingMeta = _account.value?.lastCloudSizeBytes ?: 0L
        if (!hasTelemetry && existingMeta > 2048L) return@withLock

        val token = cachedToken ?: acquireSilentToken() ?: return@withLock
        runCatching {
            val payload = buildBackupJson()
            val existingId = findBackupFileId(token)
            val size = if (existingId != null) {
                updateDriveFile(token, existingId, payload)
            } else {
                createDriveAppDataFile(token, payload)
            }
            updateCloudMetadata(System.currentTimeMillis(), size)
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

    suspend fun signInAndAutoRestoreIfEmpty(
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

    suspend fun completeSignInAndAutoRestoreIfEmpty(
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

    private suspend fun handlePostSignInSync(token: String, onRestored: () -> Unit) {
        val store = LocalTelemetryStore.getInstance(app)
        val hasLocalData = store.getHeartRateSamples().isNotEmpty() ||
            store.getStepIntervals().isNotEmpty() ||
            store.getSleepSessions().isNotEmpty() ||
            store.getSavedWorkouts().isNotEmpty()

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val fileId = findBackupFileId(token)
                when {
                    !hasLocalData && fileId != null -> {
                        _actionState.value = DriveActionState.Busy("Restoring backup from Google Drive…")
                        val jsonText = downloadDriveFile(token, fileId)
                        restoreFromBackupJson(jsonText)
                        val bytes = jsonText.toByteArray(Charsets.UTF_8).size.toLong()
                        val meta = findBackupFileMeta(token)
                        updateCloudMetadata(meta?.first ?: System.currentTimeMillis(), meta?.second ?: bytes)
                        "Restored ${(bytes / 1024).coerceAtLeast(1)} KB from Google Drive." to true
                    }
                    hasLocalData && fileId == null && _autoBackupEnabled.value -> {
                        _actionState.value = DriveActionState.Busy("Backing up your data to Google Drive…")
                        val payload = buildBackupJson()
                        val bytes = createDriveAppDataFile(token, payload)
                        updateCloudMetadata(System.currentTimeMillis(), bytes)
                        "Signed in & backed up ${(bytes / 1024).coerceAtLeast(1)} KB to Google Drive." to false
                    }
                    fileId != null -> {
                        "Signed in. Cloud backup found on Google Drive." to false
                    }
                    else -> {
                        "Signed in. Auto-backup is active." to false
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
            _actionState.value = DriveActionState.Success("Signed in. Tap Restore or Back up anytime.")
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

    suspend fun backupNow(activity: Activity, onNeedsResolution: (IntentSender) -> Unit) {
        _actionState.value = DriveActionState.Busy("Authorizing Google Drive…")
        val token = ensureToken(activity, onNeedsResolution) ?: return
        _actionState.value = DriveActionState.Busy("Encrypting & uploading backup…")
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildBackupJson()
                val existingId = findBackupFileId(token)
                val size = if (existingId != null) {
                    updateDriveFile(token, existingId, payload)
                } else {
                    createDriveAppDataFile(token, payload)
                }
                val now = System.currentTimeMillis()
                updateCloudMetadata(now, size)
                size
            }
        }
        outcome.onSuccess { bytes ->
            _actionState.value = DriveActionState.Success("Backed up ${bytes / 1024} KB to your Google Drive.")
        }.onFailure { err ->
            Log.e(TAG, "Backup upload failed", err)
            if (err.message?.contains("401") == true) cachedToken = null
            _actionState.value = DriveActionState.Failed("Backup failed: ${err.message ?: "Check connection"}")
        }
    }

    suspend fun restoreNow(
        activity: Activity,
        onNeedsResolution: (IntentSender) -> Unit,
        onRestored: () -> Unit
    ) {
        _actionState.value = DriveActionState.Busy("Checking Google Drive backup…")
        val token = ensureToken(activity, onNeedsResolution) ?: return
        _actionState.value = DriveActionState.Busy("Downloading & restoring data…")
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val fileId = findBackupFileId(token)
                    ?: throw IOException("No CMF Companion backup found in your Google Drive yet.")
                val jsonText = downloadDriveFile(token, fileId)
                restoreFromBackupJson(jsonText)
            }
        }
        outcome.onSuccess {
            withContext(Dispatchers.Main) { onRestored() }
            _actionState.value = DriveActionState.Success("Backup restored from Google Drive.")
        }.onFailure { err ->
            Log.e(TAG, "Backup restore failed", err)
            if (err.message?.contains("401") == true) cachedToken = null
            _actionState.value = DriveActionState.Failed(err.message ?: "Couldn't restore backup.")
        }
    }

    fun exportBackupJsonString(): String = buildBackupJson()

    fun importBackupJsonString(jsonText: String): Result<Unit> = runCatching {
        restoreFromBackupJson(jsonText)
    }

    fun signOut() {
        cachedToken = null
        prefs.edit().clear().apply()
        _account.value = null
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
            runCatching {
                val infoJson = httpGet("https://www.googleapis.com/oauth2/v3/userinfo", accessToken)
                val obj = JSONObject(infoJson)
                val email = obj.optString("email").ifBlank { "Google Account" }
                val name = obj.optString("name").ifBlank { email.substringBefore('@') }
                val cloudMeta = runCatching { findBackupFileMeta(accessToken) }.getOrNull()
                val updated = GoogleUserAccount(
                    displayName = name,
                    email = email,
                    lastCloudBackupMs = cloudMeta?.first ?: _account.value?.lastCloudBackupMs,
                    lastCloudSizeBytes = cloudMeta?.second ?: _account.value?.lastCloudSizeBytes
                )
                saveAccount(updated)
                _account.value = updated
            }.onFailure {
                Log.w(TAG, "Could not fetch Google userinfo: ${it.message}")
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Serialization & Restore
    // ------------------------------------------------------------------------------------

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

    private fun restoreFromBackupJson(raw: String) {
        val decoded = BackupSnapshotCodec.decode(raw)
        UserGoalStore(app).saveGoals(decoded.goals)
        WatchSettingsStore.getInstance(app).importFromJson(decoded.settingsJson)
        LocalTelemetryStore.getInstance(app).importBackupJson(decoded.telemetryJson)
    }

    // ------------------------------------------------------------------------------------
    // Drive REST v3 (`drive.appdata`)
    // ------------------------------------------------------------------------------------

    private fun findBackupFileId(token: String): String? {
        val q = URLEncoder.encode("name='$BACKUP_FILE_NAME' and trashed=false", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&fields=files(id,name,modifiedTime,size)"
        val resp = JSONObject(httpGet(url, token))
        val files = resp.optJSONArray("files") ?: return null
        if (files.length() == 0) return null
        return files.getJSONObject(0).optString("id").ifBlank { null }
    }

    private fun findBackupFileMeta(token: String): Pair<Long, Long>? {
        val q = URLEncoder.encode("name='$BACKUP_FILE_NAME' and trashed=false", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&fields=files(id,modifiedTime,size)"
        val resp = JSONObject(httpGet(url, token))
        val files = resp.optJSONArray("files") ?: return null
        if (files.length() == 0) return null
        val f = files.getJSONObject(0)
        val ms = runCatching { java.time.Instant.parse(f.optString("modifiedTime")).toEpochMilli() }.getOrNull() ?: return null
        val size = f.optString("size").toLongOrNull() ?: 0L
        return ms to size
    }

    private fun downloadDriveFile(token: String, fileId: String): String =
        httpGet("https://www.googleapis.com/drive/v3/files/$fileId?alt=media", token)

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
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
        private const val KEY_LAST_BACKUP_BYTES = "last_backup_bytes"
        private const val KEY_AUTO_BACKUP = "auto_backup_enabled"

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
            weeklyDistanceGoalKm = g.optDouble("weeklyDistanceGoalKm", 30.0).toFloat()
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
