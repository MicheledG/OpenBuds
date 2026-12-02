// SPDX-License-Identifier: GPL-3.0-or-later
// Holds the control channel while the earbuds are connected and keeps the
// notification, tile and widget current. See adr/0003-android-quick-controls.md.
package io.github.micheledg.openbuds.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.bluetooth.BudsConnection
import io.github.micheledg.openbuds.bluetooth.Earbuds
import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.Command
import io.github.micheledg.openbuds.protocol.Direction
import io.github.micheledg.openbuds.protocol.Packet
import io.github.micheledg.openbuds.tile.ListeningModeTileService
import io.github.micheledg.openbuds.ui.MainActivity
import io.github.micheledg.openbuds.widget.BudsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BudsService : LifecycleService() {
    private var connection: BudsConnection? = null
    private var pollJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        lifecycleScope.launch {
            BudsRepository.snapshot.distinctUntilChanged().collect { snapshot ->
                notify(snapshot)
                TileService.requestListeningState(this@BudsService, android.content.ComponentName(this@BudsService, ListeningModeTileService::class.java))
                BudsWidget.refreshAll(this@BudsService)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(BudsRepository.snapshot.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        when (intent?.action) {
            ACTION_STOP -> stop()
            ACTION_REFRESH -> if (connection != null) requestState() else connect()
            else -> if (connection == null) connect()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun connect() {
        if (!hasBluetoothPermission(this)) {
            BudsRepository.setStatus(LinkStatus.Failed, getString(R.string.error_permission))
            stop()
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        val device: BluetoothDevice = Earbuds.bondedCandidates(adapter).firstOrNull() ?: run {
            BudsRepository.setStatus(LinkStatus.Failed, getString(R.string.error_not_paired))
            stop()
            return
        }
        BudsRepository.setStatus(LinkStatus.Connecting)
        val conn = BudsConnection(
            device,
            onPacket = { packet ->
                if (packet.command == Command.RequestState) {
                    BudsState.fromStateBody(packet.body)?.let(BudsRepository::setState)
                }
            },
            onClosed = { error ->
                Log.i(TAG, "control channel closed", error)
                lifecycleScope.launch { stop() }
            },
        )
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { conn.open() }
                connection = conn
                BudsRepository.setStatus(LinkStatus.Connected)
                startPolling()
            } catch (e: Exception) {
                Log.w(TAG, "could not open the control channel", e)
                BudsRepository.setStatus(LinkStatus.Failed, getString(R.string.error_connect))
                stop()
            }
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = lifecycleScope.launch {
            while (isActive) {
                requestState()
                // The earbuds may not push changes on their own.
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun requestState() {
        val conn = connection ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                conn.send(Packet(Direction.Outbound, Command.RequestState))
            } catch (e: Exception) {
                Log.w(TAG, "state request failed", e)
            }
        }
    }

    private fun stop() {
        pollJob?.cancel()
        connection?.close()
        connection = null
        if (BudsRepository.snapshot.value.status != LinkStatus.Failed) {
            BudsRepository.setStatus(LinkStatus.Disconnected)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        pollJob?.cancel()
        connection?.close()
        connection = null
        super.onDestroy()
    }

    private fun notify(snapshot: BudsSnapshot) {
        if (connection == null && snapshot.status != LinkStatus.Connecting) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(snapshot))
    }

    private fun buildNotification(snapshot: BudsSnapshot): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val refresh = PendingIntent.getService(
            this, 1, Intent(this, BudsService::class.java).setAction(ACTION_REFRESH), PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this, 2, Intent(this, BudsService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_earbuds)
            .setContentTitle(getString(R.string.device_name))
            .setContentText(Format.summary(this, snapshot))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.action_refresh), refresh)
            .addAction(0, getString(R.string.action_disconnect), disconnect)
            .build()
    }

    companion object {
        private const val TAG = "OpenBuds"
        private const val CHANNEL_ID = "earbuds"
        private const val NOTIFICATION_ID = 1
        private const val POLL_INTERVAL_MS = 60_000L
        const val ACTION_REFRESH = "io.github.micheledg.openbuds.REFRESH"
        const val ACTION_STOP = "io.github.micheledg.openbuds.STOP"

        fun hasBluetoothPermission(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        fun start(context: Context, action: String? = null) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, BudsService::class.java).setAction(action))
            } catch (e: Exception) {
                // Android may refuse a foreground service started from the background.
                Log.w(TAG, "could not start the service", e)
            }
        }

        private fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

object Format {
    fun battery(b: io.github.micheledg.openbuds.protocol.Battery?): String =
        b?.let { "${it.percent}%" + if (it.isCharging) " ⚡" else "" } ?: "–"

    fun summary(context: Context, snapshot: BudsSnapshot): String = when (snapshot.status) {
        LinkStatus.Connected -> snapshot.state?.let {
            context.getString(R.string.battery_summary, battery(it.left), battery(it.right), battery(it.case))
        } ?: context.getString(R.string.status_reading)
        LinkStatus.Connecting -> context.getString(R.string.status_connecting)
        LinkStatus.Disconnected -> context.getString(R.string.status_disconnected)
        LinkStatus.Failed -> snapshot.error ?: context.getString(R.string.error_connect)
    }
}
