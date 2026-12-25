// SPDX-License-Identifier: GPL-3.0-or-later
// When the app takes the earbuds' one control channel and when it lets it go,
// including control moving between this phone and a Mac. The same cases as
// the macOS ControlSessionTests. See docs/design/control-handover.md and
// adr/0025-controls-follow-the-device-in-use.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.model.ControlSession.Control
import io.github.micheledg.openbuds.model.ControlSession.Effect
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The earbuds: one control channel, refused while another device holds it. */
private class Earbuds {
    var holder: String? = null
    fun open(by: String): Boolean {
        if (holder == null) holder = by
        return holder == by
    }
    fun close(by: String) {
        if (holder == by) holder = null
    }
}

/** One device running the app, applying the session's effects to the earbuds. */
private class Device(val name: String, val buds: Earbuds) {
    val session = ControlSession()
    var opens = 0

    fun apply(effect: Effect?, now: Long) {
        when (effect) {
            Effect.Open -> {
                opens++
                if (buds.open(name)) {
                    apply(session.opened(now), now)
                    session.answered()
                } else {
                    session.refused(now)
                }
            }
            Effect.Close -> buds.close(name)
            null -> Unit
        }
    }

    /** Runs the timer the app would set, up to [now]. */
    fun runTo(now: Long) {
        val due = session.nextTick(now) ?: return
        if (due <= now) apply(session.tick(now), now)
    }
}

private const val S = 1_000L

class ControlSessionTest {
    private val buds = Earbuds()
    private val phone = Device("phone", buds)
    private val mac = Device("mac", buds)

    private fun run(from: Long, to: Long) {
        var t = from
        while (t <= to) {
            phone.runTo(t)
            mac.runTo(t)
            t += 250
        }
    }

    // One device.

    @Test
    fun theScreenTakesTheChannelAndLetsItGoAfterTheLinger() {
        val s = ControlSession()
        assertEquals(Effect.Open, s.uiOpened())
        s.opened(0)
        assertNull("held while the screen is open", s.tick(100 * S))
        s.uiClosed(100 * S)
        assertEquals(100 * S + ControlSession.LINGER_MS, s.nextTick(100 * S))
        assertNull(s.tick(100 * S + ControlSession.LINGER_MS - 1))
        assertEquals(Effect.Close, s.tick(100 * S + ControlSession.LINGER_MS))
        assertEquals(Control.Released, s.control)
        assertNull(s.nextTick(200 * S))
    }

    @Test
    fun aRefusalWithNobodyLookingEndsWithTheWindow() {
        val s = ControlSession()
        assertEquals(Effect.Open, s.linkUp(0))
        s.refused(0)
        var opens = 0
        var now = 0L
        while (true) {
            now = s.nextTick(now) ?: break
            assertTrue("asks forever", now <= ControlSession.LINK_WINDOW_MS)
            if (s.tick(now) == Effect.Open) {
                opens++
                s.refused(now)
            }
        }
        assertTrue("asked again $opens times", opens in 3..10)
        assertEquals(Control.Elsewhere, s.control)
        assertFalse(s.isWaiting(now))
    }

    @Test
    fun anOpenScreenAsksAgainQuietlyAndSlowsDown() {
        val s = ControlSession()
        s.uiOpened()
        s.refused(0)
        assertEquals(1 * S, s.nextTick(0))
        assertNull(s.tick(999))
        assertEquals(Effect.Open, s.tick(1 * S))
        assertTrue("no flicker to Connecting", s.showsElsewhere)
        assertFalse(s.takingControl)
        repeat(20) { s.refused(1 * S) }
        assertEquals("a minute of asking did not help", 9 * S, s.nextTick(1 * S))
        assertTrue(s.looksStuck)
        s.uiClosed(2 * S)
        assertNull("nobody looks: nothing is asked", s.nextTick(3 * S))
    }

    @Test
    fun theUsersRequestShowsOnceAndItsExplanationStaysThroughTheRepeats() {
        val s = ControlSession()
        s.uiOpened()
        s.refused(0)
        assertFalse(s.refusedAfterUserAsked)
        assertEquals(Effect.Open, s.userAction(100))
        assertTrue(s.takingControl)
        s.refused(200)
        assertTrue(s.refusedAfterUserAsked)
        assertEquals(Effect.Open, s.tick(1_200))
        assertFalse("a quiet repeat", s.takingControl)
        assertTrue(s.refusedAfterUserAsked)
        s.opened(2 * S)
        s.answered()
        assertFalse(s.refusedAfterUserAsked)
        assertFalse(s.showsElsewhere)
    }

