// SPDX-License-Identifier: GPL-3.0-or-later
// The screens follow the earbuds' audio link as soon as it changes: a Connect that brings the
// link up a moment after the first attempt failed must still end as Connected.
// See docs/design/control-handover.md.
package io.github.micheledg.openbuds.bluetooth

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkChangeTest {
    @Test
    fun aProfileConnectingIsTheLinkComingUp() {
        assertEquals(LinkChange.Up, LinkChange.of(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, BluetoothProfile.STATE_CONNECTED))
        assertEquals(LinkChange.Up, LinkChange.of(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED, BluetoothProfile.STATE_CONNECTED))
    }

    @Test
    fun aProfileOrTheLinkDroppingIsADown() {
        assertEquals(LinkChange.Down, LinkChange.of(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, BluetoothProfile.STATE_DISCONNECTED))
        assertEquals(LinkChange.Down, LinkChange.of(BluetoothDevice.ACTION_ACL_DISCONNECTED, -1))
    }

    @Test
    fun inBetweenStatesChangeNothing() {
        assertNull(LinkChange.of(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, BluetoothProfile.STATE_CONNECTING))
        assertNull(LinkChange.of("something.else", BluetoothProfile.STATE_CONNECTED))
    }
}
