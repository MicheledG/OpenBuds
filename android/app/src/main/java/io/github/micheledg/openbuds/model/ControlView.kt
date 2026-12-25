// SPDX-License-Identifier: GPL-3.0-or-later
// Where the earbuds' controls are, derived from the one snapshot every view reads: the header,
// the hero card, the battery and mode sections, the Devices rows, the tile, the widgets and the
// notification. No view keeps its own copy. See docs/design/control-handover.md and
// adr/0025-controls-follow-the-device-in-use.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.LinkStatus

enum class ControlView {
    /** The channel is open on this phone: values are live and every control works. */
    Here,

    /** Connected, the channel not open here yet (being taken, or let go after use): last known values. */
    NotHereYet,

    /** Another device holds the controls: audio only. */
    Elsewhere,

    /** The user gave the controls to the other device: last known values until Move controls here. */
    GivenAway,

    /** Not connected, connecting or failed. */
    None,
    ;

    /** Controls work only here; everywhere else they are shown disabled with the last values read. */
    val live: Boolean get() = this == Here

    companion object {
        fun of(snapshot: BudsSnapshot): ControlView = when (snapshot.status) {
            LinkStatus.Connected -> when {
                snapshot.handedOff -> GivenAway
                snapshot.controlsHere -> Here
                else -> NotHereYet
            }
            LinkStatus.AudioOnly -> Elsewhere
            LinkStatus.Disconnected, LinkStatus.Connecting, LinkStatus.Failed -> None
        }
    }
}
