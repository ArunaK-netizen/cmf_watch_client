package com.cmfwatch.companion.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.cmfwatch.companion.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val publishedAt: String,
    val apkName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val htmlUrl: String
)

sealed interface AppUpdateState {
    object Idle : AppUpdateState
    object Checking : AppUpdateState
    data class UpToDate(val currentVersion: String) : AppUpdateState
    data class Available(val release: AppReleaseInfo) : AppUpdateState
    data class Downloading(val release: AppReleaseInfo, val progress: Float, val downloadedMb: Float, val totalMb: Float) : AppUpdateState
    data class ReadyToInstall(val release: AppReleaseInfo, val apkFile: File) : AppUpdateState
    data class Failed(val message: String, val release: AppReleaseInfo? = null) : AppUpdateState
}

/**
 * Checks the repository's GitHub Releases (`ArunaK-netizen/cmf_watch_client`) for newer signed APKs,
 * streams downloads into cache with live progress, and triggers Android's package installer via FileProvider.
 */
class AppUpdateManager private constructor(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("app_updates", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    @Volatile
    private var checkedAutomaticallyThisSession = false

    fun dismissDialog() {
        _state.value = AppUpdateState.Idle
    }

    fun skipVersion(tagName: String) {
        prefs.edit().putString(KEY_SKIPPED_TAG, tagName).apply()
        _state.value = AppUpdateState.Idle
    }

    suspend fun checkOnStartupIfNeeded() {
        if (checkedAutomaticallyThisSession) return
        checkedAutomaticallyThisSession = true
        val skipped = prefs.getString(KEY_SKIPPED_TAG, null)
        val release = fetchLatestRelease().getOrNull() ?: return
        if (release.tagName == skipped) return
        val hasUpdate = ReleaseVersion.isUpdateAvailable(
            remoteTag = release.tagName,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentCiBuild = BuildConfig.CI_BUILD_NUMBER,
            includeLocalToCi = false
        )
        if (hasUpdate) {
            _state.value = AppUpdateState.Available(release)
        }
    }

    suspend fun checkManually() {
        _state.value = AppUpdateState.Checking
        val result = fetchLatestRelease()
        result.onSuccess { release ->
            val hasUpdate = ReleaseVersion.isUpdateAvailable(
                remoteTag = release.tagName,
                currentVersionName = BuildConfig.VERSION_NAME,
                currentCiBuild = BuildConfig.CI_BUILD_NUMBER,
                includeLocalToCi = true
            )
            _state.value = if (hasUpdate) {
                AppUpdateState.Available(release)
            } else {
                AppUpdateState.UpToDate(currentVersionLabel())
            }
        }.onFailure { e ->
            _state.value = AppUpdateState.Failed(
                if (e.message?.contains("404") == true) "No published APK releases found on GitHub yet."
                else "Couldn't check for updates. Check your internet connection."
            )
        }
    }

    suspend fun downloadAndInstall(release: AppReleaseInfo) {
        _state.value = AppUpdateState.Downloading(release, 0f, 0f, release.sizeBytes / (1024f * 1024f))
        val downloaded = withContext(Dispatchers.IO) {
            runCatching {
                val updatesDir = File(app.cacheDir, "updates").apply { mkdirs() }
                // Remove older cached APKs so cache stays lean
                updatesDir.listFiles()?.forEach { it.delete() }
                val safeName = release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val target = File(updatesDir, safeName.ifBlank { "cmf-update.apk" })

                val c = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "CMF-Companion-Android/${BuildConfig.VERSION_NAME}")
                }
                try {
                    if (c.responseCode !in 200..299) throw IOException("Download failed (HTTP ${c.responseCode})")
                    val total = c.contentLengthLong.takeIf { it > 0L } ?: release.sizeBytes.coerceAtLeast(1L)
                    var readTotal = 0L
                    val buf = ByteArray(32 * 1024)
                    c.inputStream.use { input ->
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                readTotal += n
                                val frac = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                _state.value = AppUpdateState.Downloading(
                                    release = release,
                                    progress = frac,
                                    downloadedMb = readTotal / (1024f * 1024f),
                                    totalMb = total / (1024f * 1024f)
                                )
                            }
                        }
                    }
                    if (!target.exists() || target.length() < 10_000L) {
                        throw IOException("Downloaded APK appears incomplete.")
                    }
                    target
                } finally {
                    c.disconnect()
                }
            }
        }
        downloaded.onSuccess { file ->
            _state.value = AppUpdateState.ReadyToInstall(release, file)
            triggerInstall(file)
        }.onFailure { err ->
            _state.value = AppUpdateState.Failed(err.message ?: "Download failed.", release)
        }
    }

    fun canRequestPackageInstalls(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || app.packageManager.canRequestPackageInstalls()

    fun openUnknownSourcesSettings(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${app.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun triggerInstall(apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        if (!canRequestPackageInstalls()) {
            app.startActivity(openUnknownSourcesSettings())
            return false
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        app.startActivity(intent)
        return true
    }

    fun currentVersionLabel(): String =
        if (BuildConfig.CI_BUILD_NUMBER > 0) "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.CI_BUILD_NUMBER})"
        else "v${BuildConfig.VERSION_NAME}"

    private suspend fun fetchLatestRelease(): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val apiUrl = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest"
            val c = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "CMF-Companion-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (c.responseCode !in 200..299) throw IOException("GitHub API HTTP ${c.responseCode}")
                val o = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                val assets = o.optJSONArray("assets") ?: throw IOException("Release has no assets.")
                var apkObj: JSONObject? = null
                for (i in 0 until assets.length()) {
                    val item = assets.optJSONObject(i) ?: continue
                    if (item.optString("name").endsWith(".apk", ignoreCase = true)) {
                        apkObj = item
                        break
                    }
                }
                val asset = apkObj ?: throw IOException("Latest release has no APK attachment.")
                AppReleaseInfo(
                    tagName = o.optString("tag_name").ifBlank { throw IOException("Missing tag_name") },
                    title = o.optString("name").ifBlank { o.optString("tag_name") },
                    notes = o.optString("body").ifBlank { "Bug fixes and improvements." },
                    publishedAt = o.optString("published_at"),
                    apkName = asset.optString("name"),
                    downloadUrl = asset.optString("browser_download_url"),
                    sizeBytes = asset.optLong("size", 0L),
                    htmlUrl = o.optString("html_url")
                )
            } finally {
                c.disconnect()
            }
        }
    }

    companion object {
        private const val KEY_SKIPPED_TAG = "skipped_tag"

        @Volatile private var instance: AppUpdateManager? = null
        fun getInstance(context: Context): AppUpdateManager =
            instance ?: synchronized(this) { instance ?: AppUpdateManager(context).also { instance = it } }
    }
}
