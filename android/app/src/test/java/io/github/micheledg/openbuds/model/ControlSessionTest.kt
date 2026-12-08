// SPDX-License-Identifier: GPL-3.0-or-later
// When the app takes the earbuds' one control channel and when it lets it go,
// including control moving between this phone and a Mac. The same cases as
// the macOS ControlSessionTests. See docs/design/control-handover.md and
// adr/0019-control-handover-between-devices.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.model.ControlSession.Control
import io.github.micheledg.openbuds.model.ControlSession.Effect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The earbuds: one control channel, refused while another device holds it. */
private class Earbuds {
    var holder: String? = null
    fun open(by: String): Boolean {
        if (holder == null || holder == by) {
            holder = by
            return true
        }
        return false
    }
    fun close(by: String) {
        if (holder == by) holder = null
    }
}

/** One device running the app, applying the session's effects to the earbuds. */
private class Device(val name: String, val buds: Earbuds) {
    val session = ControlSession()
    var opens = 0

    fun apply(effect: Effect?) {
        when (effect) {
            Effect.Open -> {
                opens++
                if (buds.open(name)) session.opened() else session.refused()
            }
            Effect.Close -> buds.close(name)
            null -> Unit
        }
    }

    fun tick(now: Long) = apply(session.tick(now))
}

private const val S = 1_000L

class ControlSessionTest {
    @Test
    fun theScreenTakesTheChannelAndLetsItGoAfterTheLinger() {
        val s = ControlSession()
        assertEquals(Effect.Open, s.uiOpened(0))
        s.opened()
        assertNull("held while the screen is open", s.tick(100 * S))
        s.uiClosed(100 * S)
        assertEquals(100 * S + ControlSession.LINGER_MS, s.nextTick(100 * S))
        assertNull(s.tick(110 * S))
        assertEquals(Effect.Close, s.tick(116 * S))
        assertEquals(Control.Released, s.control)
        assertNull(s.nextTick(116 * S))
    }

    @Test
    fun aRefusalSettlesWithoutRetries() {
        val s = ControlSession()
        assertEquals(Effect.Open, s.linkUp(0))
        s.refused()
        assertEquals(Control.Elsewhere, s.control)
        assertTrue(s.showsElsewhere)
        assertFalse(s.refusedAfterUserAsked)
        for (t in 0..600) assertNull(s.tick(t * S))
        assertNull("nothing scheduled: no retry", s.nextTick(600 * S))
    }

    @Test
    fun onlyATriggerTriesAgainAndTheScreenStaysOnAudioOnlyMeanwhile() {
        val s = ControlSession()
        s.linkUp(0)
        s.refused()
        assertEquals(Effect.Open, s.uiOpened(10 * S))
        assertTrue("no flicker to Connecting while the screen's attempt runs", s.showsElsewhere)
        assertFalse(s.takingControl)
        assertNull("one attempt per trigger", s.uiOpened(10 * S + 100))
        s.refused()
        assertEquals(Effect.Open, s.userAction(20 * S))
        assertTrue(s.takingControl)
        s.refused()
        assertTrue(s.refusedAfterUserAsked)
    }

    @Test
    fun aClaimThatCouldNotStartBlocksNothing() {
        val s = ControlSession()
        s.playbackChanged(true, 0)
        assertEquals(Effect.Open, s.uiOpened(0))
        s.uiClosed(1 * S)
        s.notStarted()
        assertEquals(Control.Released, s.control)
        assertEquals("the next look tries again", Effect.Open, s.uiOpened(2 * S))
        s.opened()
        assertNull("playback still holds the controls", s.tick(1000 * S))
    }

    @Test
    fun callsAndPlaybackKeepTheChannel() {
        val s = ControlSession()
        s.linkUp(0)
        s.opened()
        s.playbackChanged(true, 5 * S)
        assertNull(s.tick(1000 * S))
        s.playbackChanged(false, 1000 * S)
        assertNull("a removed bud can still go in the case", s.tick(1059 * S))
        s.callChanged(true, 1059 * S)
        assertNull(s.tick(2000 * S))
        s.callChanged(false, 2000 * S)
        assertNull(s.tick(2014 * S))
        assertEquals(Effect.Close, s.tick(2015 * S))
    }

    @Test
    fun aLostChannelIsNotReopened() {
        val s = ControlSession()
        s.uiOpened(0)
        s.opened()
        s.lost()
        assertEquals(Control.Elsewhere, s.control)
        assertNull(s.tick(100 * S))
        assertNull(s.nextTick(100 * S))
    }

    @Test
    fun theLinkGoingDownForgetsEverything() {
        val s = ControlSession()
        s.userAction(0)
        s.refused()
        s.linkDown()
        assertEquals(Control.Released, s.control)
        assertFalse(s.showsElsewhere)
        assertEquals(Effect.Open, s.linkUp(50 * S))
    }

    // Two devices, one channel.

