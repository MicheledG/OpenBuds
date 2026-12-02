// SPDX-License-Identifier: GPL-3.0-or-later
// The wearing detection ("Pause when removed") write: on for the Liberty Buds 2
// after the field test (docs/research/probe-plan.md, step 2c), write-only
// because the earbuds do not report the setting.
package io.github.micheledg.openbuds.protocol

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearingDetectionTest {
    private val state = BudsState(wearingDetectionByte = 2)

    @After
    fun reset() {
        WritePolicy.fieldTestOverride = false
        WritePolicy.untestedControlsEnabled = emptySet()
        WritePolicy.connectedProfile = DeviceProfile.LibertyBuds2
    }

    @Test
    fun packetShape() {
        assertEquals("08ee00000001810b000083", Hex.encode(WritePolicy.wearingDetectionPacket(false).bytes()))
        assertEquals("08ee00000001810b000184", Hex.encode(WritePolicy.wearingDetectionPacket(true).bytes()))
    }

    @Test
    fun onForTheLibertyBuds2AfterTheFieldTest() {
        assertTrue(WritePolicy.WEARING_WRITES_ENABLED_BY_DEFAULT)
        assertTrue(WritePolicy.canSetWearingDetection(state))
        assertTrue(WritePolicy.allows(WritePolicy.wearingDetectionPacket(false), DeviceProfile.LibertyBuds2))
        assertTrue(WritePolicy.allows(WritePolicy.wearingDetectionPacket(true), DeviceProfile.LibertyBuds2))
    }

    @Test
    fun onlyWellFormedPacketsWhenConnected() {
        assertFalse("no buttons before the earbuds are connected", WritePolicy.canSetWearingDetection(null))
        assertTrue(WritePolicy.allows(WritePolicy.wearingDetectionPacket(2), DeviceProfile.LibertyBuds2))
        assertFalse(WritePolicy.allows(WritePolicy.wearingDetectionPacket(3), DeviceProfile.LibertyBuds2))
        assertFalse(WritePolicy.allows(Packet(Direction.Outbound, Command.SetWearingDetection, byteArrayOf(0, 0)), DeviceProfile.LibertyBuds2))
    }

    @Test
    fun neverForUnverifiedOrUnknownModels() {
        WritePolicy.fieldTestOverride = true
        val p40i = DeviceCatalog.profile("A3955")!!
        WritePolicy.untestedControlsEnabled = setOf(p40i.modelCode)
        for (profile in listOf(p40i, DeviceProfile.unknown())) {
            assertFalse(WritePolicy.canSetWearingDetection(state, profile))
            assertFalse(WritePolicy.allows(WritePolicy.wearingDetectionPacket(true), profile))
        }
    }

    @Test
    fun entry58KeepsTheRawByteOnly() {
        // Entry 58 does not follow the setting, so the state never claims a value for it.
        val decoded = BudsState.fromStateBody(Hex.decode("3a0102"))!!
        assertEquals(2, decoded.wearingDetectionByte)
    }
}
