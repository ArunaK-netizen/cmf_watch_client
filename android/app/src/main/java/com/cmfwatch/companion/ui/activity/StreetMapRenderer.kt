package com.cmfwatch.companion.ui.activity

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

internal data class StreetMapViewport(
    val zoom: Int,
    val worldPx: Double,
    val originPxX: Double,
    val originPxY: Double,
    val widthPx: Int,
    val heightPx: Int,
    val minTileX: Int,
    val maxTileX: Int,
    val minTileY: Int,
    val maxTileY: Int
) {
    fun project(lat: Double, lon: Double): Pair<Float, Float> {
        val wx = StreetMapRenderer.mercatorWorldX(lon) * worldPx
        val wy = StreetMapRenderer.mercatorWorldY(lat) * worldPx
        return (wx - originPxX).toFloat() to (wy - originPxY).toFloat()
    }
}

data class StreetMapRenderResult(
    val bitmap: Bitmap,
    val hasStreetTiles: Boolean,
    val zoom: Int
)

/**
 * Renders Web Mercator (EPSG:3857) street map tiles beneath a GPS workout track.
 * Tiles are cached on disk (`cacheDir/street_tiles`) so repeated views and PDF exports work smoothly
 * without requiring Google Maps API keys or Play Services.
 */
object StreetMapRenderer {

    private const val TILE_SIZE = 256
    private const val MIN_ZOOM = 11
    private const val MAX_ZOOM = 18
    private const val MAX_TILE_AGE_MS = 14L * 24L * 3600L * 1000L
    private const val USER_AGENT = "CMFWatchCompanion/1.1 (Android; gps-track-viewer)"

    private val memoryTiles = ConcurrentHashMap<String, Bitmap>()

    fun mercatorWorldX(lon: Double): Double =
        ((lon + 180.0) / 360.0).coerceIn(0.0, 0.999999)

