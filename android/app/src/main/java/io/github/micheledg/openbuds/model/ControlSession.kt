// SPDX-License-Identifier: GPL-3.0-or-later
// Who holds the earbuds' control channel, when this app takes it and when it
// lets it go. The earbuds serve one control channel at a time and never tell
// the holder that someone else wants it, so two rules make the controls follow
// the device in use:
//
//  - hold it only while someone uses it here (a screen is open, an action a
//    moment ago, a short job such as reading the state after a pause);
//  - while someone wants it here and another device has it, ask again quietly
//    until that device lets go. Nothing is asked when nobody wants it.
//
// The macOS app has the same type. The state matrix is in
// docs/design/control-handover.md; see adr/0025-controls-follow-the-device-in-use.md.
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

    /** The user asked for the controls ("Take control here", a tile tap) and has not got them yet. */
    var userClaim = false
        private set
    private var claimedFrom = Control.Released

    /** The open under way is a quiet repeat, which the screen does not announce. */
    private var quiet = false

    /** The user gave the controls to another device: only a use here takes them back. */
    var handedOff = false
        private set

    private var uiOpen = false

    /** The channel stays until then. */
    private var holdUntil = 0L

    /** How long to hold once an open under way succeeds. */
    private var holdAfterOpen = LINGER_MS

    /** The channel is asked for again until then, with no screen open. */
    private var claimUntil = 0L

    /** Opens that failed or never answered since the last answer or new use. */
    private var failures = 0
    private var retryAt = 0L

    // Uses that take the channel.

    /**
     * A screen opened. [takesBack]: a new visit to the app, which is a use that ends a hand-off;
     * a look at the shade or a screen turning is not.
     */
    fun uiOpened(takesBack: Boolean = true): Effect? {
        if (!uiOpen) failures = 0
        uiOpen = true
        if (takesBack) handedOff = false
        return claim(byUser = false)
    }

    /** The user acted: a control, the tile, a notification button, "Take control here". */
    fun userAction(now: Long): Effect? {
        handedOff = false
        failures = 0
        want(now, LINGER_MS, USER_WINDOW_MS)
        return claim(byUser = true)
    }

    /** The earbuds' audio link came up here: read the state once, after the other device if need be. */
    fun linkUp(now: Long): Effect? = need(now, LINGER_MS, LINK_WINDOW_MS)

    /** A call starts or ends: the mode changes in a few seconds. */
    fun callEdge(now: Long): Effect? = need(now, CALL_HOLD_MS, CALL_WINDOW_MS)

    /** Playback stopped here: a bud may have left the ear, on its way to the case. */
    fun playbackStopped(now: Long): Effect? = need(now, PAUSE_HOLD_MS, PAUSE_WINDOW_MS)

    /** A short job without the user: takes the channel, holds it [holdMs], asks for up to [windowMs]. */
    private fun need(now: Long, holdMs: Long, windowMs: Long): Effect? {
        if (handedOff) return null
        if (!wantsClaim(now)) failures = 0
        want(now, holdMs, windowMs)
        return claim(byUser = false)
    }

    /** Keeps a channel held here for [ms] more, for a job that turned out longer. */
    fun hold(now: Long, ms: Long) {
        if (control == Control.Held) holdUntil = maxOf(holdUntil, now + ms)
    }

    /**
     * "Give controls to <device>": lets the channel go now. The earbuds cannot hand it over and
     * the apps cannot reach each other, so the other device takes it when OpenBuds is used there.
     */
    fun handOff(): Effect? {
        handedOff = true
        val open = control == Control.Held || control == Control.Claiming
        letGo()
        return if (open) Effect.Close else null
    }

    // What keeps it.

    fun uiClosed(now: Long) {
        if (!uiOpen) return
        uiOpen = false
        // What the user asked for on this visit ends with it, unless it is still being tried.
        if (control == Control.Elsewhere && now >= claimUntil) userClaim = false
        holdUntil = maxOf(holdUntil, now + LINGER_MS)
    }

    // Outcomes.

    /**
     * The open succeeded. An open still under way when the user gave the controls away lands
     * here too: it lets go at once, so "given away" and "held here" never show together.
     */
    fun opened(now: Long): Effect? {
        if (handedOff) {
            control = Control.Released
            return Effect.Close
        }
        control = Control.Held
        holdUntil = maxOf(holdUntil, now + holdAfterOpen)
        holdAfterOpen = LINGER_MS
        claimUntil = 0
        return null
    }

    /** The earbuds answered on the channel: it works. */
    fun answered() {
        failures = 0
        userClaim = false
    }

    /** The open failed while the audio link is up: another device holds it. */
    fun refused(now: Long) = goneElsewhere(now)

    /** The channel closed or stopped answering while held. */
    fun lost(now: Long) = goneElsewhere(now)

    private fun goneElsewhere(now: Long) {
        control = Control.Elsewhere
        failures++
        retryAt = now + retryDelay(failures)
    }

    /** The audio link went down: everything starts over. */
    fun linkDown() {
        letGo()
        handedOff = false
    }

    /** The open cannot work here (no permission, no host, no control service): nothing is asked again. */
    fun notStarted() = letGo()

    /** Lets everything go without a hand-off: the host went away, the computer sleeps. */
    fun letGo() {
        control = Control.Released
        claimedFrom = Control.Released
        userClaim = false
        quiet = false
        holdUntil = 0
        holdAfterOpen = LINGER_MS
        claimUntil = 0
        failures = 0
    }

    // Time.

    /** Lets the channel go once nothing here uses it, or asks for it again while someone wants it. */
    fun tick(now: Long): Effect? = when (control) {
        Control.Held -> if (wants(now)) null else {
            letGo()
            Effect.Close
        }
        Control.Elsewhere -> when {
            !wantsClaim(now) -> {
                userClaim = false
                holdAfterOpen = LINGER_MS
                null
            }
            now >= retryAt -> claim(byUser = userClaim, repeat = true)
            else -> null
        }
        Control.Released, Control.Claiming -> null
    }

    /** When to call [tick] next, or null when nothing changes by itself. */
    fun nextTick(now: Long): Long? = when (control) {
        Control.Held -> when {
            handedOff -> now
            uiOpen -> null
            else -> maxOf(now, holdUntil)
        }
        Control.Elsewhere -> when {
            !wantsClaim(now) -> null
            uiOpen -> maxOf(now, retryAt)
            else -> maxOf(now, minOf(retryAt, claimUntil))
        }
        Control.Released, Control.Claiming -> null
    }

    /** Someone uses the channel here now. */
    fun wants(now: Long): Boolean = !handedOff && (uiOpen || now < holdUntil)

    /** Someone wants the channel here while it is not here. */
    fun wantsClaim(now: Long): Boolean = !handedOff && (uiOpen || now < claimUntil)

    /** An open is under way or will be tried again by itself. */
    fun isWaiting(now: Long): Boolean = control == Control.Claiming || (control == Control.Elsewhere && wantsClaim(now))

    // What the screen shows.

    /** "Connected · controls on …": refused, or an open from that state still running. */
    val showsElsewhere: Boolean
        get() = control == Control.Elsewhere || (control == Control.Claiming && claimedFrom == Control.Elsewhere)

    /** The user's "Take control here" is running; the quiet repeats after it do not show. */
    val takingControl: Boolean get() = control == Control.Claiming && userClaim && !quiet

    /** The user asked and the earbuds refused: say how the controls move. Steady through the repeats. */
    val refusedAfterUserAsked: Boolean get() = showsElsewhere && userClaim && !takingControl

    /** Refused for longer than another device keeps the controls after its last use: maybe a stuck link. */
    val looksStuck: Boolean get() = showsElsewhere && failures >= STUCK_FAILURES

    private fun want(now: Long, holdMs: Long, windowMs: Long) {
        if (control == Control.Held) {
            holdUntil = maxOf(holdUntil, now + holdMs)
        } else {
            holdAfterOpen = maxOf(holdAfterOpen, holdMs)
            claimUntil = maxOf(claimUntil, now + windowMs)
        }
    }

    private fun claim(byUser: Boolean, repeat: Boolean = false): Effect? {
        if (control == Control.Claiming && byUser) {
            // The user joins an open already under way.
            userClaim = true
            quiet = false
        }
        if (control == Control.Held || control == Control.Claiming || handedOff) return null
        claimedFrom = control
        userClaim = byUser || (userClaim && control == Control.Elsewhere)
        quiet = repeat || !byUser
        control = Control.Claiming
        return Effect.Open
    }

    companion object {
        /** How long the channel stays after the last use here. Opening it again takes about a second. */
        const val LINGER_MS = 5_000L

        /** How long an action waits for another device to let go: its linger, a retry and some margin. */
        const val USER_WINDOW_MS = 12_000L

        /** The earbuds connect to both devices at once: the second reads them after the first. */
        const val LINK_WINDOW_MS = 25_000L

        /** A call's mode change comes after a debounce of 3 to 5 seconds. */
        const val CALL_HOLD_MS = 12_000L
        const val CALL_WINDOW_MS = 20_000L

        /** After a pause: long enough to see whether a bud left the ear. */
        const val PAUSE_HOLD_MS = 10_000L
        const val PAUSE_WINDOW_MS = 4_000L

        /** A bud did leave the ear: how long it may take to reach the case. */
        const val REMOVED_BUD_HOLD_MS = 45_000L

        private const val STUCK_FAILURES = 8

        /** 1, 2, 3, then every 4 seconds; every 8 once a minute of asking has not helped. */
        fun retryDelay(failures: Int): Long = when {
            failures > 16 -> 8_000L
            else -> minOf(failures, 4) * 1_000L
        }
    }
}
