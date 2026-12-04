// SPDX-License-Identifier: GPL-3.0-or-later
// A change of the earbuds' audio link, from the system's profile broadcasts. Kept apart so the
// mapping can be tested. See docs/design/control-handover.md.
package io.github.micheledg.openbuds.bluetooth

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile

enum class LinkChange {
    /** A profile connected: the audio link is up. */
    Up,

    /** A profile or the whole link went down: check whether any audio link is left. */
    Down,
    ;

    companion object {
        val ACTIONS = listOf(
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
            BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
            BluetoothDevice.ACTION_ACL_DISCONNECTED,
        )

        fun of(action: String?, state: Int): LinkChange? = when (action) {
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> Down
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> when (state) {
                BluetoothProfile.STATE_CONNECTED -> Up
                BluetoothProfile.STATE_DISCONNECTED -> Down
                else -> null
            }
            else -> null
        }
    }
}
