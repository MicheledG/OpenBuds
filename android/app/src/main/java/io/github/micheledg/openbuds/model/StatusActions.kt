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

    /**
     * Troubleshooting only, for a stuck link: "Take control here" has been refused for longer than
     * another device keeps the controls, and the last list read shows no other connected device.
     * On Android it opens the Bluetooth settings. Never offered while another device holds them.
     */
    OpenBluetoothSettings,
    ;

    companion object {
        fun of(snapshot: BudsSnapshot): List<StatusAction> = when (snapshot.status) {
            LinkStatus.Disconnected -> listOf(Connect)
            LinkStatus.Failed -> listOf(TryAgain)
            LinkStatus.Connecting -> emptyList()
            LinkStatus.AudioOnly -> if (looksStuck(snapshot)) listOf(TakeControl, OpenBluetoothSettings) else listOf(TakeControl)
            LinkStatus.Connected -> if (snapshot.handedOff) listOf(MoveControlsHere) else emptyList()
        }

        /** The user asked, it has been refused for a while, and no other device is known to be connected. */
        fun looksStuck(snapshot: BudsSnapshot): Boolean =
            snapshot.stillElsewhere && snapshot.looksStuck &&
                snapshot.devices.devices.none { it.isConnected && !it.isHost }
    }
}
