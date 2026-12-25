// SPDX-License-Identifier: GPL-3.0-or-later
// The fallback host for the control channel when the app has no companion
// association: a connected-device foreground service, which Android requires
// to show a notification. With background presence set up, the companion
// presence service hosts the channel instead and this service never runs.
// See adr/0009-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.service

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class BudsService : LifecycleService() {
    override fun onCreate() {
        super.onCreate()
        BudsController.init(this)
        lifecycleScope.launch {
            // Stop once the channel is let go or closed, or nobody waits for it any more; the first
            // value is the state at start.
            BudsRepository.snapshot.drop(1).collect {
                if (!BudsController.isOpen && !BudsController.opening && !it.waitingForControls) stop()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        ServiceCompat.startForeground(
            this,
            StatusNotifier.NOTIFICATION_ID,
            StatusNotifier.foregroundNotification(this, BudsRepository.snapshot.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        StatusNotifier.hostedByForegroundService = true
        if (BudsController.isOpen) BudsController.refresh() else if (!BudsController.connect()) stop()
        return START_NOT_STICKY
    }

    private fun stop() {
        StatusNotifier.hostedByForegroundService = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // That took the status notification along; the earbuds may still be connected.
        val snapshot = BudsRepository.snapshot.value
        StatusNotifier.update(this, snapshot, snapshot)
        stopSelf()
    }

    override fun onDestroy() {
        StatusNotifier.hostedByForegroundService = false
        // Without a host the channel must not stay open in the background.
        if (!BudsController.presenceBound) BudsController.hostGone()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "OpenBuds"

        /** Returns false when Android refused the start. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, BudsService::class.java))
            true
        } catch (e: Exception) {
            // Android refuses a foreground service started from the background without
            // a companion association.
            Log.w(TAG, "could not start the service", e)
            false
        }
    }
}
