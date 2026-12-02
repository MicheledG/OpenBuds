// SPDX-License-Identifier: GPL-3.0-or-later
// Holds the control channel while the earbuds are connected and keeps the
// notification, tile and widget current. See adr/0003-android-quick-controls.md
// and adr/0007-device-profiles-for-soundcore-models.md.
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
import io.github.micheledg.openbuds.protocol.Command
import io.github.micheledg.openbuds.protocol.Direction
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.Packet
import io.github.micheledg.openbuds.protocol.SoundModes
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.SupportStatus
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.protocol.allowsChange
import io.github.micheledg.openbuds.protocol.wearingDetectionPacket
import io.github.micheledg.openbuds.tile.ListeningModeTileService
import io.github.micheledg.openbuds.ui.MainActivity
import io.github.micheledg.openbuds.widget.BudsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BudsService : LifecycleService() {
    private var connection: BudsConnection? = null
    private var pollJob: Job? = null
    private var refreshJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        UntestedControls.load(this)
        lifecycleScope.launch {
            BudsRepository.snapshot.collect { snapshot ->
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
            ACTION_SET_MODE -> intent.getStringExtra(EXTRA_MODE)
                ?.let { name -> ListeningMode.entries.firstOrNull { it.name == name } }
                ?.let { mode -> setSoundModes { it.withMode(mode) } }
            ACTION_CYCLE_MODE -> setSoundModes { it.withMode(nextMode(it.mode, connectedProfile().listeningModes)) }
            ACTION_SET_LEVEL -> intent.getIntExtra(EXTRA_LEVEL, 0).takeIf { it in 1..5 }?.let { level ->
                // The earbuds only apply the level in noise cancelling mode.
                setSoundModes { if (it.mode == ListeningMode.NoiseCanceling) it.withNoiseCancelingLevel(level) else it }
            }
            ACTION_SET_WEARING -> if (intent.hasExtra(EXTRA_ENABLED)) setWearingDetection(intent.getBooleanExtra(EXTRA_ENABLED, true))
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
        BudsRepository.setProfile(Earbuds.profile(device))
        val conn = BudsConnection(
            device,
            profile = ::connectedProfile,
            onPacket = { packet ->
                if (!BudsRepository.apply(packet)) scheduleRefresh()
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

    /** Reads the full state shortly, once, however many pushes ask for it. */
    private fun scheduleRefresh(delayMs: Long = 1_000) {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            delay(delayMs)
            requestState()
        }
    }

    private fun setSoundModes(change: (SoundModes) -> SoundModes) {
        val conn = connection ?: return
        val current = BudsRepository.snapshot.value.state?.soundModes ?: return
        val target = change(current)
        if (!WritePolicy.allowsChange(current, target, connectedProfile())) return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                conn.send(target.setPacket())
            } catch (e: Exception) {
                Log.w(TAG, "sound modes command failed", e)
            }
        }
        // The earbuds push 06 01 on a mode change; read the state too, so a level change shows.
        scheduleRefresh()
    }

    /**
     * "Pause when removed". Write-only: the earbuds acknowledge it but do not report
     * the setting, so nothing is stored or shown. Does nothing until
     * [WritePolicy.canSetWearingDetection] allows it.
     */
    private fun setWearingDetection(enabled: Boolean) {
        val conn = connection ?: return
        val state = BudsRepository.snapshot.value.state
        if (!WritePolicy.canSetWearingDetection(state)) return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                conn.send(WritePolicy.wearingDetectionPacket(enabled))
            } catch (e: Exception) {
                Log.w(TAG, "wearing detection command failed", e)
            }
        }
    }

    private fun stop() {
        pollJob?.cancel()
        refreshJob?.cancel()
        connection?.close()
        connection = null
        if (BudsRepository.snapshot.value.status != LinkStatus.Failed) {
            BudsRepository.setStatus(LinkStatus.Disconnected)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun connectedProfile(): DeviceProfile = BudsRepository.snapshot.value.profile ?: DeviceProfile.unknown()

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
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_earbuds)
            .setContentTitle(deviceName(this, snapshot.profile))
            .setContentText(Format.summary(this, snapshot))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (WritePolicy.canSetMode(snapshot.state)) {
            val cycle = PendingIntent.getService(
                this, 3, Intent(this, BudsService::class.java).setAction(ACTION_CYCLE_MODE), PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, getString(R.string.action_next_mode), cycle)
        }
        return builder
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
        const val ACTION_SET_MODE = "io.github.micheledg.openbuds.SET_MODE"
        const val ACTION_CYCLE_MODE = "io.github.micheledg.openbuds.CYCLE_MODE"
        const val ACTION_SET_LEVEL = "io.github.micheledg.openbuds.SET_LEVEL"
        const val EXTRA_MODE = "mode"
        const val EXTRA_LEVEL = "level"
        const val ACTION_SET_WEARING = "io.github.micheledg.openbuds.SET_WEARING"
        const val EXTRA_ENABLED = "enabled"

        /** Noise cancelling → transparency → normal → noise cancelling, like a long press; only the model's modes. */
        fun nextMode(mode: ListeningMode, modes: List<ListeningMode> = ListeningMode.entries): ListeningMode {
            val cycle = modes.ifEmpty { ListeningMode.entries }
            val i = cycle.indexOf(mode)
            return if (i < 0) cycle.first() else cycle[(i + 1) % cycle.size]
        }

        /** "soundcore <product>" for a known model, a generic name otherwise. */
        fun deviceName(context: Context, profile: DeviceProfile?): String =
            if (profile == null || profile.support == SupportStatus.Unknown) {
                context.getString(R.string.device_name)
            } else {
                context.getString(R.string.device_name_model, profile.displayName)
            }

        fun hasBluetoothPermission(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        fun start(context: Context, action: String? = null, extras: Intent.() -> Unit = {}) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, BudsService::class.java).setAction(action).apply(extras))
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

    fun modeLabel(mode: ListeningMode): Int = when (mode) {
        ListeningMode.NoiseCanceling -> R.string.mode_noise_canceling
        ListeningMode.Transparency -> R.string.mode_transparency
        ListeningMode.Normal -> R.string.mode_off
    }

    fun summary(context: Context, snapshot: BudsSnapshot, includeMode: Boolean = true): String = when (snapshot.status) {
        LinkStatus.Connected -> snapshot.state?.let {
            val battery = context.getString(R.string.battery_summary, battery(it.left), battery(it.right), battery(it.case))
            val mode = it.listeningMode?.takeIf { includeMode }
            mode?.let { m -> context.getString(modeLabel(m)) + " · " + battery } ?: battery
        } ?: context.getString(R.string.status_reading)
        LinkStatus.Connecting -> context.getString(R.string.status_connecting)
        LinkStatus.Disconnected -> context.getString(R.string.status_disconnected)
        LinkStatus.Failed -> snapshot.error ?: context.getString(R.string.error_connect)
    }
}