    @Test
    fun controlMovesFromThisPhoneToTheMacOnceTheAppCloses() {
        val buds = Earbuds()
        val phone = Device("phone", buds)
        val mac = Device("mac", buds)
        phone.apply(phone.session.uiOpened(0))
        assertEquals("phone", buds.holder)
        mac.apply(mac.session.linkUp(1 * S))
        assertEquals("the Mac settles in audio only", Control.Elsewhere, mac.session.control)
        for (t in 1..120) {
            mac.tick(t * S)
            phone.tick(t * S)
        }
        assertEquals("no retry while the phone holds it", 1, mac.opens)
        phone.session.uiClosed(120 * S)
        phone.tick(135 * S)
        assertNull("the phone lets go after the linger", buds.holder)
        mac.apply(mac.session.userAction(140 * S))
        assertEquals("mac", buds.holder)
        assertEquals(Control.Held, mac.session.control)
    }

    @Test
    fun takeControlHereFailsCalmlyWhileTheOtherAppIsOpen() {
        val buds = Earbuds()
        val mac = Device("mac", buds)
        val phone = Device("phone", buds)
        mac.apply(mac.session.uiOpened(0))
        phone.apply(phone.session.uiOpened(1 * S))
        phone.apply(phone.session.userAction(2 * S))
        assertTrue(phone.session.refusedAfterUserAsked)
        assertEquals("mac", buds.holder)
        assertEquals("the holder is not disturbed", Control.Held, mac.session.control)
    }

    @Test
    fun bothDevicesConnectingAtOnceEndWithOneHolderAndNoLoop() {
        val buds = Earbuds()
        val phone = Device("phone", buds)
        val mac = Device("mac", buds)
        phone.apply(phone.session.linkUp(0))
        mac.apply(mac.session.linkUp(0))
        assertEquals("phone", buds.holder)
        assertEquals(Control.Elsewhere, mac.session.control)
        for (t in 0..30) {
            phone.tick(t * S)
            mac.tick(t * S)
        }
        assertNull("the phone let go: nobody uses it", buds.holder)
        assertEquals(2, mac.opens + phone.opens)
        mac.apply(mac.session.uiOpened(40 * S))
        assertEquals("mac", buds.holder)
    }

    @Test
    fun aTileTapTakesItAndTheMacGetsItBackAfterTheLinger() {
        val buds = Earbuds()
        val phone = Device("phone", buds)
        val mac = Device("mac", buds)
        mac.apply(mac.session.uiOpened(0))
        mac.session.uiClosed(5 * S)
        mac.tick(20 * S)
        assertNull(buds.holder)
        phone.apply(phone.session.userAction(25 * S))
        assertEquals("a tile tap on the phone takes it", "phone", buds.holder)
        mac.apply(mac.session.uiOpened(30 * S))
        assertEquals(Control.Elsewhere, mac.session.control)
        phone.tick(39 * S)
        assertNotNull("the tap's linger", buds.holder)
        phone.tick(40 * S)
        assertNull(buds.holder)
        mac.apply(mac.session.userAction(42 * S))
        assertEquals("mac", buds.holder)
    }

    // Giving the controls to another device.

    @Test
    fun givingTheControlsAwayLetsGoAtOnceEvenWithTheScreenOpen() {
        val buds = Earbuds()
        val phone = Device("phone", buds)
        val mac = Device("mac", buds)
        phone.apply(phone.session.uiOpened(0))
        phone.apply(phone.session.handOff(5 * S))
        assertNull("let go although the app screen is open", buds.holder)
        assertTrue(phone.session.handedOff)
        assertNull("opening the app does not take them back", phone.session.uiOpened(6 * S))
        assertNull("nor the earbuds reconnecting", phone.session.linkUp(7 * S))
        mac.apply(mac.session.uiOpened(20 * S))
        assertEquals("the Mac takes them on its next use", "mac", buds.holder)
        phone.apply(phone.session.userAction(30 * S))
        assertEquals("Move controls here while the Mac panel is open", Control.Elsewhere, phone.session.control)
        assertFalse(phone.session.handedOff)
    }

    @Test
    fun moveControlsHereAfterGivingThemAway() {
        val buds = Earbuds()
        val phone = Device("phone", buds)
        phone.apply(phone.session.uiOpened(0))
        phone.apply(phone.session.handOff(1 * S))
        phone.apply(phone.session.userAction(2 * S))
        assertEquals("phone", buds.holder)
        assertNull("held again while the screen is open", phone.session.tick(100 * S))
    }

    @Test
    fun theLinkGoingDownForgetsAHandOff() {
        val s = ControlSession()
        s.handOff(0)
        s.linkDown()
        assertFalse(s.handedOff)
        assertEquals(Effect.Open, s.linkUp(1 * S))
    }

    @Test
    fun anOpenThatLandsAfterGivingTheControlsAwayLetsGoAtOnce() {
        val s = ControlSession()
        assertEquals(ControlSession.Effect.Open, s.uiOpened(0))
        assertEquals(ControlSession.Effect.Close, s.handOff(500))
        assertEquals(ControlSession.Effect.Close, s.opened())
        assertEquals(ControlSession.Control.Released, s.control)
        assertTrue(s.handedOff)
    }
}
