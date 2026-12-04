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
            listOf(StatusAction.TakeControl, StatusAction.ReconnectEarbuds),
            StatusAction.of(BudsSnapshot(LinkStatus.AudioOnly, stillElsewhere = true)),
        )
        assertEquals(listOf(StatusAction.MoveControlsHere), StatusAction.of(BudsSnapshot(LinkStatus.Connected, handedOff = true)))
    }
}
