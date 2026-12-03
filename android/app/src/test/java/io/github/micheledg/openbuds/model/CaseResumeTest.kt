// SPDX-License-Identifier: GPL-3.0-or-later
// docs/design/resume-from-case.md: the resume rules, as in the macOS CaseResumeTests.
package io.github.micheledg.openbuds.model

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
        machine.playback(false, 11_000)
        assertTrue(machine.isArmed)
        assertTrue(machine.presence(DevicePresence.RightOnly, 40_000))
        assertFalse(machine.isArmed)
        assertFalse(machine.presence(DevicePresence.RightOnly, 41_000))
    }

    @Test
    fun armsWhenThePauseIsSeenBeforeTheSignal() {
        val machine = playingWithBothOut()
        machine.playback(false, 10_000)
        machine.budSignal(12_000)
        assertTrue(machine.presence(DevicePresence.LeftOnly, 20_000))
    }

    @Test
    fun aPauseFarFromABudSignalIsTheUsers() {
        val machine = playingWithBothOut()
        machine.budSignal(10_000)
        machine.playback(false, 14_000)
        assertFalse(machine.isArmed)
        assertFalse(machine.presence(DevicePresence.RightOnly, 20_000))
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
    fun needsBothBudsOutWhenPaused() {
        val machine = CaseResume()
        machine.presence(DevicePresence.LeftOnly, 0)
        machine.playback(true, 0)
        machine.budSignal(10_000)
        machine.playback(false, 10_000)
        assertFalse(machine.isArmed)
    }

    @Test
    fun stoppingWithoutHavingPlayedDoesNotArm() {
        val machine = CaseResume()
        machine.presence(DevicePresence.Both, 0)
        machine.budSignal(10_000)
        machine.playback(false, 10_000)
        assertFalse(machine.isArmed)
    }
}
