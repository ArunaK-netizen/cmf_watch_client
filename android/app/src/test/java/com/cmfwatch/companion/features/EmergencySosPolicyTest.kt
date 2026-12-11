package com.cmfwatch.companion.features

import com.cmfwatch.companion.domain.algorithms.HeartAnomalyEvent
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyKind
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyReport
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class EmergencySosPolicyTest {

    private val now: Instant = Instant.parse("2026-12-11T10:00:00Z")
    private val sampleContacts = listOf(EmergencyContact(id = "1", name = "Mom", phone = "+15550101"))

    private fun reportWith(vararg events: HeartAnomalyEvent) = HeartAnomalyReport(
        status = if (events.isEmpty()) HeartAnomalyStatus.NORMAL else HeartAnomalyStatus.ATTENTION,
        baselineBpm = 64,
        quietChecksCount = 12,
        effectiveHighBpm = 105,
        effectiveLowBpm = 42,
        recentEvents = events.toList(),
        summaryLine = ""
    )

    @Test
    fun triggersOnlyWhenEnabledWithSevereRecentEvent() {
        val severe = HeartAnomalyEvent(now.minusSeconds(300L), 138, HeartAnomalyKind.HIGH_AT_REST, "Spike")
        val cfg = EmergencySosConfig(enabled = true, highThresholdBpm = 130, contacts = sampleContacts)

        val hit = EmergencySosPolicy.findTriggerableEvent(reportWith(severe), cfg, now)
        assertNotNull(hit)
        assertEquals(138, hit!!.bpm)
    }

    @Test
    fun ignoresStaleEventsOlderThanThirtyMinutesAndModerateSpikes() {
        val stale = HeartAnomalyEvent(now.minusSeconds(3600L), 148, HeartAnomalyKind.HIGH_AT_REST, "Old")
        val mild = HeartAnomalyEvent(now.minusSeconds(120L), 115, HeartAnomalyKind.HIGH_AT_REST, "Mild")
        val cfg = EmergencySosConfig(enabled = true, highThresholdBpm = 130, contacts = sampleContacts)

        assertNull(EmergencySosPolicy.findTriggerableEvent(reportWith(stale, mild), cfg, now))
    }

    @Test
    fun enforcesCooldownAndFormatsMessageWithLocation() {
        val severe = HeartAnomalyEvent(now.minusSeconds(120L), 34, HeartAnomalyKind.LOW_AT_REST, "Low")
        val cooled = EmergencySosConfig(
            enabled = true,
            lowThresholdBpm = 38,
            cooldownHours = 6,
            contacts = sampleContacts,
            lastTriggeredEpochMs = now.minusSeconds(1800L).toEpochMilli()
        )
        assertNull(EmergencySosPolicy.findTriggerableEvent(reportWith(severe), cooled, now))

        val msg = EmergencySosPolicy.buildSmsBody(
            cooled.copy(wearerName = "Arun"),
            severe,
            12.97160 to 77.59460
        )
        assertTrue(msg.contains("Arun"))
        assertTrue(msg.contains("34 bpm"))
        assertTrue(msg.contains("https://maps.google.com/?q=12.97160,77.59460"))

        val testMsg = EmergencySosPolicy.buildSmsBody(
            cooled.copy(wearerName = "Arun"),
            severe,
            null,
            isTest = true
        )
        assertTrue(testMsg.contains("TEST"))
        assertTrue(testMsg.contains("NOT A REAL EMERGENCY"))
        assertTrue(testMsg.contains("Arun"))
    }
}