    @Test
    fun anOldRequestDoesNotComeBackOnTheNextVisit() {
        val s = ControlSession()
        s.uiOpened()
        s.refused(0)
        s.userAction(0)
        s.refused(0)
        s.uiClosed(ControlSession.USER_WINDOW_MS)
        assertEquals(Effect.Open, s.uiOpened())
        s.refused(600 * S)
        assertFalse(s.refusedAfterUserAsked)
    }

    @Test
    fun aUserWhoAsksDuringAQuietRepeatSeesIt() {
        val s = ControlSession()
        s.uiOpened()
        assertNull("one open at a time", s.userAction(100))
        assertTrue(s.takingControl)
    }

    @Test
    fun aClaimThatCannotStartIsNotRepeated() {
        val s = ControlSession()
        s.uiOpened()
        s.refused(0)
        s.tick(1 * S)
        s.notStarted()
        assertEquals(Control.Released, s.control)
        assertNull(s.nextTick(2 * S))
        assertEquals("the next look tries again", Effect.Open, s.uiOpened())
    }

    @Test
    fun aNewConnectionIsReadAndLetGo() {
        val s = ControlSession()
        s.linkUp(0)
        s.opened(1 * S)
        assertNull(s.tick(5 * S))
        assertEquals(Effect.Close, s.tick(6 * S))
    }

    @Test
    fun aCallTakesItAtBothEndsForTheModeChange() {
        val s = ControlSession()
        assertEquals(Effect.Open, s.callEdge(0))
        s.opened(1 * S)
        assertNull("the mode changes 3 s in", s.tick(10 * S))
        assertEquals(Effect.Close, s.tick(1 * S + ControlSession.CALL_HOLD_MS))
        assertEquals(Effect.Open, s.callEdge(600 * S))
    }

    @Test
    fun aRemovedBudHoldsTheChannelUntilItCanReachTheCase() {
        val s = ControlSession()
        s.playbackStopped(0)
        s.opened(1 * S)
        s.hold(2 * S, ControlSession.REMOVED_BUD_HOLD_MS)
        assertNull(s.tick(46 * S))
        assertEquals(Effect.Close, s.tick(47 * S))
    }

    @Test
    fun aChannelThatOpensButNeverAnswersSlowsDown() {
        val s = ControlSession()
        s.uiOpened()
        var now = 0L
        repeat(20) {
            s.opened(now)
            now += 5 * S
            s.lost(now)
            now = s.nextTick(now)!!
            assertEquals(Effect.Open, s.tick(now))
        }
        s.lost(now)
        assertEquals(now + 8 * S, s.nextTick(now))
    }

    @Test
    fun aLostChannelWithNobodyLookingStaysClosed() {
        val s = ControlSession()
        s.linkUp(0)
        s.opened(0)
        s.lost(1 * S)
        assertNull(s.nextTick(1 * S))
    }

    @Test
    fun theLinkGoingDownForgetsEverything() {
        val s = ControlSession()
        s.userAction(0)
        s.refused(0)
        s.linkDown()
        assertEquals(Control.Released, s.control)
        assertFalse(s.showsElsewhere)
        assertNull(s.nextTick(1 * S))
        assertEquals(Effect.Open, s.linkUp(50 * S))
    }

    // Two devices, one channel.

    @Test
    fun theControlsMoveToTheOpenAppWhenTheOtherOneCloses() {
        phone.apply(phone.session.uiOpened(), 0)
        mac.apply(mac.session.uiOpened(), 1 * S)
        run(1 * S, 60 * S)
        assertEquals("the holder is not disturbed", "phone", buds.holder)
        phone.session.uiClosed(60 * S)
        run(60 * S, 74 * S)
        assertEquals("without a tap on the Mac", "mac", buds.holder)
    }

    @Test
    fun aMacThatOnlyPlaysLeavesTheControlsToThePhone() {
        mac.apply(mac.session.linkUp(0), 0)
        run(0, 10 * S)
        phone.apply(phone.session.userAction(60 * S), 60 * S)
        assertEquals("phone", buds.holder)
    }

    @Test
    fun aTileTapRightAfterTheMacWasUsedWaitsForItsLinger() {
        mac.apply(mac.session.uiOpened(), 0)
        mac.session.uiClosed(5 * S)
        phone.apply(phone.session.userAction(5 * S), 5 * S)
        assertEquals("mac", buds.holder)
        run(5 * S, 12 * S)
        assertEquals("phone", buds.holder)
    }

