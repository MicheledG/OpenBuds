// SPDX-License-Identifier: GPL-3.0-or-later
// RFCOMM control channel to soundcore earbuds. The control service UUID is
// 0cf12d31-fac3-4553-bd80-d6832e7xxxxx, the last 20 bits carrying the model
// (…2e7d1206 on the Liberty Buds 2). There is no fallback to the Serial Port
// Profile: on these earbuds it is a log channel.
package io.github.micheledg.openbuds.bluetooth

import android.bluetooth.BluetoothManager
import android.content.Context
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import io.github.micheledg.openbuds.protocol.DeviceCatalog
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.Packet
import io.github.micheledg.openbuds.protocol.PacketDecoder
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.protocol.allows
import java.io.IOException
import java.util.UUID
import kotlin.concurrent.thread

object Earbuds {
    private const val VENDOR_MSB = 0x0cf12d31fac34553L
    private val VENDOR_LSB_MASKED = 0xbd80d6832e700000uL.toLong()
    private val LSB_MASK = 0xfffffffffff00000uL.toLong()

    /** The Liberty Buds 2 control service, used when the SDP cache is empty. */
    val LIBERTY_BUDS_2: UUID = UUID.fromString("0cf12d31-fac3-4553-bd80-d6832e7d1206")

    fun isControlService(uuid: UUID): Boolean =
        uuid.mostSignificantBits == VENDOR_MSB && (uuid.leastSignificantBits and LSB_MASK) == VENDOR_LSB_MASKED

    @SuppressLint("MissingPermission")
    fun controlService(device: BluetoothDevice): UUID? =
        device.uuids?.map { it.uuid }?.firstOrNull(::isControlService)

    @SuppressLint("MissingPermission")
    fun looksSupported(device: BluetoothDevice): Boolean =
        controlService(device) != null || DeviceCatalog.looksLikeSoundcore(device.name ?: "")

    /** The device profile: from the control service UUID, then the Bluetooth name. See adr/0007. */
    @SuppressLint("MissingPermission")
    fun profile(device: BluetoothDevice): DeviceProfile =
        DeviceCatalog.detect(serviceUuid = controlService(device)?.toString(), bluetoothName = device.name)

    /** The control service UUID for a model, used when the SDP cache is empty. */
    fun controlServiceFor(profile: DeviceProfile): UUID =
        if (profile.modelCode.length == 5 && profile.modelCode.all { it.isLetterOrDigit() }) {
            UUID.fromString("0cf12d31-fac3-4553-bd80-d6832e7${profile.modelCode.lowercase()}")
        } else {
            LIBERTY_BUDS_2
        }

    @SuppressLint("MissingPermission")
    fun bondedCandidates(adapter: BluetoothAdapter?): List<BluetoothDevice> =
        adapter?.bondedDevices.orEmpty().filter(::looksSupported)

    fun anyPaired(context: Context): Boolean =
        bondedCandidates(context.getSystemService(BluetoothManager::class.java)?.adapter).isNotEmpty()

    /**
     * The earbuds among the paired soundcore devices: one with the control service before one
     * known by name only (a speaker), then one whose audio link is up here.
     */
    fun candidate(adapter: BluetoothAdapter?): BluetoothDevice? =
        best(bondedCandidates(adapter), hasControls = { controlService(it) != null }, isUp = AudioLink::isUp)

    fun <T> best(devices: List<T>, hasControls: (T) -> Boolean, isUp: (T) -> Boolean): T? =
        devices.maxByOrNull { (if (hasControls(it)) 2 else 0) + (if (isUp(it)) 1 else 0) }
}

class BudsConnection(
    private val device: BluetoothDevice,
    /** The model the earbuds are detected as, which may be refined after the first state; every send is checked against it. */
    private val profile: () -> DeviceProfile,
    private val onPacket: (Packet) -> Unit,
    private val onClosed: (IOException?) -> Unit,
    /** Called after each packet goes out: the earbuds must answer it. */
    private val onSent: () -> Unit = {},
) {
    private var socket: BluetoothSocket? = null
    @Volatile private var closing = false

    /** Blocking; call off the main thread. */
    @SuppressLint("MissingPermission")
    fun open() {
        val uuid = Earbuds.controlService(device) ?: Earbuds.controlServiceFor(profile())
        val s = device.createRfcommSocketToServiceRecord(uuid)
        try {
            s.connect()
        } catch (e: IOException) {
            runCatching { s.close() }
            throw e
        }
        socket = s
        thread(name = "openbuds-rfcomm-reader", isDaemon = true) { readLoop(s) }
    }

    private fun readLoop(s: BluetoothSocket) {
        val decoder = PacketDecoder()
        val buffer = ByteArray(1024)
        var error: IOException? = null
        try {
            val input = s.inputStream
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                decoder.feed(buffer, n).forEach(onPacket)
            }
        } catch (e: IOException) {
            if (!closing) error = e
        }
        onClosed(error)
    }

    /** Sends a packet if the write policy allows it. */
    fun send(packet: Packet) {
        if (!WritePolicy.allows(packet, profile())) {
            Log.w(TAG, "blocked ${packet.command}: writes are not enabled")
            return
        }
        val s = socket ?: throw IOException("not connected")
        s.outputStream.write(packet.bytes())
        s.outputStream.flush()
        onSent()
    }

    fun close() {
        closing = true
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        socket = null
    }

    companion object {
        private const val TAG = "OpenBuds"
    }
}
