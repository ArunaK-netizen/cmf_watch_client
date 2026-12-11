package com.cmfwatch.companion.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.RemoteViews
import com.cmfwatch.companion.MainActivity
import com.cmfwatch.companion.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val EXTRA_WIDGET_TARGET = "cmf_widget_target"

object CmfWidgetTargets {
    const val TODAY = "today"
    const val DEVICE = "device"
    const val HEART_RATE = "vital:HEART_RATE"
    const val SLEEP = "sleep"
    const val SPO2 = "vital:SPO2"
    const val WORKOUTS = "workouts"
}

abstract class BaseCmfWidgetProvider : AppWidgetProvider() {

    protected abstract val deepLinkTarget: String
    protected abstract val requestCode: Int
    internal abstract val defaultWidthDp: Int
    internal abstract val defaultHeightDp: Int

    internal abstract fun renderBitmap(
        context: Context,
        data: WidgetSnapshotData,
        widthDp: Int,
        heightDp: Int
    ): Bitmap

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAsync(context, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        updateAsync(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    private fun updateAsync(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val pendingResult = goAsync()
        CmfWidgetsUpdater.scope.launch {
            try {
                val localizedCtx = com.cmfwatch.companion.storage.AppLocaleManager.wrap(context)
                val data = WidgetDataLoader.load(localizedCtx)
                widgetIds.forEach { id ->
                    val options = manager.getAppWidgetOptions(id)
                    val (wDp, hDp) = WidgetDataLoader.extractSizeDp(options, defaultWidthDp, defaultHeightDp)
                    val bmp = renderBitmap(localizedCtx, data, wDp, hDp)
                    val views = buildRemoteViews(localizedCtx, bmp)
                    manager.updateAppWidget(id, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal fun buildRemoteViews(context: Context, bitmap: Bitmap): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.cmf_widget_host)
        views.setImageViewBitmap(R.id.widget_image, bitmap)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_WIDGET_TARGET, deepLinkTarget)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        views.setOnClickPendingIntent(R.id.widget_root, pi)
        return views
    }
}

class StepsWidgetProvider : BaseCmfWidgetProvider() {
    override val deepLinkTarget = CmfWidgetTargets.TODAY
    override val requestCode = 9001
    override val defaultWidthDp = 156
    override val defaultHeightDp = 156

    override fun renderBitmap(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap =
        NothingWidgetRenderer.renderSteps(context, data, widthDp, heightDp)
}

class WatchBatteryWidgetProvider : BaseCmfWidgetProvider() {
    override val deepLinkTarget = CmfWidgetTargets.DEVICE
    override val requestCode = 9002
    override val defaultWidthDp = 156
    override val defaultHeightDp = 156

    override fun renderBitmap(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap =
        NothingWidgetRenderer.renderWatchBattery(context, data, widthDp, heightDp)
}

class HeartRateWidgetProvider : BaseCmfWidgetProvider() {
    override val deepLinkTarget = CmfWidgetTargets.HEART_RATE
    override val requestCode = 9003
    override val defaultWidthDp = 156
    override val defaultHeightDp = 156

    override fun renderBitmap(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap {
        val mode = WidgetFormatter.resolveSizeMode(widthDp, heightDp, supportsWide = true)
        return NothingWidgetRenderer.renderHeartRate(context, data, mode, widthDp, heightDp)
    }
}

class SleepWidgetProvider : BaseCmfWidgetProvider() {
    override val deepLinkTarget = CmfWidgetTargets.SLEEP
    override val requestCode = 9004
    override val defaultWidthDp = 156
    override val defaultHeightDp = 156

    override fun renderBitmap(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap {
        val mode = WidgetFormatter.resolveSizeMode(widthDp, heightDp, supportsWide = true)
        return NothingWidgetRenderer.renderSleep(context, data, mode, widthDp, heightDp)
    }
}

class Spo2WidgetProvider : BaseCmfWidgetProvider() {
    override val deepLinkTarget = CmfWidgetTargets.SPO2
    override val requestCode = 9005
    override val defaultWidthDp = 156
    override val defaultHeightDp = 156

    override fun renderBitmap(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap {
        val mode = WidgetFormatter.resolveSizeMode(widthDp, heightDp, supportsCompact = true)
        return NothingWidgetRenderer.renderSpo2(context, data, mode, widthDp, heightDp)
    }
}

class WorkoutWidgetProvider : BaseCmfWidgetProvider() {
    override val deepLinkTarget = CmfWidgetTargets.WORKOUTS
    override val requestCode = 9006
    override val defaultWidthDp = 156
    override val defaultHeightDp = 156

    override fun renderBitmap(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap {
        val mode = WidgetFormatter.resolveSizeMode(widthDp, heightDp, supportsCompact = true)
        return NothingWidgetRenderer.renderWorkout(context, data, mode, widthDp, heightDp)
    }
}

object CmfWidgetsUpdater {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var debounceJob: Job? = null

    private val providers = listOf(
        StepsWidgetProvider::class.java,
        WatchBatteryWidgetProvider::class.java,
        HeartRateWidgetProvider::class.java,
        SleepWidgetProvider::class.java,
        Spo2WidgetProvider::class.java,
        WorkoutWidgetProvider::class.java
    )

    @Synchronized
    fun scheduleRefresh(context: Context, delayMs: Long = 350L) {
        val appCtx = context.applicationContext
        debounceJob?.cancel()
        debounceJob = scope.launch {
            if (delayMs > 0) delay(delayMs)
            refreshNow(appCtx)
        }
    }

    fun refreshNow(context: Context) {
        val appCtx = com.cmfwatch.companion.storage.AppLocaleManager.wrap(context.applicationContext)
        val manager = AppWidgetManager.getInstance(appCtx) ?: return
        val activeIdsByProvider = providers.mapNotNull { clazz ->
            val ids = manager.getAppWidgetIds(ComponentName(appCtx, clazz))
            if (ids.isNotEmpty()) clazz to ids else null
        }
        if (activeIdsByProvider.isEmpty()) return

        val data = WidgetDataLoader.load(appCtx)
        activeIdsByProvider.forEach { (clazz, ids) ->
            val provider = clazz.getDeclaredConstructor().newInstance()
            ids.forEach { id ->
                val options = manager.getAppWidgetOptions(id)
                val (wDp, hDp) = WidgetDataLoader.extractSizeDp(options, provider.defaultWidthDp, provider.defaultHeightDp)
                val bmp = provider.renderBitmap(appCtx, data, wDp, hDp)
                val views = provider.buildRemoteViews(appCtx, bmp)
                manager.updateAppWidget(id, views)
            }
        }
    }
}
