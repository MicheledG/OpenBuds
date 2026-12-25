// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.service

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import io.github.micheledg.openbuds.bluetooth.Earbuds

/**
 * Without background presence, tries to start the foreground service when the
 * earbuds connect; Android may refuse it from the background. When they
 * disconnect, brings the widgets and the notification up to date. With presence
 * set up the companion service handles both and this does nothing.
 * After a reboot or an app update it re-arms presence observation.
 */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> Presence.observeAll(context)
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Presence.observeAll(context)
                // An update started with "Update now": back to the app.
                io.github.micheledg.openbuds.settings.UpdateInstaller.reopenAfterUpdate(context)
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                if (!BudsController.hasBluetoothPermission(context) || Presence.isSetUp(context)) return
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                if (Earbuds.looksSupported(device)) BudsController.linkUp(context)
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (!BudsController.hasBluetoothPermission(context) || Presence.isSetUp(context)) return
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                if (!Earbuds.looksSupported(device)) return
                val pending = goAsync()
                BudsController.linkDropped(context, device) { pending?.finish() }
            }
        }
    }
}
