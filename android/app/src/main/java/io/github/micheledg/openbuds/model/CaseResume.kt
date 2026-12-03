// SPDX-License-Identifier: GPL-3.0-or-later
// Resume playback when the bud taken out of the ear goes into the case while
// the other bud stays out, as AirPods do. The earbuds' firmware pauses when a
// bud leaves the ear but resumes only when it goes back in the ear. Signals
// and their confidence: docs/design/resume-from-case.md. Same rules as the
// macOS CaseResume.
package io.github.micheledg.openbuds.model

import kotlin.math.abs

/**
 * A pure state machine fed by the controller. It arms when playback stops
 * within [pauseWindowMs] of a bud signal (the `01 bc` in/out-of-ear push or the
 * `01 02` case push) while both buds are out of the case, and answers "resume"
 * once when, within [resumeWindowMs], one bud goes into the case and the other
 * stays out. Playback starting again (the user, or another source) disarms it.
 */
class CaseResume(
    private val pauseWindowMs: Long = 3_000,
    private val resumeWindowMs: Long = 120_000,
) {
    private var presence: DevicePresence = DevicePresence.Disconnected
    private var playing: Boolean? = null
    private var lastSignal: Long? = null
    private var lastStop: Long? = null

    /** When playback was paused by a bud leaving the ear, or null. */
    var armedAt: Long? = null
        private set

    val isArmed: Boolean get() = armedAt != null

    /** A `01 bc` (ear) or `01 02` (case) push from the earbuds. */
    fun budSignal(now: Long) {
        lastSignal = now
        val stop = lastStop
        if (playing == false && stop != null && abs(now - stop) <= pauseWindowMs) arm(stop)
    }

    /** Whether media plays, as the controller observes it. */
    fun playback(isPlaying: Boolean, now: Long) {
        val was = playing
        playing = isPlaying
        if (isPlaying) {
            // The user resumed, or something else plays: never resume on top of it.
            armedAt = null
            lastStop = null
            return
        }
        if (was != true) return
        lastStop = now
        val signal = lastSignal
        if (signal != null && abs(now - signal) <= pauseWindowMs) arm(now)
    }

    /** The earbuds' presence changed. True means: resume playback now (once). */
    fun presence(next: DevicePresence, now: Long): Boolean {
        val previous = presence
        presence = next
        val armed = armedAt ?: return false
        if (now - armed > resumeWindowMs) {
            armedAt = null
            return false
        }
        return when {
            previous == DevicePresence.Both && (next == DevicePresence.LeftOnly || next == DevicePresence.RightOnly) -> {
                armedAt = null
                true
            }
            next == DevicePresence.Both || next == DevicePresence.LeftOnly || next == DevicePresence.RightOnly -> false
            next == DevicePresence.Connecting -> false
            else -> {
                // Both buds in the case, or the link dropped.
                armedAt = null
                false
            }
        }
    }

    /** Forget everything, for example when the link drops. */
    fun reset() {
        armedAt = null
        lastStop = null
        lastSignal = null
        playing = null
    }

    private fun arm(time: Long) {
        if (presence == DevicePresence.Both) armedAt = time
    }
}
