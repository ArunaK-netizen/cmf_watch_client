package com.cmfwatch.companion.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryAlertPolicyTest {

    @Test
    fun triggersLowBatteryOnceAndResetsAfterChargingOrRecovery() {
        val cfg = BatteryAlertConfig(lowAlertEnabled = true, lowThresholdPct = 20, fullChargeAlertEnabled = true)

        // Drops to 19% -> fires once
        val d1 = BatteryAlertPolicy.evaluate(19, isCharging = false, cfg, BatteryAlertLatchState())
        assertEquals(BatteryAlertTrigger.LOW_BATTERY, d1.trigger)
        assertTrue(d1.nextState.lowNotified)

        // Drops further to 15% -> latched, does not spam
        val d2 = BatteryAlertPolicy.evaluate(15, isCharging = false, cfg, d1.nextState)
        assertNull(d2.trigger)
        assertTrue(d2.nextState.lowNotified)

        // Plugged in to charge -> resets low latch
        val d3 = BatteryAlertPolicy.evaluate(16, isCharging = true, cfg, d2.nextState)
        assertNull(d3.trigger)
        assertFalse(d3.nextState.lowNotified)

        // Unplugged again at 18% -> fires again after recharge cycle was broken
        val d4 = BatteryAlertPolicy.evaluate(18, isCharging = false, cfg, d3.nextState)
        assertEquals(BatteryAlertTrigger.LOW_BATTERY, d4.trigger)
    }

    @Test
    fun triggersFullChargeOnceWhenPluggedAt100AndResetsAfterUnplugDrain() {
        val cfg = BatteryAlertConfig(lowAlertEnabled = true, lowThresholdPct = 20, fullChargeAlertEnabled = true)

        val d1 = BatteryAlertPolicy.evaluate(100, isCharging = true, cfg, BatteryAlertLatchState())
        assertEquals(BatteryAlertTrigger.FULL_CHARGE, d1.trigger)
        assertTrue(d1.nextState.fullNotified)

        // Repeated 100% charging reports do not re-trigger
        val d2 = BatteryAlertPolicy.evaluate(100, isCharging = true, cfg, d1.nextState)
        assertNull(d2.trigger)
        assertTrue(d2.nextState.fullNotified)

        // Unplugging while still at 99% keeps latch until battery drains below 98%
        val d3 = BatteryAlertPolicy.evaluate(99, isCharging = false, cfg, d2.nextState)
        assertNull(d3.trigger)
        assertTrue(d3.nextState.fullNotified)

        // Drains to 97% off charger -> latch clears
        val d4 = BatteryAlertPolicy.evaluate(97, isCharging = false, cfg, d3.nextState)
        assertNull(d4.trigger)
        assertFalse(d4.nextState.fullNotified)
    }
}
