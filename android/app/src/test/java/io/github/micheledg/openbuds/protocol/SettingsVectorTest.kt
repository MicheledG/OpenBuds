// SPDX-License-Identifier: GPL-3.0-or-later
// Runs protocol/test-vectors/settings/*.json, shared with the macOS tests: the settings writes,
// the settings decode and the multipoint device list. See adr/0012-earbud-settings-beyond-listening-mode.md.
package io.github.micheledg.openbuds.protocol

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsVectorTest {
    @org.junit.After
    fun resetFieldTest() {
        WritePolicy.fieldTestOverride = false
    }

    private val vectors: List<JSONObject> by lazy {
        val base = File(System.getProperty("openbuds.testVectors") ?: "../../protocol/test-vectors")
        val files = File(base, "settings").listFiles { f -> f.extension == "json" }.orEmpty()
        assertTrue("no settings vectors in $base/settings", files.isNotEmpty())
        files.map { JSONObject(it.readText()) }
    }

    private fun items(key: String): List<JSONObject> = vectors.flatMap { v ->
        val list = v.getJSONArray(key)
        (0 until list.length()).map(list::getJSONObject)
    }

    private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
    private fun JSONObject.boolOrNull(key: String): Boolean? = if (isNull(key)) null else getBoolean(key)

    private fun side(s: String) = if (s == "left") BudSide.Left else BudSide.Right
    private fun gesture(s: String) = when (s) {
        "single" -> Gesture.Single
        "double" -> Gesture.Double
        "triple" -> Gesture.Triple
        else -> Gesture.Long
    }

    private fun command(hex: String): Command = Hex.decode(hex).let { Command(it[0].toInt() and 0xFF, it[1].toInt() and 0xFF) }

    private fun write(v: JSONObject): SettingsWrite = when (v.getString("kind")) {
        "find" -> SettingsWrite.FindEarbuds(v.getBoolean("left"), v.getBoolean("right"))
        "tone" -> SettingsWrite.SetTone(Tone.entries.first { it.bit == v.getInt("id") }, v.getBoolean("on"))
        "switch" -> SettingsWrite.SetSwitch(FeatureSwitch.entries.first { it.bit == v.getInt("id") }, v.getBoolean("on"))
        "touch" -> SettingsWrite.Touch(side(v.getString("side")), gesture(v.getString("gesture")), v.getInt("both"), v.getInt("one"))
        "autoOff" -> SettingsWrite.AutoPowerOff(v.intOrNull("minutes"))
        "sensitivity" -> SettingsWrite.TouchSensitivity(v.getInt("value"))
        "eq" -> SettingsWrite.SetEqualizer(v.getInt("preset"), Equalizer.HearId(v.getInt("hearIdState"), v.getLong("hearIdTime")))
        "customEq" -> v.getJSONArray("gains").let { a ->
            SettingsWrite.SetCustomEqualizer((0 until a.length()).map { a.getDouble(it).toFloat() }, Equalizer.HearId(v.getInt("hearIdState"), v.getLong("hearIdTime")))
        }
        "disconnect" -> SettingsWrite.Disconnect(Hex.decode(v.getString("address")))
        else -> SettingsWrite.Connect(Hex.decode(v.getString("address")))
    }

    @Test
    fun writes() {
        for (v in items("writes")) {
            val w = write(v)
            val name = v.getString("name")
            assertEquals(name, v.getString("hex"), Hex.encode(w.packet().bytes()))
            assertEquals(name, w, SettingsWrite.from(w.packet()))
            if (v.optBoolean("gated")) {
                assertFalse("$name: gated until field-tested", WritePolicy.allows(w.packet(), DeviceProfile.LibertyBuds2))
                WritePolicy.fieldTestOverride = true
                assertTrue(name, WritePolicy.allows(w.packet(), DeviceProfile.LibertyBuds2))
                WritePolicy.fieldTestOverride = false
            } else {
                assertTrue(name, WritePolicy.allows(w.packet(), DeviceProfile.LibertyBuds2))
            }
        }
        for (v in items("refused")) {
            val p = Packet(Direction.Outbound, command(v.getString("command")), Hex.decode(v.getString("body")))
            assertFalse(v.getString("why"), WritePolicy.allows(p, DeviceProfile.LibertyBuds2))
            WritePolicy.fieldTestOverride = true
            assertFalse(v.getString("why") + ", even in a field test", WritePolicy.allows(p, DeviceProfile.LibertyBuds2))
            WritePolicy.fieldTestOverride = false
        }
    }

    @Test
    fun writesNeedAVerifiedModel() {
        val find = SettingsWrite.FindEarbuds(true, false).packet()
        val unverified = DeviceCatalog.all.first { it.support == SupportStatus.Unverified }
        assertFalse(WritePolicy.allows(find, unverified))
        assertFalse(WritePolicy.allows(find, DeviceProfile.unknown()))
        assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Multipoint.LIST), unverified))
        assertTrue(WritePolicy.allows(Packet(Direction.Outbound, Multipoint.LIST), DeviceProfile.LibertyBuds2))
    }

    @Test
    fun settingsDecode() {
        for (v in items("settings")) {
            val name = v.getString("name")
            val entries = v.getJSONArray("entries").let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { TlvEntry(it.getInt("type"), Hex.decode(it.getString("value"))) }
            }
            val s = EarbudSettings.from(entries)
            if (v.isNull("expect")) {
                assertNull(name, s)
                continue
            }
            val e = v.getJSONObject("expect")
            assertNotNull(name, s)
            s!!
            assertEquals(name, e.boolOrNull("tapTone"), s.tapTone)
            assertEquals(name, e.boolOrNull("lowBatteryTone"), s.lowBatteryTone)
            assertEquals(name, e.boolOrNull("wearingTone"), s.wearingTone)
            assertEquals(name, e.boolOrNull("gameMode"), s.gameMode)
            assertEquals(name, e.boolOrNull("multipoint"), s.multipoint)
            assertEquals(name, e.boolOrNull("autoPowerOffEnabled"), s.autoPowerOffEnabled)
            assertEquals(name, e.intOrNull("autoPowerOffMinutes"), s.autoPowerOffMinutes)
            assertEquals(name, e.intOrNull("equalizerPosition"), s.equalizerPosition)
            assertEquals(name, e.intOrNull("touchSensitivity"), s.touchSensitivity)
            val gains = e.optJSONArray("customEqualizerGains")?.let { a -> (0 until a.length()).map { a.getDouble(it).toFloat() } }
            assertEquals(name, gains, s.customEqualizerGains)
            val touch = e.getJSONArray("touch")
            assertEquals(name, touch.length(), s.touch.size)
            for (i in 0 until touch.length()) {
                val t = touch.getJSONObject(i)
                assertEquals(name, TouchAction(t.getInt("both"), t.getInt("one")), s.touch[side(t.getString("side")) to gesture(t.getString("gesture"))])
            }
        }
    }

    @Test
    fun multipointList() {
        for (v in items("multipoint")) {
            val name = v.getString("name")
            val host = v.getString("host")
            var state = MultipointState()
            val packets = v.getJSONArray("packets")
            for (i in 0 until packets.length()) {
                val p = packets.getJSONObject(i)
                val packet = Packet(Direction.Inbound, command(p.getString("command")), Hex.decode(p.getString("body")))
                state = state.applying(packet) { address, _ -> multipointAddressMatches(address, host) } ?: state
            }
            val expect = v.getJSONArray("expect")
            assertEquals(name, expect.length(), state.devices.size)
            state.devices.forEachIndexed { i, d ->
                val e = expect.getJSONObject(i)
                assertEquals(name, e.getString("address"), Hex.encode(d.address))
                assertEquals(name, e.getString("name"), d.name)
                assertEquals(name, e.getBoolean("connected"), d.isConnected)
                assertEquals(name, e.getBoolean("playing"), d.isPlaying)
                assertEquals(name, e.getBoolean("host"), d.isHost)
            }
            assertTrue(name, state.hostKnown)
        }
    }

    @Test
    fun anIncompleteListIsNotShown() {
        val state = MultipointState().applying(Packet(Direction.Inbound, Multipoint.LIST, byteArrayOf(2, 1))) { _, _ -> false }
        assertNotNull(state)
        assertTrue(state!!.devices.isEmpty())
    }

    @Test
    fun theStateCarriesTheSettingsForVerifiedModelsOnly() {
        // Entry 26 (tones, 0b) and entry 25 (auto power off, 60 minutes), with batteries so the state parses.
        val body = Hex.decode("0302050a" + "0402050a" + "1a010b" + "19020103")
        val verified = BudsState().applying(Packet(Direction.Inbound, Command.RequestState, body), DeviceProfile.LibertyBuds2)
        assertEquals(true, verified?.settings?.tapTone)
        assertEquals(60, verified?.settings?.autoPowerOffMinutes)
    }
}