    fun mercatorWorldY(lat: Double): Double {
        val sinLat = sin(Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878)))
        return (0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)).coerceIn(0.0, 0.999999)
    }

    internal fun computeViewport(
        points: List<WorkoutGpsPoint>,
        widthPx: Int,
        heightPx: Int,
        zoomDelta: Int = 0,
        topReserveFraction: Double = 0.0,
        bottomReserveFraction: Double = 0.0
    ): StreetMapViewport {
        val safeW = widthPx.coerceAtLeast(128)
        val safeH = heightPx.coerceAtLeast(128)
        val topPad = (safeH * topReserveFraction.coerceIn(0.0, 0.4))
        val bottomPad = (safeH * bottomReserveFraction.coerceIn(0.0, 0.6))
        val clearH = (safeH - topPad - bottomPad).coerceAtLeast(safeH * 0.25)

        val wxs = points.map { mercatorWorldX(it.longitude) }
        val wys = points.map { mercatorWorldY(it.latitude) }
        val minWX = wxs.min()
        val maxWX = wxs.max()
        val minWY = wys.min()
        val maxWY = wys.max()
        val spanWX = (maxWX - minWX).coerceAtLeast(1e-7)
        val spanWY = (maxWY - minWY).coerceAtLeast(1e-7)

        var bestZoom = MIN_ZOOM
        for (z in MAX_ZOOM downTo MIN_ZOOM) {
            val worldPx = TILE_SIZE * 2.0.pow(z)
            if (spanWX * worldPx <= safeW * 0.72 && spanWY * worldPx <= clearH * 0.72) {
                bestZoom = z
                break
            }
        }
        val zoom = (bestZoom + zoomDelta).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val worldPx = TILE_SIZE * 2.0.pow(zoom)
        val centerPxX = ((minWX + maxWX) * 0.5) * worldPx
        val centerPxY = ((minWY + maxWY) * 0.5) * worldPx
        val targetCenterYInCanvas = topPad + clearH * 0.5
        val originPxX = centerPxX - safeW * 0.5
        val originPxY = centerPxY - targetCenterYInCanvas
        val numTiles = 1 shl zoom

        val minTileX = floor(originPxX / TILE_SIZE).toInt().coerceIn(0, numTiles - 1)
        val maxTileX = floor((originPxX + safeW) / TILE_SIZE).toInt().coerceIn(0, numTiles - 1)
        val minTileY = floor(originPxY / TILE_SIZE).toInt().coerceIn(0, numTiles - 1)
        val maxTileY = floor((originPxY + safeH) / TILE_SIZE).toInt().coerceIn(0, numTiles - 1)

        return StreetMapViewport(
            zoom = zoom,
            worldPx = worldPx,
            originPxX = originPxX,
            originPxY = originPxY,
            widthPx = safeW,
            heightPx = safeH,
            minTileX = minTileX,
            maxTileX = maxTileX,
            minTileY = minTileY,
            maxTileY = maxTileY
        )
    }

    fun renderStreetMapBitmap(
        context: Context,
        points: List<WorkoutGpsPoint>,
        widthPx: Int,
        heightPx: Int,
        zoomDelta: Int = 0,
        topReserveFraction: Double = 0.0,
        bottomReserveFraction: Double = 0.0,
        showAttribution: Boolean = true
    ): StreetMapRenderResult {
        val vp = computeViewport(points, widthPx, heightPx, zoomDelta, topReserveFraction, bottomReserveFraction)
        val bitmap = Bitmap.createBitmap(vp.widthPx, vp.heightPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.drawColor(0xFFEEF1F5.toInt())

        var loadedTiles = 0
        val srcRect = Rect()
        val dstRect = RectF()
        val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)

        val tileCountEstimate = (vp.maxTileX - vp.minTileX + 1) * (vp.maxTileY - vp.minTileY + 1)
        if (tileCountEstimate <= 36) {
            for (ty in vp.minTileY..vp.maxTileY) {
                for (tx in vp.minTileX..vp.maxTileX) {
                    val tile = fetchOrLoadTile(context, vp.zoom, tx, ty)
                    if (tile != null) {
                        loadedTiles++
                        val left = (tx * TILE_SIZE - vp.originPxX).toFloat()
                        val top = (ty * TILE_SIZE - vp.originPxY).toFloat()
                        srcRect.set(0, 0, tile.width, tile.height)
                        dstRect.set(left, top, left + TILE_SIZE, top + TILE_SIZE)
                        c.drawBitmap(tile, srcRect, dstRect, tilePaint)
                    }
                }
            }
        }

        if (loadedTiles == 0) {
            drawOfflineStreetGridFallback(c, vp.widthPx.toFloat(), vp.heightPx.toFloat())
        }

        drawRouteOverlay(c, points, vp)
        if (showAttribution) {
            drawOsmAttribution(c, vp.widthPx.toFloat(), vp.heightPx.toFloat(), loadedTiles > 0)
        }
        return StreetMapRenderResult(bitmap = bitmap, hasStreetTiles = loadedTiles > 0, zoom = vp.zoom)
    }

    private fun drawOfflineStreetGridFallback(c: Canvas, w: Float, h: Float) {
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFDCE2EA.toInt()
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
        }
        val step = 48f
        var x = step
        while (x < w) {
            c.drawLine(x, 0f, x, h, gridPaint)
            x += step
        }
        var y = step
        while (y < h) {
            c.drawLine(0f, y, w, y, gridPaint)
            y += step
        }
    }

    private fun drawRouteOverlay(c: Canvas, points: List<WorkoutGpsPoint>, vp: StreetMapViewport) {
        if (points.size < 2) return
        val path = Path()
        var firstX = 0f
        var firstY = 0f
        var lastX = 0f
        var lastY = 0f
        points.forEachIndexed { idx, pt ->
            val (px, py) = vp.project(pt.latitude, pt.longitude)
            if (idx == 0) {
                firstX = px
                firstY = py
                path.moveTo(px, py)
            } else {
                path.lineTo(px, py)
            }
            if (idx == points.lastIndex) {
                lastX = px
                lastY = py
            }
        }
        val scaleFactor = (vp.widthPx / 500f).coerceIn(0.8f, 2.2f)
        val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6FFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6.5f * scaleFactor
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5722.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3.8f * scaleFactor
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        c.drawPath(path, casingPaint)
        c.drawPath(path, routePaint)

        val pinOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        val startFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E7D32.toInt() }
        val endFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD93025.toInt() }
        val rOuter = 6.5f * scaleFactor
        val rInner = 4.5f * scaleFactor
        c.drawCircle(firstX, firstY, rOuter, pinOuter)
        c.drawCircle(firstX, firstY, rInner, startFill)
        c.drawCircle(lastX, lastY, rOuter, pinOuter)
        c.drawCircle(lastX, lastY, rInner, endFill)
    }

    private fun drawOsmAttribution(c: Canvas, w: Float, h: Float, hasTiles: Boolean) {
        val label = if (hasTiles) "© OpenStreetMap" else "Offline route"
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1F242B.toInt()
            textSize = (w * 0.022f).coerceIn(13f, 22f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tw = txtPaint.measureText(label)
        val padH = 10f
        val padV = 6f
        val rect = RectF(w - tw - padH * 2f - 10f, h - txtPaint.textSize - padV * 2f - 8f, w - 10f, h - 8f)
        c.drawRoundRect(rect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt() })
        c.drawText(label, rect.left + padH, rect.bottom - padV - 2f, txtPaint)
    }

    private fun fetchOrLoadTile(context: Context, z: Int, x: Int, y: Int): Bitmap? {
        val key = "${z}_${x}_$y"
        memoryTiles[key]?.let { return it }

        val dir = File(context.cacheDir, "street_tiles").apply { mkdirs() }
        val cacheFile = File(dir, "$key.png")
        if (cacheFile.isFile && cacheFile.length() > 100L &&
            System.currentTimeMillis() - cacheFile.lastModified() < MAX_TILE_AGE_MS
        ) {
            BitmapFactory.decodeFile(cacheFile.absolutePath)?.let { bmp ->
                memoryTiles.putIfAbsent(key, bmp)
                return bmp
            }
        }

        val urls = listOf(
            "https://tile.openstreetmap.org/$z/$x/$y.png",
            "https://a.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png"
        )
        for (u in urls) {
            val bytes = downloadBytes(u) ?: continue
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
            runCatching { cacheFile.writeBytes(bytes) }
            memoryTiles.putIfAbsent(key, bmp)
            return bmp
        }
        return null
    }

    private fun downloadBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 6000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "image/png,image/*")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.use { it.readBytes() }.takeIf { it.size > 100 }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
