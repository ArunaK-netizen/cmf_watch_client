package com.cmfwatch.companion.ui.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SportCategory
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.storage.SavedWorkout
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Generates standards-compliant GPX 1.1 (with Garmin HR TrackPointExtension) and
 * Garmin TCX v2 workout files and shares them via [FileProvider].
 */
object WorkoutFileExporter {

    private const val MAX_HR_MATCH_GAP_SEC = 20L
    private val ISO_UTC: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT
    private val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)

    fun shareGpx(context: Context, workout: SavedWorkout, summary: DashboardSummary) {
        val gps = WorkoutAnalytics.gpsForWorkout(workout, summary.gpsPointsAll)
        if (gps.size < 2) {
            Toast.makeText(context, context.getString(R.string.export_gpx_no_gps), Toast.LENGTH_SHORT).show()
            return
        }
        val hr = WorkoutAnalytics.samplesForWorkout(workout, summary.hrSamplesAll)
        val xml = buildGpxXml(workout, gps, hr)
        shareXmlFile(
            context = context,
            fileName = buildFileName(workout, "gpx"),
            mimeType = "application/gpx+xml",
            xmlContent = xml,
            subject = "${workout.type} · GPX"
        )
    }

    fun shareTcx(context: Context, workout: SavedWorkout, summary: DashboardSummary) {
        val gps = WorkoutAnalytics.gpsForWorkout(workout, summary.gpsPointsAll)
        val hr = WorkoutAnalytics.samplesForWorkout(workout, summary.hrSamplesAll)
        val xml = buildTcxXml(workout, gps, hr)
        shareXmlFile(
            context = context,
            fileName = buildFileName(workout, "tcx"),
            mimeType = "application/vnd.garmin.tcx+xml",
            xmlContent = xml,
            subject = "${workout.type} · TCX"
        )
    }

    fun buildGpxXml(
        workout: SavedWorkout,
        gpsTrack: List<WorkoutGpsPoint>,
        hrSamples: List<HeartRateSample>
    ): String {
        val title = xmlEscape(workout.type.ifBlank { "Workout" })
        val gpxType = xmlEscape(mapGpxSportType(workout))
        val sortedGps = gpsTrack.sortedBy { it.timestamp }
        val sortedHr = hrSamples.filter { it.bpm in 30..230 }.sortedBy { it.timestamp }

        val sb = StringBuilder(2048)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"CMF Watch Client\" ")
        sb.append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        sb.append("xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\" ")
        sb.append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        sb.append("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")
        sb.append("  <metadata>\n")
        sb.append("    <name>").append(title).append("</name>\n")
        sb.append("    <time>").append(ISO_UTC.format(workout.startTime)).append("</time>\n")
        sb.append("  </metadata>\n")
        sb.append("  <trk>\n")
        sb.append("    <name>").append(title).append("</name>\n")
        sb.append("    <type>").append(gpxType).append("</type>\n")
        sb.append("    <trkseg>\n")

        for (pt in sortedGps) {
            val lat = String.format(Locale.US, "%.6f", pt.latitude)
            val lon = String.format(Locale.US, "%.6f", pt.longitude)
            sb.append("      <trkpt lat=\"").append(lat).append("\" lon=\"").append(lon).append("\">\n")
            sb.append("        <time>").append(ISO_UTC.format(pt.timestamp)).append("</time>\n")
            val bpm = nearestHr(pt.timestamp, sortedHr)
            if (bpm != null) {
                sb.append("        <extensions>\n")
                sb.append("          <gpxtpx:TrackPointExtension>\n")
                sb.append("            <gpxtpx:hr>").append(bpm).append("</gpxtpx:hr>\n")
                sb.append("          </gpxtpx:TrackPointExtension>\n")
                sb.append("        </extensions>\n")
            }
            sb.append("      </trkpt>\n")
        }

        sb.append("    </trkseg>\n")
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun buildTcxXml(
        workout: SavedWorkout,
        gpsTrack: List<WorkoutGpsPoint>,
        hrSamples: List<HeartRateSample>
    ): String {
        val sport = resolveSport(workout)
        val tcxSport = when {
            sport.category == SportCategory.CYCLING -> "Biking"
            sport == CmfSport.OUTDOOR_RUN || sport == CmfSport.INDOOR_RUN ||
                sport == CmfSport.TREADMILL || sport == CmfSport.CROSS_COUNTRY_RUNNING -> "Running"
            else -> "Other"
        }
        val tracksDistance = if (sport != CmfSport.UNKNOWN) sport.tracksDistance else workout.distanceKm >= 0.05f
        val durSec = if (workout.durationSeconds > 0) workout.durationSeconds else workout.durationMinutes.coerceAtLeast(0) * 60
        val distanceMeters = if (tracksDistance) (workout.distanceKm.coerceAtLeast(0f) * 1000.0) else 0.0
        val startIso = ISO_UTC.format(workout.startTime)

        val sortedGps = gpsTrack.sortedBy { it.timestamp }
        val sortedHr = hrSamples.filter { it.bpm in 30..230 }.sortedBy { it.timestamp }
        val avgHr = workout.avgHr.takeIf { it > 0 } ?: sortedHr.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.toInt()
        val maxHr = workout.maxHr.takeIf { it > 0 } ?: sortedHr.maxOfOrNull { it.bpm }

        val sb = StringBuilder(2048)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<TrainingCenterDatabase ")
        sb.append("xmlns=\"http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2\" ")
        sb.append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        sb.append("xsi:schemaLocation=\"http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2 http://www.garmin.com/xmlschemas/TrainingCenterDatabasev2.xsd\">\n")
        sb.append("  <Activities>\n")
        sb.append("    <Activity Sport=\"").append(tcxSport).append("\">\n")
        sb.append("      <Id>").append(startIso).append("</Id>\n")
        sb.append("      <Lap StartTime=\"").append(startIso).append("\">\n")
        sb.append("        <TotalTimeSeconds>").append(durSec).append("</TotalTimeSeconds>\n")
        sb.append("        <DistanceMeters>").append(String.format(Locale.US, "%.1f", distanceMeters)).append("</DistanceMeters>\n")
        sb.append("        <Calories>").append(workout.caloriesKcal.coerceAtLeast(0)).append("</Calories>\n")
        if (avgHr != null) {
            sb.append("        <AverageHeartRateBpm><Value>").append(avgHr).append("</Value></AverageHeartRateBpm>\n")
        }
        if (maxHr != null) {
            sb.append("        <MaximumHeartRateBpm><Value>").append(maxHr).append("</Value></MaximumHeartRateBpm>\n")
        }
        sb.append("        <Intensity>Active</Intensity>\n")
        sb.append("        <TriggerMethod>Manual</TriggerMethod>\n")

        if (sortedGps.isNotEmpty() || sortedHr.isNotEmpty()) {
            sb.append("        <Track>\n")
            if (sortedGps.isNotEmpty()) {
                var cumulativeMeters = 0.0
                for (i in sortedGps.indices) {
                    val pt = sortedGps[i]
                    if (i > 0) {
                        cumulativeMeters += haversineMeters(sortedGps[i - 1], pt)
                    }
                    sb.append("          <Trackpoint>\n")
                    sb.append("            <Time>").append(ISO_UTC.format(pt.timestamp)).append("</Time>\n")
                    sb.append("            <Position>\n")
                    sb.append("              <LatitudeDegrees>").append(String.format(Locale.US, "%.6f", pt.latitude)).append("</LatitudeDegrees>\n")
                    sb.append("              <LongitudeDegrees>").append(String.format(Locale.US, "%.6f", pt.longitude)).append("</LongitudeDegrees>\n")
                    sb.append("            </Position>\n")
                    sb.append("            <DistanceMeters>").append(String.format(Locale.US, "%.1f", cumulativeMeters)).append("</DistanceMeters>\n")
                    val bpm = nearestHr(pt.timestamp, sortedHr)
                    if (bpm != null) {
                        sb.append("            <HeartRateBpm><Value>").append(bpm).append("</Value></HeartRateBpm>\n")
                    }
                    sb.append("          </Trackpoint>\n")
                }
            } else {
                for (sample in sortedHr) {
                    sb.append("          <Trackpoint>\n")
                    sb.append("            <Time>").append(ISO_UTC.format(sample.timestamp)).append("</Time>\n")
                    sb.append("            <HeartRateBpm><Value>").append(sample.bpm).append("</Value></HeartRateBpm>\n")
                    sb.append("          </Trackpoint>\n")
                }
            }
            sb.append("        </Track>\n")
        }

        sb.append("      </Lap>\n")
        sb.append("      <Notes>").append(xmlEscape(workout.type.ifBlank { "Workout" })).append("</Notes>\n")
        sb.append("    </Activity>\n")
        sb.append("  </Activities>\n")
        sb.append("</TrainingCenterDatabase>\n")
        return sb.toString()
    }

    private fun shareXmlFile(
        context: Context,
        fileName: String,
        mimeType: String,
        xmlContent: String,
        subject: String
    ) {
        runCatching {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(xmlContent, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                clipData = ClipData.newRawUri(subject, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, subject).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, context.getString(R.string.export_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildFileName(workout: SavedWorkout, ext: String): String {
        val slug = workout.type
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "workout" }
        val stamp = workout.startTime.atZone(ZoneOffset.UTC).format(FILE_STAMP)
        return "cmf-$slug-$stamp.$ext"
    }

    private fun resolveSport(w: SavedWorkout): CmfSport =
        if (w.sportCode >= 0) CmfSport.fromId(w.sportCode) else CmfSport.fromName(w.type)

    private fun mapGpxSportType(w: SavedWorkout): String {
        val sport = resolveSport(w)
        return when {
            sport == CmfSport.OUTDOOR_RUN || sport == CmfSport.CROSS_COUNTRY_RUNNING -> "running"
            sport == CmfSport.OUTDOOR_WALK -> "walking"
            sport.category == SportCategory.CYCLING -> "cycling"
            sport == CmfSport.HIKING || sport == CmfSport.MOUNTAIN_HIKE -> "hiking"
            else -> w.type.ifBlank { "workout" }
        }
    }

    private fun nearestHr(target: Instant, sortedHr: List<HeartRateSample>): Int? {
        if (sortedHr.isEmpty()) return null
        val targetSec = target.epochSecond
        var lo = 0
        var hi = sortedHr.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sortedHr[mid].timestamp.epochSecond < targetSec) lo = mid + 1 else hi = mid
        }
        var best: HeartRateSample? = sortedHr[lo]
        var bestDiff = abs(best!!.timestamp.epochSecond - targetSec)
        if (lo > 0) {
            val prev = sortedHr[lo - 1]
            val prevDiff = abs(prev.timestamp.epochSecond - targetSec)
            if (prevDiff < bestDiff) {
                best = prev
                bestDiff = prevDiff
            }
        }
        return if (bestDiff <= MAX_HR_MATCH_GAP_SEC) best?.bpm else null
    }

    private fun haversineMeters(a: WorkoutGpsPoint, b: WorkoutGpsPoint): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val sinLat = kotlin.math.sin(dLat / 2.0)
        val sinLon = kotlin.math.sin(dLon / 2.0)
        val h = sinLat * sinLat + kotlin.math.cos(Math.toRadians(a.latitude)) *
            kotlin.math.cos(Math.toRadians(b.latitude)) * sinLon * sinLon
        return r * 2.0 * kotlin.math.atan2(kotlin.math.sqrt(h), kotlin.math.sqrt(1.0 - h))
    }

    private fun xmlEscape(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
