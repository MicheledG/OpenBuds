// SPDX-License-Identifier: GPL-3.0-or-later
// Who holds the earbuds' control channel, and when this app takes it or lets
// it go. The earbuds serve one control channel at a time: while another
// device holds it, an open from here is refused. So the app holds the channel
// only while someone uses it here (the app screen is open, a user action a
// moment ago, a call, audio playing) and then lets it go, so the other device
// can take it. It takes the channel only on a trigger (the screen opens, a
// user action, the earbuds connect), once per trigger: never in a loop. The
// macOS app has the same type. The full state matrix is in
// docs/design/control-handover.md; see adr/0019-control-handover-between-devices.md.
package io.github.micheledg.openbuds.model

class ControlSession {
    enum class Control {
        /** Not held here; free as far as this app knows. */
        Released,

        /** An open is under way. */
        Claiming,

        /** The channel is open here. */
        Held,

        /** The earbuds refused it or it dropped: another device has it. */
        Elsewhere,
    }

    enum class Effect { Open, Close }

    var control = Control.Released
        private set

    /** The current or last open came from the user ("Take control here"). */
    var userClaim = false
        private set
    private var claimedFrom = Control.Released

    /** The user gave the controls to another device: nothing but a user action here takes them back. */
    var handedOff = false
        private set
    private var uiOpen = false
    private var inCall = false
    private var playing = false
    private var lingerUntil = 0L
    private var playbackUntil = 0L

    // Triggers that take the channel.

    /** The app screen opened. */
    fun uiOpened(now: Long): Effect? {
        uiOpen = true
        return claim(byUser = false)
    }

    /** The user acted: a control, the tile, a notification button, "Take control here". */
    fun userAction(now: Long): Effect? {
        handedOff = false
        touch(now)
        return claim(byUser = true)
    }

    /** The earbuds' audio link came up here. */
    fun linkUp(now: Long): Effect? {
        touch(now)
        return claim(byUser = false)
    }

    /**
     * "Give controls to <device>": lets the channel go now so the other device can take it on
     * its next use. The earbuds cannot hand it over and the apps cannot reach each other, so the
     * other device takes it when OpenBuds is opened or used there.
     */
    fun handOff(now: Long): Effect? {
        handedOff = true
        lingerUntil = 0
        playbackUntil = 0
        userClaim = false
        return when (control) {
            Control.Held, Control.Claiming -> {
                control = Control.Released
                Effect.Close
            }
            Control.Released, Control.Elsewhere -> null
        }
    }

    // What keeps it.

    fun uiClosed(now: Long) {
        if (!uiOpen) return
        uiOpen = false
        touch(now)
    }

    fun callChanged(active: Boolean, now: Long) {
        if (inCall && !active) touch(now)
        inCall = active
    }

    fun playbackChanged(nowPlaying: Boolean, now: Long) {
        if (playing && !nowPlaying) playbackUntil = maxOf(playbackUntil, now + PLAYBACK_LINGER_MS)
        playing = nowPlaying
    }

    // Outcomes.

    /**
     * The open succeeded. An open still under way when the user gave the controls away lands
     * here too: it lets go at once, so "given away" and "held here" never show together.
     */
    fun opened(): Effect? {
        if (handedOff) {
            control = Control.Released
            return Effect.Close
        }
        control = Control.Held
        return null
    }

    /** The open failed while the audio link is up: another device holds it. */
    fun refused() {
        control = Control.Elsewhere
    }

    /** The channel closed or stopped answering while held: no reopen. */
    fun lost() {
        control = Control.Elsewhere
        userClaim = false
    }

    /** The audio link went down: everything starts over. */
    fun linkDown() {
        control = Control.Released
        userClaim = false
        claimedFrom = Control.Released
        handedOff = false
        inCall = false
        playing = false
        lingerUntil = 0
        playbackUntil = 0
    }

    /** The open could not start (Android refused the hosting service): nothing is claimed; the next trigger tries again. */
    fun notStarted() {
        if (control == Control.Claiming) control = claimedFrom
        userClaim = false
    }

    /** Lets the channel go once nothing here uses it. */
    fun tick(now: Long): Effect? {
        if (control != Control.Held || wants(now)) return null
        control = Control.Released
        userClaim = false
        return Effect.Close
    }

    /** When to call [tick] next, or null while a steady reason holds or nothing is held. */
    fun nextTick(now: Long): Long? {
        if (control != Control.Held) return null
        if (handedOff) return now
        if (uiOpen || inCall || playing) return null
        return maxOf(now, lingerUntil, playbackUntil)
    }

    fun wants(now: Long): Boolean =
        !handedOff && (uiOpen || inCall || playing || now < lingerUntil || now < playbackUntil)

    // What the screen shows.

    /** "Connected · controls on …": refused, or an open from that state still running. */
    val showsElsewhere: Boolean
        get() = control == Control.Elsewhere || (control == Control.Claiming && claimedFrom == Control.Elsewhere)

    /** The user's "Take control here" is running. */
    val takingControl: Boolean get() = control == Control.Claiming && userClaim

    /** The user asked and the earbuds still refused: explain how control moves. */
    val refusedAfterUserAsked: Boolean get() = control == Control.Elsewhere && userClaim

    private fun touch(now: Long) {
        lingerUntil = maxOf(lingerUntil, now + LINGER_MS)
    }

    private fun claim(byUser: Boolean): Effect? {
        if (control == Control.Held || control == Control.Claiming) return null
        if (handedOff && !byUser) return null
        claimedFrom = control
        userClaim = byUser
        control = Control.Claiming
        return Effect.Open
    }

    companion object {
        /** How long the channel stays after the last use here. */
        const val LINGER_MS = 15_000L

        /** After audio stops here: long enough to put a removed bud in the case, which resumes playback. */
        const val PLAYBACK_LINGER_MS = 60_000L
    }
}
