// SPDX-License-Identifier: GPL-3.0-or-later
// Resume playback when the bud taken out of the ear goes into the case while
// the other bud stays out, as AirPods do. The earbuds' firmware pauses when a
// bud leaves the ear but resumes only when it goes back in the ear. Signals,
// their confidence and the field check: docs/design/resume-from-case.md.
// Same rules as the macOS CaseResume; see
// adr/0011-resume-playback-when-a-bud-goes-into-the-case.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.ListeningMode
import java.util.Locale

/**
 * A pure state machine fed by the controller; every step is reported through
 * [onNote] so a failed attempt can be read back from logcat.
 *
 * Arming: a bud signal (`01 bc` ear push or `01 02` case push) while both buds
 * are out of the case and media plays (or played up to [recentPlayMs] ago), or
 * a playback stop within [pairWindowMs] of a bud signal. The pause counts as
 * seen when playback stops after the signal, however late, as long as it is
 * before the bud reaches the case. Resume: within [resumeWindowMs] of arming,
 * both buds out becomes exactly one bud out, the pause was seen and nothing
 * plays. Playback starting again after the pause, both buds in the case, the
 * link dropping or the window passing disarm it.
 */
class CaseResume(
    private val recentPlayMs: Long = 2_000,
    private val pairWindowMs: Long = 10_000,
    private val resumeWindowMs: Long = 120_000,
) {
    var onNote: ((String) -> Unit)? = null

    var presence: DevicePresence = DevicePresence.Disconnected
        private set
    var playing: Boolean? = null
        private set
    private var lastPlayingAt: Long? = null
    private var lastStopAt: Long? = null
    private var lastSignalAt: Long? = null

    /** When the resume was armed, or null. */
    var armedAt: Long? = null
        private set

    /** Whether playback was seen to stop since arming. */
    var pauseSeen = false
        private set

    val isArmed: Boolean get() = armedAt != null

    /** A `01 bc` (ear) or `01 02` (case) push from the earbuds; [detail] names it in the log. */
    fun budSignal(now: Long, detail: String = "") {
        lastSignalAt = now
        val label = if (detail.isEmpty()) "bud signal" else "bud signal $detail"
        val armed = armedAt
        if (armed != null) {
            note("$label; armed ${seconds(now - armed)} ago")
            return
        }
        if (presence != DevicePresence.Both) {
            note("$label; not armed: presence is $presence, both buds must be out")
            return
        }
        val stop = lastStopAt
        val recent = lastPlayingAt?.let { now - it <= recentPlayMs } == true
        when {
            playing == true || recent -> arm(now, playing == false, "$label while media played")
            stop != null && now - stop <= pairWindowMs -> arm(now, true, "$label ${seconds(now - stop)} after playback stopped")
            else -> note("$label; not armed: no media playing (${playing?.let { if (it) "playing" else "stopped" } ?: "unknown"})")
        }
    }

    /** Whether media plays, as the controller observes it. */
    fun playback(isPlaying: Boolean, now: Long) {
        val was = playing
        playing = isPlaying
        if (isPlaying) lastPlayingAt = now
        if (was == isPlaying) return
        if (!isPlaying) lastStopAt = now
        val armed = armedAt
        if (armed != null) {
            if (!isPlaying && !pauseSeen) {
                pauseSeen = true
                note("pause seen ${seconds(now - armed)} after arming")
            } else if (isPlaying && pauseSeen) {
                disarm("playback started again (the user, or another source)")
            }
            return
        }
        val signal = lastSignalAt
        if (!isPlaying && was == true && presence == DevicePresence.Both && signal != null && now - signal <= pairWindowMs) {
            arm(now, true, "playback stopped ${seconds(now - signal)} after a bud signal")
        } else {
            note(if (isPlaying) "media playing" else "media stopped")
        }
    }

    /** The earbuds' presence changed. True means: resume playback now (once). */
    fun presence(next: DevicePresence, now: Long): Boolean {
        val previous = presence
        presence = next
        if (previous == next) return false
        val armed = armedAt
        if (armed == null) {
            note("presence $previous → $next; not armed")
            return false
        }
        val elapsed = now - armed
        if (elapsed > resumeWindowMs) {
            disarm("presence $previous → $next after ${elapsed / 1000} s, more than ${resumeWindowMs / 1000} s")
            return false
        }
        val oneOut = next == DevicePresence.LeftOnly || next == DevicePresence.RightOnly
        return when {
            previous == DevicePresence.Both && oneOut -> {
                val worn = if (next == DevicePresence.LeftOnly) "left" else "right"
                when {
                    !pauseSeen -> {
                        disarm("a bud went into the case ($worn still out) but no pause was seen: playback kept going")
                        false
                    }
                    playing == true -> {
                        disarm("a bud went into the case ($worn still out) but media is playing again")
                        false
                    }
                    else -> {
                        armedAt = null
                        pauseSeen = false
                        note("a bud went into the case ${elapsed / 1000} s after arming, $worn still out: resume")
                        true
                    }
                }
            }
            next == DevicePresence.Both || oneOut || next == DevicePresence.Connecting -> {
                note("presence $previous → $next; still armed")
                false
            }
            else -> {
                disarm("presence $previous → $next")
                false
            }
        }
    }

    /** Forget the playback history, for example when the link drops. */
    fun reset(reason: String) {
        if (armedAt != null) disarm(reason)
        lastPlayingAt = null
        lastStopAt = null
        lastSignalAt = null
        playing = null
    }

    private fun arm(time: Long, pauseSeen: Boolean, reason: String) {
        armedAt = time
        this.pauseSeen = pauseSeen
        note("armed: $reason" + if (pauseSeen) ", pause seen" else ", waiting for the pause")
    }

    private fun disarm(reason: String) {
        armedAt = null
        pauseSeen = false
        note("disarmed: $reason")
    }

    private fun note(line: String) {
        onNote?.invoke(line)
    }

    private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.1f s", ms / 1000.0)
}

/**
 * Whether a bud left the ear between two states read around a pause, when its push was missed
 * because the control channel was not open: one bud is in the case now, or the listening mode went
 * to Normal, which the earbuds do by themselves when a bud is taken out.
 */
fun budLeftEar(before: BudsState, after: BudsState): Boolean {
    if (DevicePresence.of(before.left, before.right) != DevicePresence.Both) return false
    return when (DevicePresence.of(after.left, after.right)) {
        DevicePresence.LeftOnly, DevicePresence.RightOnly -> true
        DevicePresence.Both -> after.listeningMode == ListeningMode.Normal &&
            before.listeningMode.let { it != null && it != ListeningMode.Normal }
        else -> false
    }
}