    @Test
    fun bothDevicesConnectingAtOnceAreReadOneAfterTheOther() {
        phone.apply(phone.session.linkUp(0), 0)
        mac.apply(mac.session.linkUp(0), 0)
        assertEquals("phone", buds.holder)
        run(0, 10 * S)
        assertEquals("mac", buds.holder)
        run(10 * S, 60 * S)
        assertNull(buds.holder)
        assertEquals("both ended as Connected", Control.Released, mac.session.control)
        assertEquals(Control.Released, phone.session.control)
    }

    // Giving the controls to another device.

    @Test
    fun givingTheControlsAwayLetsGoAtOnceUntilTheAppIsUsedAgain() {
        phone.apply(phone.session.uiOpened(), 0)
        phone.apply(phone.session.handOff(), 5 * S)
        assertNull("let go although the app screen is open", buds.holder)
        assertTrue(phone.session.handedOff)
        run(5 * S, 60 * S)
        assertNull("the open screen does not take them back", buds.holder)
        assertNull("nor a look at the shade", phone.session.uiOpened(takesBack = false))
        assertNull("nor the earbuds reconnecting", phone.session.linkUp(60 * S))
        assertNull("nor a pause", phone.session.playbackStopped(60 * S))
        phone.session.uiClosed(61 * S)
        phone.apply(phone.session.uiOpened(), 90 * S)
        assertEquals("a new visit does", "phone", buds.holder)
        assertFalse(phone.session.handedOff)
    }

    @Test
    fun theDeviceThatWaitsGetsTheControlsGivenAway() {
        phone.apply(phone.session.uiOpened(), 0)
        mac.apply(mac.session.uiOpened(), 1 * S)
        phone.apply(phone.session.handOff(), 10 * S)
        run(10 * S, 15 * S)
        assertEquals("mac", buds.holder)
        phone.apply(phone.session.userAction(20 * S), 20 * S)
        assertEquals(Control.Elsewhere, phone.session.control)
        assertFalse(phone.session.handedOff)
    }

    @Test
    fun moveControlsHereAfterGivingThemAway() {
        phone.apply(phone.session.uiOpened(), 0)
        phone.apply(phone.session.handOff(), 1 * S)
        phone.apply(phone.session.userAction(2 * S), 2 * S)
        assertEquals("phone", buds.holder)
        run(2 * S, 100 * S)
        assertEquals("held again while the screen is open", "phone", buds.holder)
    }

    @Test
    fun anOpenThatLandsAfterGivingTheControlsAwayLetsGoAtOnce() {
        val s = ControlSession()
        assertEquals(Effect.Open, s.uiOpened())
        assertEquals(Effect.Close, s.handOff())
        assertEquals(Effect.Close, s.opened(500))
        assertEquals(Control.Released, s.control)
        assertTrue(s.handedOff)
    }

    /**
     * Whatever happened before, a few seconds after one device alone is in use it has the
     * controls, and a while after nobody uses anything nobody has them.
     */
    @Test
    fun theControlsAlwaysFollowTheDeviceInUse() {
        repeat(400) { seed ->
            val random = Random(seed)
            val buds = Earbuds()
            val devices = listOf(Device("phone", buds), Device("mac", buds))
            val open = mutableMapOf("phone" to false, "mac" to false)
            var now = 0L
            fun advance(ms: Long) {
                val end = now + ms
                while (now < end) {
                    now += 100
                    devices.forEach { it.runTo(now) }
                }
            }
            repeat(60) {
                val d = devices[random.nextInt(2)]
                val s = d.session
                when (random.nextInt(9)) {
                    0, 1 -> if (open[d.name] == false) { open[d.name] = true; d.apply(s.uiOpened(), now) }
                    2, 3 -> if (open[d.name] == true) { open[d.name] = false; s.uiClosed(now) }
                    4 -> d.apply(s.userAction(now), now)
                    5 -> d.apply(s.playbackStopped(now), now)
                    6 -> d.apply(s.callEdge(now), now)
                    7 -> d.apply(s.handOff(), now)
                    8 -> if (s.control == Control.Held) { buds.close(d.name); s.lost(now) }
                }
                advance(random.nextLong(0, 8_000))
                assertTrue("two holders", devices.count { it.session.control == Control.Held } <= 1)
            }
            val (used, other) = if (random.nextBoolean()) devices else devices.reversed()
            if (open[other.name] == true) other.session.uiClosed(now)
            if (open[used.name] == true) used.session.uiClosed(now)
            used.apply(used.session.uiOpened(), now)
            advance(30 * S)
            assertEquals("seed $seed: the device in use", used.name, buds.holder)
            used.session.uiClosed(now)
            advance(60 * S)
            assertNull("seed $seed: nobody", buds.holder)
        }
    }
}
