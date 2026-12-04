// SPDX-License-Identifier: GPL-3.0-or-later
// Every state offers only actions that do something there, named as on macOS.
// See docs/design/control-handover.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.LinkStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusActionsTest {
    @Test
    fun aFailedConnectOffersOnlyTryAgain() {
        // Reconnect earbuds opened Bluetooth settings for a link that was not up: it did nothing more.
        assertEquals(listOf(StatusAction.TryAgain), StatusAction.of(BudsSnapshot(LinkStatus.Failed, error = "x")))
    }

    @Test
    fun eachStateOffersItsOwnAction() {
        assertEquals(listOf(StatusAction.Connect), StatusAction.of(BudsSnapshot(LinkStatus.Disconnected)))
        assertEquals(emptyList<StatusAction>(), StatusAction.of(BudsSnapshot(LinkStatus.Connecting)))
        assertEquals(emptyList<StatusAction>(), StatusAction.of(BudsSnapshot(LinkStatus.Connected)))
        assertEquals(listOf(StatusAction.TakeControl), StatusAction.of(BudsSnapshot(LinkStatus.AudioOnly)))
        assertEquals(
            listOf(StatusAction.TakeControl, StatusAction.OpenBluetoothSettings),
            StatusAction.of(BudsSnapshot(LinkStatus.AudioOnly, stillElsewhere = true)),
        )
        assertEquals(listOf(StatusAction.MoveControlsHere), StatusAction.of(BudsSnapshot(LinkStatus.Connected, handedOff = true)))
    }

    @Test
    fun anotherDeviceHoldingTheControlsIsNotATroubleshootingCase() {
        // Michele: with the controls on the Mac, "Reconnect earbuds" did nothing useful.
        val refusedAgain = BudsSnapshot(LinkStatus.AudioOnly, stillElsewhere = true, otherDevice = "MacBook Pro")
        assertEquals(listOf(StatusAction.TakeControl), StatusAction.of(refusedAgain))
        assertEquals(listOf(StatusAction.TakeControl), StatusAction.of(BudsSnapshot(LinkStatus.AudioOnly, otherDevice = "MacBook Pro")))
    }

    @Test
    fun theControlViewNeverMixesGivenAwayAndHere() {
        assertEquals(ControlView.GivenAway, ControlView.of(BudsSnapshot(LinkStatus.Connected, handedOff = true, controlsHere = true)))
        assertEquals(ControlView.Here, ControlView.of(BudsSnapshot(LinkStatus.Connected, controlsHere = true)))
        assertEquals(ControlView.NotHereYet, ControlView.of(BudsSnapshot(LinkStatus.Connected)))
        assertEquals(ControlView.Elsewhere, ControlView.of(BudsSnapshot(LinkStatus.AudioOnly)))
        assertEquals(false, ControlView.GivenAway.live)
        assertEquals(true, ControlView.Here.live)
    }
}
