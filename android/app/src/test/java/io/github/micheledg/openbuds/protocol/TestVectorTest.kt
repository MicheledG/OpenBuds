// SPDX-License-Identifier: GPL-3.0-or-later
// Runs protocol/test-vectors/*.json, shared with the macOS tests.
package io.github.micheledg.openbuds.protocol

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TestVectorTest {
    private val vectors: List<JSONObject> by lazy {
        val dir = File(System.getProperty("openbuds.testVectors") ?: "../../protocol/test-vectors")
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        assertTrue("no test vectors in $dir", files.isNotEmpty())
        files.map { JSONObject(it.readText()) }
    }

    private fun command(hex: String) = Hex.decode(hex).let { Command(it[0].toInt() and 0xFF, it[1].toInt() and 0xFF) }

    @Test
    fun outbound() {
        for (v in vectors) {
            val list = v.getJSONArray("outbound")
            for (i in 0 until list.length()) {
                val o = list.getJSONObject(i)
                val packet = Packet(Direction.Outbound, command(o.getString("command")), Hex.decode(o.getString("body")))
                assertEquals(o.getString("name"), o.getString("hex"), Hex.encode(packet.bytes()))
            }
        }
    }

    @Test
    fun inbound() {
        for (v in vectors) {
            val list = v.getJSONArray("inbound")
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                val name = item.getString("name")
                val e = item.getJSONObject("expect")
                val packets = PacketDecoder().feed(Hex.decode(item.getString("hex")))
                assertEquals(name, 1, packets.size)
                assertEquals(name, command(e.getString("command")), packets[0].command)
                val state = BudsState.fromStateBody(packets[0].body)
                assertNotNull(name, state)
                state!!
                assertEquals(name, e.getInt("tlvCount"), state.entryCount)
                assertEquals(name, Battery(e.getInt("leftBattery"), e.getBoolean("leftCharging")), state.left)
                assertEquals(name, Battery(e.getInt("rightBattery"), e.getBoolean("rightCharging")), state.right)
                assertEquals(name, Battery(e.getInt("caseBattery"), e.getBoolean("caseCharging")), state.case)
                assertEquals(name, e.getString("leftFirmware"), state.leftFirmware)
                assertEquals(name, e.getString("rightFirmware"), state.rightFirmware)
                assertEquals(name, e.getInt("noiseCancelingLevel"), state.noiseCancelingLevel)
                assertEquals(name, e.getInt("wearingDetectionByte"), state.wearingDetectionByte)
                assertEquals(name, mode(e.getString("listeningMode")), state.listeningMode)
            }
        }
    }

    private fun mode(name: String): ListeningMode? = when (name) {
        "noiseCanceling" -> ListeningMode.NoiseCanceling
        "transparency" -> ListeningMode.Transparency
        "normal" -> ListeningMode.Normal
        else -> null
    }

    private fun decodeOne(hex: String): Packet {
        val packets = PacketDecoder().feed(Hex.decode(hex))
        assertEquals(hex, 1, packets.size)
        return packets[0]
    }

    @Test
    fun updates() {
        for (v in vectors) {
            val inbound = v.getJSONArray("inbound")
            val list = v.getJSONArray("updates")
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                val name = item.getString("name")
                val e = item.getJSONObject("expect")
                val base = BudsState.fromStateBody(decodeOne(inbound.getJSONObject(item.getInt("applyTo")).getString("hex")).body)!!
                val packet = decodeOne(item.getString("hex"))
                assertEquals(name, command(e.getString("command")), packet.command)
                val state = base.applying(packet) ?: base
                assertEquals(name, mode(e.getString("listeningMode")), state.listeningMode)
                assertEquals(name, e.getInt("noiseCancelingLevel"), state.noiseCancelingLevel)
                assertEquals(name, e.getString("soundModes"), state.soundModes?.let { Hex.encode(it.bytes) })
                for ((key, battery) in listOf("leftBattery" to state.left, "rightBattery" to state.right, "caseBattery" to state.case)) {
                    if (!e.has(key)) continue
                    if (e.isNull(key)) assertNull(name, battery) else assertEquals(name, e.getInt(key), battery?.percent)
                }
            }
        }
    }

    @Test
    fun soundModesEditKeepsUnknownBytes() {
        val pushed = SoundModes.from(Hex.decode("0153000000ff00ff"))!!
        assertEquals("0123000000ff00ff", Hex.encode(pushed.withNoiseCancelingLevel(2).bytes))
        assertEquals("0253000000ff00ff", Hex.encode(pushed.withMode(ListeningMode.Normal).bytes))
        assertEquals("0153000000ff00ff", Hex.encode(pushed.withNoiseCancelingLevel(9).bytes))
        assertNull(SoundModes.from(Hex.decode("0350000000ff00ff")))
        assertNull(SoundModes.from(Hex.decode("0050000000ff00")))
    }

    @Test
    fun fullStateKeepsPushedBytes() {
        val field = vectors[0].getJSONArray("inbound").getJSONObject(0).getString("hex")
        val base = BudsState.fromStateBody(decodeOne(field).body)!!
        val pushed = base.applying(Packet(Direction.Inbound, Command.SoundModesUpdate, Hex.decode("01570000aaff00ff")))!!
        val refreshed = pushed.applying(decodeOne(field))!!
        assertEquals(ListeningMode.NoiseCanceling, refreshed.listeningMode)
        assertEquals("00570000aaff00ff", Hex.encode(refreshed.soundModes!!.bytes))
    }

    @Test
    fun undecodedPushesAskForTheFullState() {
        assertTrue(Command(0x01, 0x02) in BudsState.refreshTriggers)
    }

    @Test
    fun invalidPacketsAreDropped() {
        for (v in vectors) {
            val list = v.getJSONArray("invalid")
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                assertTrue(item.getString("name"), PacketDecoder().feed(Hex.decode(item.getString("hex"))).isEmpty())
            }
        }
    }

    @Test
    fun decoderReassemblesSplitAndConcatenatedPackets() {
        val bytes = Hex.decode(vectors[0].getJSONArray("inbound").getJSONObject(0).getString("hex"))
        val decoder = PacketDecoder()
        assertTrue(decoder.feed(byteArrayOf(0x00, 0x42) + bytes.copyOfRange(0, 20)).isEmpty())
        assertEquals(2, decoder.feed(bytes.copyOfRange(20, bytes.size) + bytes).size)
    }

    @Test
    fun defaultPolicyAllowsLevelAndModeChanges() {
        assertTrue(WritePolicy.LEVEL_WRITES_ENABLED_BY_DEFAULT)
        assertTrue(WritePolicy.MODE_WRITES_ENABLED_BY_DEFAULT)
        val nc5 = SoundModes.template(ListeningMode.NoiseCanceling, 5, 0)
        assertTrue(WritePolicy.allows(Packet(Direction.Outbound, Command.RequestState)))
        assertTrue(WritePolicy.allowsChange(nc5, nc5.withNoiseCancelingLevel(3)))
        assertFalse(WritePolicy.allowsChange(nc5, nc5))
        assertTrue(WritePolicy.allowsChange(nc5, nc5.withMode(ListeningMode.Transparency)))
        assertTrue(WritePolicy.allowsChange(nc5, nc5.withMode(ListeningMode.Normal)))
        assertTrue(WritePolicy.allowsChange(nc5.withMode(ListeningMode.Normal), nc5))
        val transparency = nc5.withMode(ListeningMode.Transparency)
        assertFalse(WritePolicy.allowsChange(transparency, transparency.withNoiseCancelingLevel(3)))
        assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command(0x01, 0x05))))
        assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command.SetSoundModes, byteArrayOf(0, 0, 0, 0))))
    }

    @Test
    fun fieldTestAllowsOnlyWellFormedSoundModes() {
        WritePolicy.fieldTestOverride = true
        try {
            val nc5 = SoundModes.template(ListeningMode.NoiseCanceling, 5, 0)
            assertTrue(WritePolicy.allowsChange(nc5, nc5.withMode(ListeningMode.Transparency)))
            assertTrue(WritePolicy.allows(nc5.withMode(ListeningMode.Transparency).setPacket()))
            assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command.SetSoundModes, byteArrayOf(0, 0, 0, 0))))
            assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command.SetSoundModes, Hex.decode("0000000000ff00ff"))))
            assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command(0x01, 0x81), byteArrayOf(1))))
        } finally {
            WritePolicy.fieldTestOverride = false
        }
    }
}
