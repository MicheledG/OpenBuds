// SPDX-License-Identifier: GPL-3.0-or-later
// Transparency during calls: switch to transparency when a call starts or the
// microphone opens, pausing media that plays, and put the previous mode back
// (and resume the media we paused) when it ends, unless the user changed the
// mode meanwhile. See adr/0009-transparency-during-calls.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.protocol.ListeningMode

/**
 * A pure state machine. The controller feeds it whether a call or a recording
 * is active (AudioManager MODE_IN_CALL / MODE_IN_COMMUNICATION, or an app
 * recording), the mode the buds report, and clock ticks; it answers with the
 * mode to write and whether to pause or resume media.
 *
 * Both edges are debounced by [debounceMs]: a call must hold for that long
 * before the switch, and must be over for that long before the restore, so
 * short audio-mode blips (a notification sound, a VoIP app probing the mic)
 * do not flip the buds.
 */
class CallTransparency(private val debounceMs: Long = DEFAULT_DEBOUNCE_MS) {
    /** What the controller does now. */
    data class Action(val mode: ListeningMode? = null, val pauseMedia: Boolean = false, val resumeMedia: Boolean = false)

    sealed interface Phase {
        data object Idle : Phase

        data class CallStarting(val since: Long) : Phase

        /**
         * In a call. [restore] is the mode to put back afterwards (null when the
         * buds were already in transparency); [confirmed] turns true once the buds
         * report transparency, so a stale report from before the switch is not
         * taken for a user change. [pausedMedia]: we paused playback and resume it afterwards.
         */
        data class InCall(
            val restore: ListeningMode?,
            val confirmed: Boolean,
            val userChanged: Boolean,
            val pausedMedia: Boolean = false,
        ) : Phase

        data class CallEnding(val since: Long, val call: InCall) : Phase
    }

    var phase: Phase = Phase.Idle
        private set

    /** The mode the buds last reported. */
    var reportedMode: ListeningMode? = null
        private set

    /** When the controller should call [tick] next, or null when nothing is pending. */
    val nextDeadline: Long?
        get() = when (val p = phase) {
            is Phase.CallStarting -> p.since + debounceMs
            is Phase.CallEnding -> p.since + debounceMs
            else -> null
        }

    /**
     * A call or recording started or ended. [mediaPlaying] says whether media
     * plays now (and may be paused); [pauseMedia] is the user's setting.
     */
    fun onCallAudio(inCall: Boolean, now: Long, mediaPlaying: Boolean = false, pauseMedia: Boolean = false): Action? {
        phase = when (val p = phase) {
            Phase.Idle -> if (inCall) Phase.CallStarting(now) else p
            is Phase.CallStarting -> if (inCall) p else Phase.Idle
            is Phase.InCall -> if (inCall) p else Phase.CallEnding(now, p)
            is Phase.CallEnding -> if (inCall) p.call else p
        }
        return tick(now, mediaPlaying, pauseMedia)
    }

    /** The buds reported their listening mode. Never writes. */
    fun onModeReported(mode: ListeningMode) {
        reportedMode = mode
        phase = when (val p = phase) {
            is Phase.InCall -> p.reported(mode)
            is Phase.CallEnding -> p.copy(call = p.call.reported(mode))
            else -> p
        }
    }

    /** Time passed. Returns what to do now, if anything. */
    fun tick(now: Long, mediaPlaying: Boolean = false, pauseMedia: Boolean = false): Action? {
        when (val p = phase) {
            is Phase.CallStarting -> if (now - p.since >= debounceMs) {
                val current = reportedMode
                val pause = pauseMedia && mediaPlaying
                val switch = current != null && current != ListeningMode.Transparency
                // Nothing to switch (already transparency, or mode unknown): nothing to restore either.
                phase = Phase.InCall(
                    restore = if (switch) current else null,
                    confirmed = !switch && current != null,
                    userChanged = false,
                    pausedMedia = pause,
                )
                return Action(mode = if (switch) ListeningMode.Transparency else null, pauseMedia = pause).orNull()
            }
            is Phase.CallEnding -> if (now - p.since >= debounceMs) {
                phase = Phase.Idle
                val call = p.call
                val restore = call.restore?.takeIf { !call.userChanged && reportedMode == ListeningMode.Transparency }
                return Action(mode = restore, resumeMedia = call.pausedMedia).orNull()
            }
            else -> Unit
        }
        return null
    }

    private fun Action.orNull(): Action? = takeIf { it != Action() }

    /** The earbuds disconnected: forget the call. */
    fun reset() {
        phase = Phase.Idle
        reportedMode = null
    }

    private fun Phase.InCall.reported(mode: ListeningMode): Phase.InCall = when {
        mode == ListeningMode.Transparency -> copy(confirmed = true)
        // Before the buds confirm our switch, a different mode is the state from before it.
        !confirmed -> this
        else -> copy(userChanged = true)
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 3_000L
    }
}
