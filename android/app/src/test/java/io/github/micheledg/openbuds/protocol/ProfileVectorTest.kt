// SPDX-License-Identifier: GPL-3.0-or-later
// Runs protocol/test-vectors/profiles/*.json, shared with the macOS tests.
// See adr/0007-device-profiles-for-soundcore-models.md.
package io.github.micheledg.openbuds.protocol

import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProfileVectorTest {
    private val vectors: List<JSONObject> by lazy {
        val base = File(System.getProperty("openbuds.testVectors") ?: "../../protocol/test-vectors")
        val files = File(base, "profiles").listFiles { f -> f.extension == "json" }.orEmpty()
        assertTrue("no profile vectors in $base/profiles", files.isNotEmpty())
        files.map { JSONObject(it.readText()) }
    }

    @Before
    fun reset() {
        WritePolicy.untestedControlsEnabled = emptySet()
    }

    @After
    fun cleanUp() {
        WritePolicy.untestedControlsEnabled = emptySet()
    }

    private fun items(key: String): List<JSONObject> = vectors.flatMap { v ->
        val list = v.optJSONArray(key) ?: return@flatMap emptyList()
        (0 until list.length()).map(list::getJSONObject)
    }

    private fun profile(model: String) = if (model == "unknown") DeviceProfile.unknown() else DeviceCatalog.profile(model)!!

    private fun packet(hex: String): Packet {
        val packets = PacketDecoder().feed(Hex.decode(hex))
        assertEquals(hex, 1, packets.size)
        return packets[0]
    }

    private fun mode(name: String?): ListeningMode? = when (name) {
        "noiseCanceling" -> ListeningMode.NoiseCanceling
        "transparency" -> ListeningMode.Transparency
        "normal" -> ListeningMode.Normal
        else -> null
    }

    /** JSON null and a missing key both mean null. */
    private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)

    private fun JSONObject.stringOrNull(key: String): String? = if (isNull(key)) null else getString(key)

    private fun JSONObject.boolOrNull(key: String): Boolean? = if (isNull(key)) null else getBoolean(key)

    @Test
    fun detection() {
        for (item in items("detection")) {
            val name = item.getString("name")
            val found = DeviceCatalog.detect(
                serviceUuid = item.stringOrNull("serviceUUID"),
                bluetoothName = item.stringOrNull("bluetoothName"),
                serialNumber = item.stringOrNull("serialNumber"),
            )
            assertEquals(name, item.getString("model"), found.modelCode)
            assertEquals(name, item.getString("support"), found.support.id)
        }
    }

    @Test
    fun states() {
        for (item in items("states")) {
            val name = item.getString("name")
            val p = packet(item.getString("hex"))
            assertEquals(name, Command.RequestState, p.command)
            val model = profile(item.getString("model"))
            val state = BudsState().applying(p, model)
            if (item.optBoolean("rejected")) {
                assertNull(name, state)
                continue
            }
            assertNotNull(name, state)
            state!!
            val e = item.getJSONObject("expect")
            assertEquals(name, e.intOrNull("leftBattery"), state.left?.percent)
            assertEquals(name, e.intOrNull("rightBattery"), state.right?.percent)
            assertEquals(name, e.intOrNull("caseBattery"), state.case?.percent)
            assertEquals(name, e.boolOrNull("leftCharging"), state.left?.isCharging)
            assertEquals(name, e.boolOrNull("rightCharging"), state.right?.isCharging)
            assertEquals(name, mode(e.stringOrNull("listeningMode")), state.listeningMode)
            assertEquals(name, e.intOrNull("noiseCancelingLevel"), state.noiseCancelingLevel)
            if (e.has("writable") && !e.getBoolean("writable")) {
                assertFalse(name, WritePolicy.canSetMode(state.soundModes, model))
            }
            if (item.has("modelDigits")) {
                assertEquals(name, item.getString("modelDigits"), BudsState.modelDigits(p.body))
            }
        }
    }

    @Test
    fun pushes() {
        for (item in items("pushes")) {
            val name = item.getString("name")
            val next = BudsState().applying(packet(item.getString("hex")), profile(item.getString("model")))
            if (item.optBoolean("ignored")) {
                assertNull(name, next)
                continue
            }
            assertNotNull(name, next)
            next!!
            val e = item.getJSONObject("expect")
            if (e.has("listeningMode")) {
                assertEquals(name, mode(e.stringOrNull("listeningMode")), next.listeningMode)
                assertEquals(name, e.intOrNull("noiseCancelingLevel"), next.noiseCancelingLevel)
                assertEquals(name, e.getString("soundModes"), next.soundModes?.let { Hex.encode(it.bytes) })
            }
            if (e.has("leftBattery")) {
                assertEquals(name, e.intOrNull("leftBattery"), next.left?.percent)
                assertEquals(name, e.intOrNull("rightBattery"), next.right?.percent)
            }
        }
    }

    @Test
    fun writes() {
        for (item in items("writes")) {
            val name = item.getString("name")
            val p = profile(item.getString("model"))
            WritePolicy.untestedControlsEnabled = if (item.getBoolean("untestedEnabled")) setOf(p.modelCode) else emptySet()
            val current: SoundModes = SoundModes.from(Hex.decode(item.getString("current")), p.soundModes)
                ?: throw AssertionError("$name: current body does not parse")
            var target: SoundModes = current
            mode(item.optString("mode", ""))?.let { target = target.withMode(it) }
            if (item.has("level")) target = target.withNoiseCancelingLevel(item.getInt("level"))
            val allowed = WritePolicy.allowsChange(current, target, p) && WritePolicy.allows(target.setPacket(), p)
            assertEquals(name, item.getBoolean("allowed"), allowed)
            if (item.has("hex")) assertEquals(name, item.getString("hex"), Hex.encode(target.setPacket().bytes()))
        }
    }

    @Test
    fun everyProfileIsWellFormed() {
        val codes = mutableSetOf<String>()
        for (p in DeviceCatalog.all) {
            assertTrue("duplicate ${p.modelCode}", codes.add(p.modelCode))
            assertTrue(p.modelCode, p.names.isNotEmpty())
            assertEquals(p, DeviceCatalog.detect(serviceUuid = "0cf12d31-fac3-4553-bd80-d6832e7${p.modelCode.lowercase()}"))
            assertEquals("only the Liberty Buds 2 is verified", p.modelCode == "D1206", p.support == SupportStatus.Verified)
        }
    }

    @Test
    fun unknownProfileNeverWrites() {
        WritePolicy.untestedControlsEnabled = setOf("unknown")
        val unknown = DeviceProfile.unknown()
        assertFalse(WritePolicy.profileAllowsWrites(unknown))
        assertFalse(WritePolicy.allows(SoundModes.from(Hex.decode("0150000000ff00ff"))!!.setPacket(), unknown))
        assertTrue(WritePolicy.allows(Packet(Direction.Outbound, Command.RequestState, ByteArray(0)), unknown))
    }
}
