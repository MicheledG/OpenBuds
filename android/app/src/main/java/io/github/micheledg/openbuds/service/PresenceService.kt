// SPDX-License-Identifier: GPL-3.0-or-later
// Background presence through the Companion Device Manager: the system binds
// this service while the associated earbuds are connected and keeps the app
// running, so the control channel needs no foreground-service notification.
// See adr/0009-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.service

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

class PresenceService : CompanionDeviceService() {
    override fun onCreate() {
        super.onCreate()
        BudsController.init(this)
        BudsController.presenceBound = true
    }

    override fun onDestroy() {
        BudsController.presenceBound = false
        // Background presence turned off, or the earbuds left: only the second means Not connected.
        if (!StatusNotifier.hostedByForegroundService) BudsController.hostGone()
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        Log.i(TAG, "presence event ${event.event}")
        when (event.event) {
            // The earbuds are a classic Bluetooth device: only a connection opens the channel.
            DevicePresenceEvent.EVENT_BT_CONNECTED -> connected()
            DevicePresenceEvent.EVENT_BT_DISCONNECTED -> BudsController.disconnect()
        }
    }

    @Deprecated("Replaced by onDevicePresenceEvent on Android 16")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) = connected()

    @Deprecated("Replaced by onDevicePresenceEvent on Android 16")
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) = BudsController.disconnect()

    private fun connected() {
        BudsController.presenceBound = true
        BudsController.linkUp(this)
    }

    companion object {
        private const val TAG = "OpenBuds"
    }
}
