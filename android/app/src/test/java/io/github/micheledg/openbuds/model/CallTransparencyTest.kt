// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md, acceptance criteria 1–3 and 6.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.protocol.ListeningMode.Normal
import io.github.micheledg.openbuds.protocol.ListeningMode.NoiseCanceling
import io.github.micheledg.openbuds.protocol.ListeningMode.Transparency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallTransparencyTest {
    private val machine = CallTransparency(startMs = 3_000, endMs = 3_000)

    @Test
    fun switchesToTransparencyAfterTheDebounceAndRestoresAfterTheCall() {
        machine.onModeReported(NoiseCanceling)
        assertNull(machine.onCallAudio(inCall = true, now = 0))
        assertNull(machine.tick(2_999))
        assertEquals(Transparency, machine.tick(3_000)?.mode)
        machine.onModeReported(Transparency)

        assertNull(machine.onCallAudio(inCall = false, now = 60_000))
        assertNull(machine.tick(62_000))
        assertEquals(NoiseCanceling, machine.tick(63_000)?.mode)
        assertEquals(CallTransparency.Phase.Idle, machine.phase)
    }

    @Test
    fun aShortBlipDoesNothing() {
        machine.onModeReported(Normal)
        assertNull(machine.onCallAudio(inCall = true, now = 0))
        assertNull(machine.onCallAudio(inCall = false, now = 1_500))
        assertNull(machine.tick(10_000))
        assertEquals(CallTransparency.Phase.Idle, machine.phase)
    }

    @Test
    fun aBriefDropDuringTheCallKeepsTransparency() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 0)
        assertEquals(Transparency, machine.tick(3_000)?.mode)
        machine.onModeReported(Transparency)
        assertNull(machine.onCallAudio(false, 10_000))
        assertNull(machine.onCallAudio(true, 11_000))
        assertNull(machine.tick(20_000))
        assertEquals(true, machine.phase is CallTransparency.Phase.InCall)
    }

    @Test
    fun aUserChangeDuringTheCallIsKept() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 0)
        assertEquals(Transparency, machine.tick(3_000)?.mode)
        machine.onModeReported(Transparency)
        machine.onModeReported(Normal) // long press on a bud
        machine.onCallAudio(false, 30_000)
        assertNull(machine.tick(40_000))
        assertEquals(CallTransparency.Phase.Idle, machine.phase)
    }

    @Test
    fun aStaleReportBeforeTheSwitchIsNotAUserChange() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 0)
        assertEquals(Transparency, machine.tick(3_000)?.mode)
        machine.onModeReported(NoiseCanceling) // poll answered before the push
        machine.onModeReported(Transparency)
        machine.onCallAudio(false, 30_000)
        assertEquals(NoiseCanceling, machine.tick(33_000)?.mode)
    }

    @Test
    fun alreadyInTransparencyRestoresNothing() {
        machine.onModeReported(Transparency)
        machine.onCallAudio(true, 0)
        assertNull(machine.tick(3_000))
        machine.onCallAudio(false, 30_000)
        assertNull(machine.tick(33_000))
    }

    @Test
    fun aUserChangeAfterTheCallEndedButBeforeTheRestoreIsKept() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 0)
        machine.tick(3_000)
        machine.onModeReported(Transparency)
        machine.onCallAudio(false, 30_000)
        machine.onModeReported(Normal)
        assertNull(machine.tick(33_000))
    }

    @Test
    fun pausesPlayingMediaAndResumesOnlyWhatItPaused() {
        machine.onModeReported(Transparency)
        machine.onCallAudio(true, 0, mediaPlaying = true, pauseMedia = true)
        assertEquals(CallTransparency.Action(pauseMedia = true), machine.tick(3_000, mediaPlaying = true, pauseMedia = true))
        machine.onCallAudio(false, 30_000)
        assertEquals(CallTransparency.Action(resumeMedia = true), machine.tick(33_000))
    }

    @Test
    fun switchesAndPausesTogether() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 0)
        assertEquals(
            CallTransparency.Action(mode = Transparency, pauseMedia = true),
            machine.tick(3_000, mediaPlaying = true, pauseMedia = true),
        )
        machine.onModeReported(Transparency)
        machine.onModeReported(Normal) // the user picks off during the recording
        machine.onCallAudio(false, 30_000)
        // The mode stays the user's; the media we paused still resumes.
        assertEquals(CallTransparency.Action(resumeMedia = true), machine.tick(33_000))
    }

    @Test
    fun nothingPlayingOrSettingOffPausesNothing() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 0)
        assertEquals(CallTransparency.Action(mode = Transparency), machine.tick(3_000, mediaPlaying = false, pauseMedia = true))
        machine.onModeReported(Transparency)
        machine.onCallAudio(false, 30_000)
        assertEquals(CallTransparency.Action(mode = NoiseCanceling), machine.tick(33_000))

        val other = CallTransparency(3_000, 3_000)
        other.onModeReported(NoiseCanceling)
        other.onCallAudio(true, 0)
        assertEquals(CallTransparency.Action(mode = Transparency), other.tick(3_000, mediaPlaying = true, pauseMedia = false))
    }

    @Test
    fun resetForgetsTheCall() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 0)
        machine.reset()
        assertNull(machine.tick(5_000))
        assertNull(machine.nextDeadline)
    }

    @Test
    fun deadlinesFollowTheDebounce() {
        machine.onModeReported(NoiseCanceling)
        machine.onCallAudio(true, 1_000)
        assertEquals(4_000L, machine.nextDeadline)
    }

    @Test
    fun defaultsSwitchAfterThreeSecondsAndRestoreAfterFive() {
        val defaults = CallTransparency()
        defaults.onModeReported(NoiseCanceling)
        defaults.onCallAudio(inCall = true, now = 0)
        assertEquals(Transparency, defaults.tick(3_000)?.mode)
        defaults.onModeReported(Transparency)
        defaults.onCallAudio(inCall = false, now = 10_000)
        assertNull(defaults.tick(14_999))
        assertEquals(NoiseCanceling, defaults.tick(15_000)?.mode)
    }
}
