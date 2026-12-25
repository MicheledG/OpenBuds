// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0011-resume-playback-when-a-bud-goes-into-the-case.md: the resume rules,
// the same cases as the macOS CaseResumeTests.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.protocol.Battery
import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.ListeningMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaseResumeTest {
    private fun playingWithBothOut() = CaseResume().apply {
        presence(DevicePresence.Both, 0)
        playback(true, 0)
    }

    @Test
    fun resumesOnceWhenTheRemovedBudGoesIntoTheCase() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000)
        assertTrue(machine.isArmed)
        machine.playback(false, 11_000)
        assertTrue(machine.pauseSeen)
        assertTrue(machine.presence(DevicePresence.RightOnly, 40_000))
        assertFalse(machine.isArmed)
        assertFalse(machine.presence(DevicePresence.RightOnly, 41_000))
    }

    @Test
    fun armsWhenThePauseIsSeenBeforeTheSignal() {
        val machine = playingWithBothOut()
        machine.playback(false, 10_000)
        machine.budSignal(12_000)
        assertTrue(machine.isArmed)
        assertTrue(machine.presence(DevicePresence.LeftOnly, 20_000))
    }

    @Test
    fun aLateStopStillCountsAsThePause() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000)
        machine.playback(false, 25_000)
        assertTrue(machine.presence(DevicePresence.RightOnly, 40_000))
    }

    @Test
    fun noResumeWhenPlaybackNeverStopped() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000)
        assertFalse(machine.presence(DevicePresence.RightOnly, 40_000))
        assertFalse(machine.isArmed)
    }

    @Test
    fun aPauseLongBeforeABudSignalIsTheUsers() {
        val machine = playingWithBothOut()
        machine.playback(false, 10_000)
        machine.budSignal(30_000)
        assertFalse(machine.isArmed)
        assertFalse(machine.presence(DevicePresence.RightOnly, 40_000))
    }

    @Test
    fun doesNotResumeAfterTwoMinutes() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000)
        machine.playback(false, 10_000)
        assertFalse(machine.presence(DevicePresence.RightOnly, 131_000))
    }

    @Test
    fun playbackInBetweenCancels() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000)
        machine.playback(false, 10_000)
        machine.playback(true, 20_000)
        assertFalse(machine.isArmed)
        machine.playback(false, 30_000)
        assertFalse(machine.presence(DevicePresence.RightOnly, 40_000))
    }

    @Test
    fun bothBudsInTheCaseCancels() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000)
        machine.playback(false, 10_000)
        assertFalse(machine.presence(DevicePresence.InCase, 20_000))
        assertFalse(machine.presence(DevicePresence.RightOnly, 25_000))
    }

    @Test
    fun needsBothBudsOutWhenTheBudLeavesTheEar() {
        val machine = CaseResume()
        machine.presence(DevicePresence.LeftOnly, 0)
        machine.playback(true, 0)
        machine.budSignal(10_000)
        machine.playback(false, 10_000)
        assertFalse(machine.isArmed)
    }

    @Test
    fun nothingPlayedNothingArmed() {
        val machine = CaseResume()
        machine.presence(DevicePresence.Both, 0)
        machine.budSignal(10_000)
        machine.playback(false, 10_000)
        assertFalse(machine.isArmed)
    }

    @Test
    fun aSecondSignalWhileArmedKeepsTheArming() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000, "01 bc")
        machine.playback(false, 11_000)
        machine.budSignal(30_000, "01 02")
        assertTrue(machine.presence(DevicePresence.LeftOnly, 31_000))
    }

    @Test
    fun everyStepIsNoted() {
        val lines = mutableListOf<String>()
        val machine = CaseResume().apply { onNote = { lines += it } }
        machine.presence(DevicePresence.Both, 0)
        machine.playback(true, 0)
        machine.budSignal(10_000, "01 bc")
        machine.playback(false, 11_000)
        machine.presence(DevicePresence.RightOnly, 20_000)
        assertTrue(lines.toString(), lines.any { it.startsWith("armed: bud signal 01 bc while media played") })
        assertTrue(lines.toString(), lines.any { it.startsWith("pause seen") })
        assertTrue(lines.toString(), lines.last().endsWith("right still out: resume"))
    }

    // The control channel was not open when the bud left the ear.

    private fun state(mode: ListeningMode?, left: Boolean = true, right: Boolean = true) = BudsState(
        left = Battery(80, false).takeIf { left },
        right = Battery(80, false).takeIf { right },
        listeningMode = mode,
    )

    @Test
    fun aStateReadAfterThePauseTellsWhetherABudLeftTheEar() {
        val before = state(ListeningMode.NoiseCanceling)
        assertTrue("the earbuds switch to Normal by themselves", budLeftEar(before, state(ListeningMode.Normal)))
        assertTrue("already in the case", budLeftEar(before, state(ListeningMode.Normal, left = false)))
        assertFalse("paused by hand", budLeftEar(before, state(ListeningMode.NoiseCanceling)))
        assertFalse(budLeftEar(before, state(ListeningMode.Normal, left = false, right = false)))
        assertFalse("cannot tell", budLeftEar(state(ListeningMode.Normal), state(ListeningMode.Normal)))
        assertFalse(budLeftEar(state(ListeningMode.NoiseCanceling, left = false), state(ListeningMode.Normal, left = false)))
    }
}
