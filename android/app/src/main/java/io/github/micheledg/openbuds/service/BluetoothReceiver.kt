// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.service

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import io.github.micheledg.openbuds.bluetooth.Earbuds

/**
 * Starts the service when the earbuds connect. On disconnect the control
 * channel closes and the service stops by itself.
 */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!BudsService.hasBluetoothPermission(context)) return
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        if (!Earbuds.looksSupported(device)) return
        if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED) BudsService.start(context)
    }
}
