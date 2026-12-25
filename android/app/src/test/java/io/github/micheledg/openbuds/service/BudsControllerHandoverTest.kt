// SPDX-License-Identifier: GPL-3.0-or-later
// The controls following the device in use, on a fake RFCOMM socket that
// refuses while "another device" holds the channel, with the audio link played
// through the profile proxies. See adr/0025-controls-follow-the-device-in-use.md.
package io.github.micheledg.openbuds.service

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.os.ParcelUuid
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.micheledg.openbuds.bluetooth.AudioLink
import io.github.micheledg.openbuds.bluetooth.Earbuds
import io.github.micheledg.openbuds.bluetooth.LinkChange
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.protocol.Hex
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.SoundModes
import io.github.micheledg.openbuds.settings.AppSettings
import java.io.File
import java.io.IOException
import java.time.Duration
import java.util.UUID
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Earbuds with one control channel: they refuse it while another device holds it. */
@Implements(BluetoothDevice::class)
class OneChannelBluetoothDevice : ShadowBluetoothDevice() {
    @Implementation
    override fun createRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket =
        // Robolectric hands out one socket for every open, so a closed one would refuse for ever.
        Shadow.newInstanceOf(BluetoothSocket::class.java).also {
            val shadow = Shadow.extract<ShadowBluetoothSocket>(it)
            if (heldElsewhere) {
                // The shadow throws from connect() only on a closed socket.
                shadow.setConnectException(IOException("another device holds the channel"))
                it.close()
            } else if (blockNext) {
                blockNext = false
                shadow.blockConnect()
            }
            sockets += it
        }

