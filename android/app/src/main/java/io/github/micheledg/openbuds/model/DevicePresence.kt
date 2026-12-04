// SPDX-License-Identifier: GPL-3.0-or-later
// Where the earbuds are, as far as the phone can tell. Drives the device
// illustration, the state icon and the battery labels on every surface.
// See adr/0009-android-pixel-style-experience.md and docs/design/android.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.protocol.Battery
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.LinkStatus

/**
 * What is observable: the earbuds only talk to the phone while the case is
 * open or a bud is out, and a bud sitting in the case reports its battery as
 * `ff` (decoded as null). So "case closed" and "out of range" look the same
 * (both [Disconnected]), and "both buds in the open case" is a connected
 * state with no bud battery.
 */
enum class DevicePresence {
    /** No control channel: case closed, buds away, or Bluetooth off. Indistinguishable. */
    Disconnected,

    /** Connected, the channel is opening or the first state has not arrived. */
    Connecting,

    /** The audio link is up but the controls are not: another device has them, or the channel dropped. */
    AudioOnly,

    /** Connected with both buds reporting `ff`: both in the open case. */
    InCase,

    /** Left bud out, right bud in the case. */
    LeftOnly,

    /** Right bud out, left bud in the case. */
    RightOnly,

    /** Both buds out of the case. */
    Both,
    ;

    val isConnected: Boolean get() = this != Disconnected && this != Connecting && this != AudioOnly

    companion object {
        fun of(snapshot: BudsSnapshot): DevicePresence {
            val state = snapshot.state
            return when (snapshot.status) {
                LinkStatus.Disconnected, LinkStatus.Failed -> Disconnected
                LinkStatus.Connecting -> Connecting
                LinkStatus.AudioOnly -> AudioOnly
                LinkStatus.Connected -> if (state == null) Connecting else of(state.left, state.right)
            }
        }

        fun of(left: Battery?, right: Battery?): DevicePresence = when {
            left != null && right != null -> Both
            left != null -> LeftOnly
            right != null -> RightOnly
            else -> InCase
        }
    }
}

/** One battery as every surface shows it. */
data class BatteryReading(val percent: Int?, val isCharging: Boolean, val inCase: Boolean) {
    val isLow: Boolean get() = percent != null && percent <= LOW_PERCENT && !isCharging

    companion object {
        const val LOW_PERCENT = 20

        fun bud(battery: Battery?, presence: DevicePresence): BatteryReading = BatteryReading(
            percent = battery?.percent,
            isCharging = battery?.isCharging == true,
            // A bud with no level while the others report is in the case (it reports ff).
            inCase = battery == null && presence.isConnected,
        )

        fun case(battery: Battery?): BatteryReading =
            BatteryReading(battery?.percent, battery?.isCharging == true, inCase = false)
    }
}
