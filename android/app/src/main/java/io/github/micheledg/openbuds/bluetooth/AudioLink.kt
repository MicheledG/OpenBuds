// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

/**
 * Whether the earbuds' audio link (A2DP or hands-free) is up, through the
 * public profile proxies. It tells "controls lost, audio still playing" apart
 * from "earbuds gone" when the control channel stops answering or closes.
 * See adr/0018-controls-lost-shows-audio-only.md.
 */
object AudioLink {
    @Volatile private var a2dp: BluetoothProfile? = null
    @Volatile private var headset: BluetoothProfile? = null
    private var requested = false

    /**
     * Android's own battery broadcast for a hands-free device. Not in the public
     * SDK constants, but sent to apps holding BLUETOOTH_CONNECT; event-driven,
     * no polling (adr/0010-negligible-battery-impact-on-android.md).
     */
    private const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
    private var batteryReceiver: BroadcastReceiver? = null

    /**
     * Follows the overall battery level Android reads over standard Bluetooth
     * for earbuds that [matches]. Registered once, for the life of the process.
     */
    @SuppressLint("MissingPermission")
    fun watchBattery(context: Context, matches: (BluetoothDevice) -> Boolean, onLevel: (BluetoothDevice, Int?) -> Unit) {
        if (batteryReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                if (!matches(device)) return
                onLevel(device, intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1).takeIf { it in 0..100 })
            }
        }
        runCatching {
            ContextCompat.registerReceiver(context.applicationContext, receiver, IntentFilter(ACTION_BATTERY_LEVEL_CHANGED), ContextCompat.RECEIVER_EXPORTED)
            batteryReceiver = receiver
        }
    }

    private var linkReceiver: BroadcastReceiver? = null

    /**
     * Follows the earbuds' audio link (A2DP and hands-free connection changes) for the life of
     * the process, so every screen follows a link that comes up or goes down, whoever caused it.
     * Event-driven, no polling.
     */
    fun watchLink(context: Context, matches: (BluetoothDevice) -> Boolean, onChange: (BluetoothDevice, LinkChange) -> Unit) {
        if (linkReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                if (!matches(device)) return
                LinkChange.of(intent.action, intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1))?.let { onChange(device, it) }
            }
        }
        val filter = IntentFilter().apply { LinkChange.ACTIONS.forEach(::addAction) }
        runCatching {
            ContextCompat.registerReceiver(context.applicationContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            linkReceiver = receiver
        }
    }

    /** The last level Android has for [device], or null (read once, through a method outside the public SDK). */
    fun batteryLevel(device: BluetoothDevice): Int? = runCatching {
        (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as Int).takeIf { it in 0..100 }
    }.getOrNull()

    /** Binds the proxies once; needs BLUETOOTH_CONNECT. */
    fun init(context: Context) {
        if (requested) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (profile == BluetoothProfile.A2DP) a2dp = proxy else headset = proxy
            }

            override fun onServiceDisconnected(profile: Int) {
                if (profile == BluetoothProfile.A2DP) a2dp = null else headset = null
            }
        }
        requested = runCatching {
            adapter.getProfileProxy(context.applicationContext, listener, BluetoothProfile.A2DP) &&
                adapter.getProfileProxy(context.applicationContext, listener, BluetoothProfile.HEADSET)
        }.getOrDefault(false)
    }

    /** Waits briefly for the proxies after [init]; only when the app screen opens. */
    suspend fun awaitReady(timeoutMs: Long) {
        var waited = 0L
        while ((a2dp == null || headset == null) && waited < timeoutMs) {
            kotlinx.coroutines.delay(50)
            waited += 50
        }
    }

    @SuppressLint("MissingPermission")
    fun isUp(device: BluetoothDevice): Boolean = listOfNotNull(a2dp, headset).any { proxy ->
        runCatching { proxy.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
    }
}