    companion object {
        val sockets = mutableListOf<BluetoothSocket>()
        var heldElsewhere = false

        /** The next open hangs until the test unblocks or closes its socket. */
        var blockNext = false
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], shadows = [OneChannelBluetoothDevice::class])
class BudsControllerHandoverTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var earbuds: BluetoothDevice
    private lateinit var a2dp: BluetoothA2dp
    private lateinit var headset: BluetoothHeadset
    private var screens = 0

    @Before
    fun pairTheEarbuds() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        BudsController.init(app)
        // The controller keeps the context of the first test that started it, and so its adapter.
        val host = field(BudsController, "app") as Context
        earbuds = ShadowBluetoothDevice.newInstance("00:11:22:33:44:55")
        shadowOf(earbuds).setName("soundcore Liberty Buds 2")
        shadowOf(earbuds).setUuids(arrayOf(ParcelUuid(Earbuds.LIBERTY_BUDS_2)))
        a2dp = Shadow.newInstanceOf(BluetoothA2dp::class.java)
        headset = Shadow.newInstanceOf(BluetoothHeadset::class.java)
        for (context in listOf(host, app)) {
            val adapter = context.getSystemService(BluetoothManager::class.java).adapter
            shadowOf(adapter).setBondedDevices(setOf(earbuds))
            shadowOf(adapter).setProfileProxy(BluetoothProfile.A2DP, a2dp)
            shadowOf(adapter).setProfileProxy(BluetoothProfile.HEADSET, headset)
        }
        forgetProxies()
        audioLink(up = true)
        OneChannelBluetoothDevice.sockets.clear()
        OneChannelBluetoothDevice.heldElsewhere = false
        OneChannelBluetoothDevice.blockNext = false
        BudsController.disconnect()
        setField(BudsController, "appLeftAt", null)
        BudsRepository.replaceForPreview(BudsSnapshot())
        // The presence service is bound, so a claim opens without a foreground service.
        BudsController.presenceBound = true
        audio.setIsMusicActive(false)
        audio.clearDispatchedMediaKeyEvents()
        advance(200)
    }

    @After
    fun letGo() {
        audio.setIsMusicActive(false)
        repeat(screens) { BudsController.uiVisible(app, false) }
        BudsController.disconnect()
        BudsController.presenceBound = false
        BudsRepository.replaceForPreview(BudsSnapshot())
        advance(200)
        forgetProxies()
    }

    private fun field(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)

    private fun setField(owner: Any, name: String, value: Any?) =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(owner, value)

    private fun forgetProxies() {
        setField(AudioLink, "a2dp", null)
        setField(AudioLink, "headset", null)
        setField(AudioLink, "requested", false)
    }

    private fun audioLink(up: Boolean) {
        val state = if (up) BluetoothProfile.STATE_CONNECTED else BluetoothProfile.STATE_DISCONNECTED
        shadowOf(a2dp).addDevice(earbuds, state)
        shadowOf(headset).addDevice(earbuds, state)
    }

    /** Moves the looper clock, giving the IO threads a moment at every step. */
    private fun advance(ms: Long) = repeat((ms / STEP_MS).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(STEP_MS))
        Thread.sleep(6)
    }

    private fun advanceUntil(limitMs: Long, what: String, done: () -> Boolean): Long {
        var spent = 0L
        while (!done()) {
            assertTrue("$what did not happen within $limitMs ms (status $status, $attempts attempts)", spent < limitMs)
            advance(STEP_MS)
            spent += STEP_MS
        }
        return spent
    }

    private fun screenOpens() {
        screens++
        BudsController.uiVisible(app, true)
    }

    private val status get() = BudsRepository.snapshot.value.status
    private val attempts get() = OneChannelBluetoothDevice.sockets.size
    private val socket: ShadowBluetoothSocket get() = Shadow.extract(OneChannelBluetoothDevice.sockets.last())

    private fun fieldStatePacket(leftCased: Boolean = false): ByteArray {
        val dir = File(System.getProperty("openbuds.testVectors") ?: "../../protocol/test-vectors")
        val packet = Hex.decode(JSONObject(File(dir, "d1206.json").readText()).getJSONArray("inbound").getJSONObject(0).getString("hex"))
        if (leftCased) {
            // A bud in the case reports ff; the last byte is the sum of the others.
            val level = Hex.encode(packet).indexOf("03020008") / 2 + 3
            packet[level] = 0xff.toByte()
            packet[packet.lastIndex] = packet.dropLast(1).sum().toByte()
        }
        return packet
    }

    private fun earbudsReportTheirState(leftCased: Boolean = false) {
        socket.inputStreamFeeder.apply {
            write(fieldStatePacket(leftCased))
            flush()
        }
        val read = BudsRepository.snapshot.value.updatedAt
        advanceUntil(3_000, "reading the state") { BudsRepository.snapshot.value.run { state != null && updatedAt != read } }
        advance(200)
    }

    /** Everything written on any channel since the last call. */
    private fun sent(): String = OneChannelBluetoothDevice.sockets.joinToString("") {
        val sink = Shadow.extract<ShadowBluetoothSocket>(it).outputStreamSink
        val bytes = ByteArray(sink.available())
        if (bytes.isNotEmpty()) sink.read(bytes)
        Hex.encode(bytes)
    }

    /** The other device lets go; returns how long the controls took to arrive. */
    private fun otherDeviceLetsGo(): Long {
        OneChannelBluetoothDevice.heldElsewhere = false
        return advanceUntil(6_000, "opening the freed channel") { BudsController.isOpen }
    }

    private val currentModes: SoundModes get() = BudsRepository.snapshot.value.state!!.soundModes!!

    /** The set commands in [written], in order, told apart from other packets by their header. */
    private fun setCommands(written: String, sample: SoundModes): List<String> {
        val packet = Hex.encode(sample.setPacket().bytes())
        val header = packet.take(14)
        return Regex(Regex.escape(header)).findAll(written).map { written.substring(it.range.first, it.range.first + packet.length) }.toList()
    }

    private fun hex(modes: SoundModes) = Hex.encode(modes.setPacket().bytes())

    /** The modes the earbuds report in the field packet, read once through a channel that is then released. */
    private fun fieldModes(): SoundModes {
        screenOpens()
        advanceUntil(3_000, "the first open") { BudsController.isOpen }
        earbudsReportTheirState()
        val modes = currentModes
        BudsController.uiVisible(app, false)
        screens--
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        sent()
        BudsController.disconnect()
        BudsRepository.replaceForPreview(BudsSnapshot())
        OneChannelBluetoothDevice.sockets.clear()
        advance(200)
        return modes
    }

    private fun aModeOtherThan(modes: SoundModes): ListeningMode = ListeningMode.entries.first { it != modes.mode }

    // 1. A screen open while the channel is refused.

    @Test
    fun aScreenGetsTheControlsByItselfOnceTheOtherDeviceLetsGo() {
        OneChannelBluetoothDevice.heldElsewhere = true
        screenOpens()
        advanceUntil(3_000, "the refusal") { status == LinkStatus.AudioOnly }
        assertFalse(BudsRepository.snapshot.value.controlsHere)
        val seen = mutableSetOf<LinkStatus>()
        repeat(100) {
            advance(STEP_MS)
            seen += status
        }
        assertEquals("the screen changed during the quiet repeats", setOf(LinkStatus.AudioOnly), seen)
        assertTrue("the channel was not asked for again", attempts > 2)
        val took = otherDeviceLetsGo()
        assertTrue("took $took ms", took <= 4_500)
        earbudsReportTheirState()
        assertEquals(LinkStatus.Connected, status)
        assertTrue(BudsRepository.snapshot.value.controlsHere)
    }

    // 2. No screen and no further use: the repeats stop with their window.

    @Test
    fun aRefusedReadAfterTheLinkComesUpStopsAskingAfterItsWindow() {
        OneChannelBluetoothDevice.heldElsewhere = true
        BudsController.linkUp(app)
        advance(26_000)
        val asked = attempts
        assertTrue("asked only $asked times", asked > 1)
        advance(30_000)
        assertEquals(asked, attempts)
        assertFalse(BudsRepository.snapshot.value.waitingForControls)
        assertEquals(LinkStatus.AudioOnly, status)
    }

    @Test
    fun aRefusedActionStopsAskingAfterItsWindow() {
        OneChannelBluetoothDevice.heldElsewhere = true
        BudsController.connectOrRefresh(app)
        advance(13_000)
        val asked = attempts
        assertTrue("asked only $asked times", asked > 1)
        advance(30_000)
        assertEquals(asked, attempts)
        assertFalse(BudsRepository.snapshot.value.waitingForControls)
    }

    @Test
    fun aClosedScreenStopsAsking() {
        OneChannelBluetoothDevice.heldElsewhere = true
        screenOpens()
        advance(2_000)
        BudsController.uiVisible(app, false)
        screens--
        advance(500)
        val asked = attempts
        advance(20_000)
        assertEquals(asked, attempts)
    }

    // 3. A mode set while refused.

    @Test
    fun aModeSetWhileRefusedIsWrittenOnceWhenTheChannelOpens() {
        val before = fieldModes()
        val mode = aModeOtherThan(before)
        OneChannelBluetoothDevice.heldElsewhere = true
        BudsController.setMode(mode)
        advance(2_000)
        assertFalse(BudsController.isOpen)
        otherDeviceLetsGo()
        earbudsReportTheirState()
        advance(1_500)
        earbudsReportTheirState()
        assertEquals(listOf(hex(before.withMode(mode))), setCommands(sent(), before))
    }

    @Test
    fun aModeSetWhileRefusedIsDroppedOnceItsWindowPasses() {
        val before = fieldModes()
        OneChannelBluetoothDevice.heldElsewhere = true
        BudsController.setMode(aModeOtherThan(before))
        advance(15_000)
        OneChannelBluetoothDevice.heldElsewhere = false
        screenOpens()
        advanceUntil(3_000, "the open") { BudsController.isOpen }
        earbudsReportTheirState()
        assertEquals(emptyList<String>(), setCommands(sent(), before))
    }

    @Test
    fun aModeSetWhileRefusedIsDroppedAfterItsWindowEvenWithAScreenStillAsking() {
        val before = fieldModes()
        OneChannelBluetoothDevice.heldElsewhere = true
        screenOpens()
        advance(500)
        BudsController.setMode(aModeOtherThan(before))
        advance(15_000)
        otherDeviceLetsGo()
        earbudsReportTheirState()
        assertEquals(emptyList<String>(), setCommands(sent(), before))
    }

    // 4. Two quick taps.

    @Test
    fun twoQuickCyclesWriteTwoModesInOrder() {
        screenOpens()
        advanceUntil(3_000, "the open") { BudsController.isOpen }
        earbudsReportTheirState()
        sent()
        val before = currentModes
        val expected = twoCycles(before)
        BudsController.cycleMode()
        BudsController.cycleMode()
        advance(500)
        assertEquals(expected, setCommands(sent(), before))
    }

    @Test
    fun twoQuickCyclesWhileRefusedWriteTwoModesInOrderOnceItOpens() {
        val before = fieldModes()
        val expected = twoCycles(before)
        OneChannelBluetoothDevice.heldElsewhere = true
        BudsController.cycleMode()
        BudsController.cycleMode()
        advance(1_500)
        otherDeviceLetsGo()
        earbudsReportTheirState()
        assertEquals(expected, setCommands(sent(), before))
    }

    private fun twoCycles(before: SoundModes): List<String> {
        val behaviour = AppSettings.settings.value.tileBehaviour
        val modes = BudsController.connectedProfile().listeningModes
        val first = before.withMode(behaviour.next(before.mode, modes))
        val second = first.withMode(behaviour.next(first.mode, modes))
        assertFalse(first.mode == second.mode)
        return listOf(hex(first), hex(second))
    }

    // 5. The host service goes away while the channel is opening.

    @Test
    fun losingTheHostDuringAnOpenLeavesNothingOpenOrPending() {
        val before = fieldModes()
        OneChannelBluetoothDevice.blockNext = true
        BudsController.setMode(aModeOtherThan(before))
        advance(300)
        assertEquals(1, attempts)
        assertTrue("the open is not under way", BudsController.opening)
        BudsController.presenceBound = false
        BudsController.hostGone()
        advance(200)
        assertFalse(BudsController.opening)
        socket.unblockConnect()
        advance(500)
        assertFalse(BudsController.isOpen)
        assertFalse("the socket stayed connected", OneChannelBluetoothDevice.sockets.single().isConnected)
        assertFalse(BudsRepository.snapshot.value.waitingForControls)
        assertFalse(BudsRepository.snapshot.value.controlsHere)
        advance(20_000)
        assertEquals("a claim stayed pending", 1, attempts)
        // The action asked before the host went away is not carried into the next open.
        BudsController.presenceBound = true
        screenOpens()
        advanceUntil(3_000, "the next open") { BudsController.isOpen }
        earbudsReportTheirState()
        assertEquals(emptyList<String>(), setCommands(sent(), before))
    }

    // 6. An open that fails with the audio link gone.

    @Test
    fun anAutomaticOpenThatFailsWithoutAudioEndsAsDisconnected() {
        OneChannelBluetoothDevice.blockNext = true
        BudsController.linkUp(app)
        advance(300)
        assertTrue("the open is not under way", BudsController.opening)
        failTheOpenWithoutAudio()
        assertEquals(LinkStatus.Disconnected, status)
    }

    @Test
    fun theUsersOpenThatFailsWithoutAudioEndsAsFailed() {
        OneChannelBluetoothDevice.blockNext = true
        audioLink(up = false)
        BudsController.connectOrRefresh(app)
        advance(300)
        assertTrue("the open is not under way", BudsController.opening)
        failTheOpenWithoutAudio()
        assertEquals(LinkStatus.Failed, status)
    }

    private fun failTheOpenWithoutAudio() {
        audioLink(up = false)
        // Closing releases the blocked connect(), which then throws.
        OneChannelBluetoothDevice.sockets.single().close()
        advance(500)
        assertFalse(BudsController.opening)
        assertFalse(BudsController.isOpen)
    }

    // 7. The battery while the controls are not here.

    @Test
    fun aChangedBatteryLevelIsReadOnceAndTheChannelIsLetGo() {
        fieldModes()
        BudsController.linkUp(app)
        advanceUntil(3_000, "the read after the link came up") { BudsController.isOpen }
        earbudsReportTheirState()
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        val before = attempts
        androidReportsBattery(70)
        advance(2_000)
        assertEquals("the first level is not a change", before, attempts)
        androidReportsBattery(60)
        advanceUntil(3_000, "the read") { BudsController.isOpen }
        earbudsReportTheirState()
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        androidReportsBattery(60)
        advance(10_000)
        assertEquals(before + 1, attempts)
    }

    private fun androidReportsBattery(level: Int) {
        val report = BudsController.javaClass.getDeclaredMethod("audioBatteryChanged", Int::class.javaObjectType)
        report.isAccessible = true
        report.invoke(BudsController, level)
    }

    // 8. Resume playback compares the state after a pause with one read during that playback.

    @Test
    fun aBudCasedAroundThePauseResumesTheMusic() {
        readOnceAndRelease()
        val before = attempts
        music(on = true)
        advanceUntil(7_000, "the read while the music plays") { attempts > before && BudsController.isOpen }
        earbudsReportTheirState()
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        advance(5_000)
        assertEquals("the music kept the channel busy", before + 1, attempts)
        music(on = false)
        advanceUntil(3_000, "the read after the pause") { BudsController.isOpen }
        earbudsReportTheirState(leftCased = true)
        assertEquals(1, playKeys())
    }

    @Test
    fun aBudCasedBeforeTheMusicDoesNotUndoAManualPause() {
        readOnceAndRelease()
        // The other device keeps the channel, so what was read last is from before this music.
        OneChannelBluetoothDevice.heldElsewhere = true
        music(on = true)
        val before = attempts
        advance(8_000)
        assertTrue("the state was not asked for while the music plays", attempts > before)
        OneChannelBluetoothDevice.heldElsewhere = false
        music(on = false)
        advanceUntil(4_000, "the read after the pause") { BudsController.isOpen }
        earbudsReportTheirState(leftCased = true)
        advance(2_000)
        assertEquals(DevicePresence.RightOnly, DevicePresence.of(BudsRepository.snapshot.value))
        assertEquals(0, playKeys())
    }

    @Test
    fun aBudWornAgainAfterAResumeIsSeenAtTheNextPause() {
        BudsController.linkUp(app)
        advanceUntil(3_000, "the read after the link came up") { BudsController.isOpen }
        earbudsReportTheirState(leftCased = true)
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        advance(1_000)
        // Nothing can be read while the music plays: the last read still says one bud.
        OneChannelBluetoothDevice.heldElsewhere = true
        music(on = true)
        advance(8_000)
        OneChannelBluetoothDevice.heldElsewhere = false
        music(on = false)
        advanceUntil(4_000, "the read after the pause") { BudsController.isOpen }
        earbudsReportTheirState()
        assertEquals(DevicePresence.Both, DevicePresence.of(BudsRepository.snapshot.value))
    }

    private fun readOnceAndRelease() {
        BudsController.linkUp(app)
        advanceUntil(3_000, "the read after the link came up") { BudsController.isOpen }
        earbudsReportTheirState()
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        advance(1_000)
    }

    private val audio get() = shadowOf((field(BudsController, "app") as Context).getSystemService(AudioManager::class.java))

    private fun music(on: Boolean) {
        audio.setIsMusicActive(on)
        val sample = BudsController.javaClass.getDeclaredMethod("samplePlayback")
        sample.isAccessible = true
        sample.invoke(BudsController)
    }

    private fun playKeys() = audio.dispatchedMediaKeyEvents.count {
        it.action == KeyEvent.ACTION_DOWN && it.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
    }

    // Another soundcore device on this phone.

    private fun pairASpeaker(up: Boolean): BluetoothDevice {
        val speaker = ShadowBluetoothDevice.newInstance("00:11:22:33:44:66")
        shadowOf(speaker).setName("soundcore Motion 300")
        // First in the set: the order Android gives must not matter.
        for (context in listOf(field(BudsController, "app") as Context, app)) {
            shadowOf(context.getSystemService(BluetoothManager::class.java).adapter).setBondedDevices(linkedSetOf(speaker, earbuds))
        }
        shadowOf(a2dp).addDevice(speaker, if (up) BluetoothProfile.STATE_CONNECTED else BluetoothProfile.STATE_DISCONNECTED)
        return speaker
    }

    private fun linkChange(device: BluetoothDevice, change: LinkChange) {
        BudsController.javaClass.getDeclaredMethod("linkChanged", BluetoothDevice::class.java, LinkChange::class.java)
            .apply { isAccessible = true }.invoke(BudsController, device, change)
        advance(200)
    }

    @Test
    fun aSpeakerThatLeavesDoesNotDisconnectTheEarbuds() {
        val speaker = pairASpeaker(up = true)
        BudsController.linkUp(app)
        advanceUntil(3_000, "the open") { BudsController.isOpen }
        earbudsReportTheirState()
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        shadowOf(a2dp).addDevice(speaker, BluetoothProfile.STATE_DISCONNECTED)
        linkChange(speaker, LinkChange.Down)
        assertEquals(LinkStatus.Connected, status)
        audioLink(up = false)
        linkChange(earbuds, LinkChange.Down)
        assertEquals(LinkStatus.Disconnected, status)
    }

    @Test
    fun aSpeakerIsNeverTakenForTheEarbuds() {
        audioLink(up = false)
        val speaker = pairASpeaker(up = true)
        linkChange(speaker, LinkChange.Up)
        advance(1_000)
        assertEquals(0, attempts)
        assertEquals(LinkStatus.Disconnected, status)
    }

    // What an earlier connection left behind.

    @Test
    fun valuesOfAnEarlierConnectionAreForgotten() {
        fieldModes()
        BudsController.linkUp(app)
        advanceUntil(3_000, "the open") { BudsController.isOpen }
        earbudsReportTheirState()
        audioLink(up = false)
        BudsController.disconnect()
        advance(200)
        assertEquals(null, BudsRepository.snapshot.value.state)
    }

    @Test
    fun theConnectSheetDoesNotShowLongAfterTheEarbudsConnected() {
        while (shadowOf(app).nextStartedActivity != null) Unit
        OneChannelBluetoothDevice.heldElsewhere = true
        BudsController.linkUp(app)
        advance(40_000)
        OneChannelBluetoothDevice.heldElsewhere = false
        BudsController.connectOrRefresh(app)
        advanceUntil(3_000, "the open") { BudsController.isOpen }
        earbudsReportTheirState()
        assertEquals(null, shadowOf(app).nextStartedActivity)
    }

    @Test
    fun aDroppedLinkIsSeenWithoutTheProfileBroadcasts() {
        BudsController.linkUp(app)
        advanceUntil(3_000, "the open") { BudsController.isOpen }
        earbudsReportTheirState()
        advanceUntil(8_000, "the release") { !BudsController.isOpen }
        audioLink(up = false)
        var done = false
        BudsController.linkDropped(app, earbuds) { done = true }
        advanceUntil(4_000, "the end of the broadcast") { done }
        assertEquals(LinkStatus.Disconnected, status)
    }

    private companion object {
        const val STEP_MS = 100L
    }
}
