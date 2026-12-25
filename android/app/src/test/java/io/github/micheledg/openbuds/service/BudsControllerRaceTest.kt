// SPDX-License-Identifier: GPL-3.0-or-later
// Races between the control channel and the rest of the controller, on a fake
// RFCOMM socket. See adr/0025-controls-follow-the-device-in-use.md.
package io.github.micheledg.openbuds.service

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.os.Looper
import android.os.ParcelUuid
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.micheledg.openbuds.bluetooth.Earbuds
import io.github.micheledg.openbuds.protocol.FindTarget
import io.github.micheledg.openbuds.protocol.Hex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CountDownLatch
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBluetoothDevice
import org.robolectric.shadows.ShadowBluetoothSocket

/** Keeps the sockets the controller opens, so a test can play the earbuds. */
@Implements(BluetoothDevice::class)
class RecordingBluetoothDevice : ShadowBluetoothDevice() {
    @Implementation
    override fun createRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket =
        super.createRfcommSocketToServiceRecord(uuid).also { sockets += it }

    companion object {
        val sockets = mutableListOf<BluetoothSocket>()
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], shadows = [RecordingBluetoothDevice::class])
class BudsControllerRaceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun pairTheEarbuds() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        val device = ShadowBluetoothDevice.newInstance("00:11:22:33:44:55")
        shadowOf(device).setName("soundcore Liberty Buds 2")
        shadowOf(device).setUuids(arrayOf(ParcelUuid(Earbuds.LIBERTY_BUDS_2)))
        shadowOf(adapter).setBondedDevices(setOf(device))
        RecordingBluetoothDevice.sockets.clear()
        BudsController.init(app)
        BudsController.disconnect()
        settle()
    }

    @After
    fun letGo() {
        BudsController.disconnect()
        settle()
    }

    /** Lets the IO threads and the main looper finish what they have. */
    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        Thread.sleep(10)
    }

    /** The user acts, so the session keeps the channel for a while, and the channel opens. */
    private fun take() {
        BudsController.connectOrRefresh(app)
        BudsController.connect()
    }

    private fun openChannel() {
        take()
        settle()
        assertTrue("the channel did not open", BudsController.isOpen)
    }

    private val socket: ShadowBluetoothSocket get() = Shadow.extract(RecordingBluetoothDevice.sockets.single())

    /** Plays the field state packet of the shared test vectors, as the earbuds would. */
    private fun earbudsReportTheirState() {
        val dir = File(System.getProperty("openbuds.testVectors") ?: "../../protocol/test-vectors")
        val hex = JSONObject(File(dir, "d1206.json").readText()).getJSONArray("inbound").getJSONObject(0).getString("hex")
        socket.inputStreamFeeder.apply {
            write(Hex.decode(hex))
            flush()
        }
    }

    private fun sent(): String {
        val sink = socket.outputStreamSink
        val bytes = ByteArray(sink.available())
        if (bytes.isNotEmpty()) sink.read(bytes)
        return Hex.encode(bytes)
    }

    @Test
    fun aLinkThatDropsWhileTheChannelOpensLeavesNothingConnected() {
        take()
        BudsController.disconnect()
        settle()
        assertFalse("a channel was kept after the link went down", BudsController.isOpen)
        assertEquals(LinkStatus.Disconnected, BudsRepository.snapshot.value.status)
    }

    @Test
    fun aPacketStillQueuedWhenTheChannelClosesDoesNotBringTheStateBack() {
        openChannel()
        earbudsReportTheirState()
        // The reader thread has the packet; the main thread has not run it yet.
        Thread.sleep(200)
        BudsController.disconnect()
        BudsRepository.clearState()
        settle()
        assertEquals(LinkStatus.Disconnected, BudsRepository.snapshot.value.status)
        assertNull(BudsRepository.snapshot.value.state)
    }

    @Test
    fun givingTheControlsAwayStopsTheFindSoundBeforeTheChannelCloses() {
        openChannel()
        earbudsReportTheirState()
        settle()
        BudsController.startFinding(FindTarget(left = true, right = true))
        settle()
        assertTrue(BudsController.isOpen)
        assertEquals(FindTarget(left = true, right = true), BudsRepository.snapshot.value.finding)
        sent()
        // Every shared IO thread is taken, so a write left to them runs after the close.
        val busy = CountDownLatch(1)
        val io = CoroutineScope(Dispatchers.IO)
        repeat(64) { io.launch { busy.await() } }
        Thread.sleep(100)
        BudsController.giveControl()
        settle()
        busy.countDown()
        settle()
        assertFalse(BudsController.isOpen)
        assertTrue("the stop was never written", sent().contains(Hex.encode(FindTarget.STOP.packet().bytes())))
    }

    @Test
    fun losingTheHostServiceStopsTheFindSoundBeforeTheChannelCloses() {
        openChannel()
        earbudsReportTheirState()
        settle()
        BudsController.startFinding(FindTarget(left = true, right = true))
        settle()
        assertTrue(BudsController.isOpen)
        assertEquals(FindTarget(left = true, right = true), BudsRepository.snapshot.value.finding)
        sent()
        BudsController.hostGone()
        settle()
        assertFalse(BudsController.isOpen)
        assertTrue("the stop was never written", sent().contains(Hex.encode(FindTarget.STOP.packet().bytes())))
    }
}
