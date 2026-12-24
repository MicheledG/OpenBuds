// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0009-android-pixel-style-experience.md: presence, tile cycle and status policy.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.ui.Samples
import io.github.micheledg.openbuds.protocol.Battery
import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.LinkStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateMappingTest {
    private fun connected(left: Int?, right: Int?, case: Int?, caseCharging: Boolean = false) = BudsSnapshot(
        status = LinkStatus.Connected,
        state = BudsState(
            left = left?.let { Battery(it, false) },
            right = right?.let { Battery(it, false) },
            case = case?.let { Battery(it, caseCharging) },
            listeningMode = ListeningMode.NoiseCanceling,
        ),
    )

    @Test
    fun presenceFollowsWhichBudsReportABattery() {
        assertEquals(DevicePresence.Both, DevicePresence.of(connected(80, 70, 60)))
        assertEquals(DevicePresence.LeftOnly, DevicePresence.of(connected(80, null, 60)))
        assertEquals(DevicePresence.RightOnly, DevicePresence.of(connected(null, 70, 60)))
        assertEquals(DevicePresence.InCase, DevicePresence.of(connected(null, null, 60)))
    }

    @Test
    fun presenceWithoutAChannel() {
        assertEquals(DevicePresence.Disconnected, DevicePresence.of(BudsSnapshot()))
        assertEquals(DevicePresence.Disconnected, DevicePresence.of(BudsSnapshot(status = LinkStatus.Failed)))
        assertEquals(DevicePresence.Connecting, DevicePresence.of(BudsSnapshot(status = LinkStatus.Connecting)))
        // Audio up, controls lost: never shown as connected, even with a last known state.
        assertEquals(DevicePresence.AudioOnly, DevicePresence.of(connected(80, 70, 60).copy(status = LinkStatus.AudioOnly)))
        assertEquals(false, DevicePresence.AudioOnly.isConnected)
        assertEquals(DevicePresence.Connecting, DevicePresence.of(BudsSnapshot(status = LinkStatus.Connected)))
        // A state kept from the last connection does not make it connected.
        assertEquals(DevicePresence.Disconnected, DevicePresence.of(connected(80, 70, 60).copy(status = LinkStatus.Disconnected)))
    }

    @Test
    fun aBudWithoutLevelIsInTheCaseOnlyWhileConnected() {
        assertTrue(BatteryReading.bud(null, DevicePresence.LeftOnly).inCase)
        assertFalse(BatteryReading.bud(null, DevicePresence.Disconnected).inCase)
        assertFalse(BatteryReading.bud(Battery(50, false), DevicePresence.Both).inCase)
    }

    @Test
    fun lowMeansTwentyPercentOrLessAndNotCharging() {
        assertTrue(BatteryReading(20, isCharging = false, inCase = false).isLow)
        assertFalse(BatteryReading(30, isCharging = false, inCase = false).isLow)
        assertFalse(BatteryReading(10, isCharging = true, inCase = false).isLow)
    }

    @Test
    fun tileCycles() {
        val cycle = TileBehaviour.CycleAll
        assertEquals(ListeningMode.Transparency, cycle.next(ListeningMode.NoiseCanceling))
        assertEquals(ListeningMode.Normal, cycle.next(ListeningMode.Transparency))
        assertEquals(ListeningMode.NoiseCanceling, cycle.next(ListeningMode.Normal))
        val toggle = TileBehaviour.ToggleNoiseCancelingTransparency
        assertEquals(ListeningMode.Transparency, toggle.next(ListeningMode.NoiseCanceling))
        assertEquals(ListeningMode.NoiseCanceling, toggle.next(ListeningMode.Transparency))
        assertEquals(ListeningMode.NoiseCanceling, toggle.next(ListeningMode.Normal))
    }

    @Test
    fun tileStaysWithinTheModelsModes() {
        val twoModes = listOf(ListeningMode.NoiseCanceling, ListeningMode.Normal)
        assertEquals(ListeningMode.Normal, TileBehaviour.CycleAll.next(ListeningMode.NoiseCanceling, twoModes))
        assertEquals(ListeningMode.NoiseCanceling, TileBehaviour.CycleAll.next(ListeningMode.Normal, twoModes))
        assertEquals(ListeningMode.Normal, TileBehaviour.ToggleNoiseCancelingTransparency.next(ListeningMode.NoiseCanceling, twoModes))
        assertEquals(ListeningMode.Transparency, TileBehaviour.CycleAll.next(ListeningMode.NoiseCanceling, emptyList()))
    }

    @Test
    fun defaultPolicyShowsOnlyWhileTheCaseCharges() {
        val policy = LiveUpdatePolicy.WhileCharging
        assertEquals(StatusPlan.None, StatusPolicy.plan(connected(80, 70, 60), policy, dismissed = false))
        assertEquals(StatusPlan.Charging(60), StatusPolicy.plan(connected(80, 70, 60, caseCharging = true), policy, dismissed = false))
        assertEquals(StatusPlan.None, StatusPolicy.plan(connected(80, 70, 100, caseCharging = true), policy, dismissed = false))
        assertEquals(StatusPlan.None, StatusPolicy.plan(connected(80, 70, 60, caseCharging = true), policy, dismissed = true))
    }

    @Test
    fun otherPolicies() {
        assertEquals(StatusPlan.None, StatusPolicy.plan(connected(80, 70, 60, true), LiveUpdatePolicy.Off, false))
        assertEquals(StatusPlan.Connected, StatusPolicy.plan(connected(80, 70, 60), LiveUpdatePolicy.WhileConnected, false))
        assertEquals(StatusPlan.Charging(60), StatusPolicy.plan(connected(80, 70, 60, true), LiveUpdatePolicy.WhileConnected, false))
        assertEquals(StatusPlan.None, StatusPolicy.plan(BudsSnapshot(), LiveUpdatePolicy.WhileConnected, false))
    }

    @Test
    fun lowBatteryAlertsOnceOnTheWayDown() {
        val alert = StatusPolicy.lowBatteryAlert(connected(30, 70, 60), connected(20, 70, 60))
        assertEquals(LowBatteryAlert(LowBatteryAlert.Which.Left, 20), alert)
        assertNull(StatusPolicy.lowBatteryAlert(connected(20, 70, 60), connected(20, 70, 60)))
        assertNull(StatusPolicy.lowBatteryAlert(connected(20, 70, 60), connected(30, 70, 60)))
        assertEquals(LowBatteryAlert.Which.Right, StatusPolicy.lowBatteryAlert(connected(80, 20, 60), connected(80, 10, 60))?.which)
        // A bud going into the case (level gone) is not low.
        assertNull(StatusPolicy.lowBatteryAlert(connected(30, 70, 60), connected(null, 70, 60)))
    }

    @Test
    fun stateIsReadAgainOnlyWhenStale() {
        val gate = RefreshGate(minIntervalMs = 30_000)
        assertTrue(gate.isStale(0))
        gate.requested(1_000)
        assertFalse(gate.isStale(20_000))
        assertTrue(gate.isStale(31_000))
        gate.reset()
        assertTrue(gate.isStale(2_000))
    }

    @Test
    fun `a low battery alert is over once nothing in use is low`() {
        assertTrue(StatusPolicy.lowBatteryOver(Samples.both))
        assertFalse(StatusPolicy.lowBatteryOver(Samples.leftOnlyLow))
        assertFalse(StatusPolicy.lowBatteryOver(Samples.disconnected))
    }
}
