// SPDX-License-Identifier: GPL-3.0-or-later
// The buttons under the earbuds' status, from the state alone: only actions that do something in
// that state, with the same names as the macOS panel. See docs/design/control-handover.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.LinkStatus

enum class StatusAction {
    /** Not connected: connect to the earbuds. */
    Connect,

    /** After an error: try once more. */
    TryAgain,

    /** Another device has the controls. */
    TakeControl,

    /** The user gave the controls away: take them back. */
    MoveControlsHere,

    /** Only after "Take control here" was refused again: resets the link in Bluetooth settings. */
    ReconnectEarbuds,
    ;

    companion object {
        fun of(snapshot: BudsSnapshot): List<StatusAction> = when (snapshot.status) {
            LinkStatus.Disconnected -> listOf(Connect)
            LinkStatus.Failed -> listOf(TryAgain)
            LinkStatus.Connecting -> emptyList()
            LinkStatus.AudioOnly -> if (snapshot.stillElsewhere) listOf(TakeControl, ReconnectEarbuds) else listOf(TakeControl)
            LinkStatus.Connected -> if (snapshot.handedOff) listOf(MoveControlsHere) else emptyList()
        }
    }
}
