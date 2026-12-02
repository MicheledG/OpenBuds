// SPDX-License-Identifier: GPL-3.0-or-later
// Runs protocol/test-vectors/*.json, shared with the macOS tests.
package io.github.micheledg.openbuds.protocol

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
                assertEquals(name, e.getBoolean("wearingDetection"), state.wearingDetection)
            }
        }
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
    fun onlyTheStateRequestIsAllowedWhileWritesAreDisabled() {
        assertTrue(WritePolicy.allows(Packet(Direction.Outbound, Command.RequestState)))
        assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command(0x06, 0x81), byteArrayOf(0, 0, 0, 0))))
        assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command(0x01, 0x05))))
    }
}
