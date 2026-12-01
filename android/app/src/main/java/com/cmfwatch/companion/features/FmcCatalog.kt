package com.cmfwatch.companion.features

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/** A community watch face published on FMC (fmc.tools). */
data class FmcFace(
    val id: String,
    val name: String,
    val description: String,
    val creator: String,
    val device: String,
    val downloads: Int,
    val likes: Int,
    val created: String,
    val previewUrl: String?,
    val binUrl: String?
)

/**
 * Client for FMC's public watch-face catalogue (https://fmc.tools, open source at
 * github.com/fmctools/fmc, served by PocketBase). Read-only: lists published faces made for the
 * Watch Pro 2, fetches previews and .bin files, and counts an install the same way the site does.
 */
class FmcCatalog private constructor(context: Context) {

    private val cacheFile = File(context.cacheDir, "fmc_catalog.json")
    private val lock = Mutex()
    private var faces: List<FmcFace>? = null
    private val images = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Cached list if there is one (instant), otherwise from the network. */
    suspend fun faces(refresh: Boolean = false): List<FmcFace> = lock.withLock {
        if (!refresh) faces?.let { return it }
        if (!refresh && cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < CACHE_MS) {
            runCatching { parseList(JSONArray(cacheFile.readText())) }.getOrNull()?.let { faces = it; return it }
        }
        val fresh = withContext(Dispatchers.IO) { fetchAll() }
        faces = fresh
        withContext(Dispatchers.IO) { runCatching { cacheFile.writeText(toJson(fresh).toString()) } }
        fresh
    }

    suspend fun image(url: String): ImageBitmap? {
        images.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = get(url)
                val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            }.getOrNull()?.also { images.put(url, it) }
        }
    }

    suspend fun download(face: FmcFace): ByteArray = withContext(Dispatchers.IO) {
        val url = face.binUrl ?: throw IOException("This face has no file")
        get(url, maxBytes = MAX_BIN)
    }

    /** Counts a successful install on the site, as FMC's own flasher does. Best effort. */
    suspend fun countInstall(face: FmcFace) = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$BASE/api/wf/${face.id}/bump-downloads").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", USER_AGENT)
            c.responseCode
            c.disconnect()
        }
    }

    // ------------------------------------------------------------------------------------

    private fun fetchAll(): List<FmcFace> {
        val all = mutableListOf<FmcFace>()
        var page = 1
        var totalPages = 1
        val filter = URLEncoder.encode("published = true", "UTF-8")
        while (page <= totalPages && page <= 50) {
            val url = "$BASE/api/collections/watchfaces/records?page=$page&perPage=200&sort=-created&expand=owner&filter=$filter"
            val json = JSONObject(String(get(url), Charsets.UTF_8))
            totalPages = json.optInt("totalPages", 1)
            all += parseList(json.optJSONArray("items") ?: JSONArray())
            page++
        }
        Log.i(TAG, "FMC catalogue: ${all.size} faces")
        // Untagged faces predate the field and were made for the Watch Pro 2 (FMC's default).
        return all.filter { it.device.isEmpty() || it.device == DEVICE }
    }

    private fun parseList(items: JSONArray): List<FmcFace> = (0 until items.length()).mapNotNull { i ->
        val o = items.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optString("id").ifEmpty { return@mapNotNull null }
        val collection = o.optString("collectionId").ifEmpty { "watchfaces" }
        fun file(field: String) = o.optString(field).takeIf { it.isNotEmpty() }?.let { "$BASE/api/files/$collection/$id/$it" }
        val owner = o.optJSONObject("expand")?.optJSONObject("owner")
        FmcFace(
            id = id,
            name = o.optString("name").ifBlank { "Untitled" },
            description = o.optString("description"),
            creator = owner?.optString("name")?.ifBlank { null } ?: owner?.optString("username")?.ifBlank { null } ?: o.optString("creator"),
            device = o.optString("device"),
            downloads = o.optInt("downloads") + o.optInt("flashes"),
            likes = o.optInt("likes_count"),
            created = o.optString("created"),
            previewUrl = o.optString("previewUrl").ifEmpty { null } ?: file("preview"),
            binUrl = o.optString("binUrl").ifEmpty { null } ?: file("bin")
        )
    }

    private fun toJson(list: List<FmcFace>) = JSONArray().apply {
        list.forEach { f ->
            put(
                JSONObject()
                    .put("id", f.id).put("name", f.name).put("description", f.description)
                    .put("creator", f.creator).put("device", f.device).put("downloads", f.downloads)
                    .put("likes_count", f.likes).put("created", f.created)
                    .put("previewUrl", f.previewUrl ?: "").put("binUrl", f.binUrl ?: "")
            )
        }
    }

    private fun get(url: String, maxBytes: Int = 4 * 1024 * 1024): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", USER_AGENT)
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw IOException("File too large")
                }
                return out.toByteArray()
            }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        private const val TAG = "FmcCatalog"
        const val BASE = "https://fmc.tools"
        const val DEVICE = "watch_pro_2"
        private const val MAX_BIN = 8 * 1024 * 1024
        private const val CACHE_MS = 6 * 60 * 60 * 1000L
        private const val USER_AGENT = "CMF-Companion-Android"

        fun pageUrl(face: FmcFace) = "$BASE/market/${face.id}"

        /** Reads already-loaded or cached FMC catalog entries indexed by `WatchfaceFile.dialId`. */
        fun cachedDialIndex(context: Context): Map<Int, FmcFace> {
            val catalog = getInstance(context)
            val list = catalog.faces ?: runCatching {
                val file = File(context.applicationContext.cacheDir, "fmc_catalog.json")
                if (!file.exists()) return emptyMap()
                catalog.parseList(JSONArray(file.readText()))
            }.getOrNull() ?: return emptyMap()
            return buildMap(list.size * 2) {
                list.forEach { face ->
                    put(com.cmfwatch.companion.ble.WatchfaceFile.dialId(face.id), face)
                    put(com.cmfwatch.companion.ble.WatchfaceFile.dialId(face.name), face)
                }
            }
        }

        @Volatile private var instance: FmcCatalog? = null
        fun getInstance(context: Context): FmcCatalog =
            instance ?: synchronized(this) { instance ?: FmcCatalog(context.applicationContext).also { instance = it } }
    }
}
