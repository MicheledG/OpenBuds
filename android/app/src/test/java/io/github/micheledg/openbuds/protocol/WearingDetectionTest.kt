// SPDX-License-Identifier: GPL-3.0-or-later
// Wearing detection ("Pause when removed") on the Liberty Buds 2: written with
// 01 81, read from state entry 27 byte 1 or with 41 08 08
// (docs/research/probe-plan.md, steps 2c and 2d).
package io.github.micheledg.openbuds.protocol

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WearingDetectionTest {
    private val state = BudsState(wearingDetection = true)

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
        assertFalse("no switch before the earbuds are connected", WritePolicy.canSetWearingDetection(null))
        assertFalse("no switch before the earbuds report it", WritePolicy.canSetWearingDetection(BudsState()))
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
    fun entry27Byte1IsTheSetting() {
        assertEquals(true, BudsState.fromStateBody(Hex.decode("1b050801000000"))!!.wearingDetection)
        assertEquals(false, BudsState.fromStateBody(Hex.decode("1b050800000000"))!!.wearingDetection)
        assertNull(BudsState.fromStateBody(Hex.decode("1b050802000000"))!!.wearingDetection)
        assertNull("entry 58 is not the setting", BudsState.fromStateBody(Hex.decode("3a0102"))!!.wearingDetection)
    }

    @Test
    fun onlyTheVerifiedModelReadsIt() {
        val packet = Packet(Direction.Inbound, Command.RequestState, Hex.decode("03020164040201642401002501021b050801000000"))
        assertEquals(true, BudsState().applying(packet, DeviceProfile.LibertyBuds2)?.wearingDetection)
        assertNull(BudsState().applying(packet, DeviceProfile.unknown())?.wearingDetection)
        assertNull(BudsState().applying(packet, DeviceCatalog.profile("A3955")!!)?.wearingDetection)
    }

    @Test
    fun queryAnswerFillsInWhenTheStateLacksEntry27() {
        assertEquals("08ee00000041080b000852", Hex.encode(WritePolicy.wearingDetectionQueryPacket().bytes()))
        assertTrue(WritePolicy.allows(WritePolicy.wearingDetectionQueryPacket(), DeviceProfile.LibertyBuds2))
        assertFalse(WritePolicy.allows(WritePolicy.wearingDetectionQueryPacket(), DeviceProfile.unknown()))
        val answer = Packet(Direction.Inbound, Command.WearingDetectionQuery, byteArrayOf(0x08, 0x00))
        val afterAnswer = BudsState().applying(answer, DeviceProfile.LibertyBuds2)!!
        assertEquals(false, afterAnswer.wearingDetection)
        assertNull(BudsState().applying(answer, DeviceProfile.unknown()))
        assertNull(BudsState().applying(Packet(Direction.Inbound, Command.WearingDetectionQuery, byteArrayOf(0x00, 0x01)), DeviceProfile.LibertyBuds2))
        // A later state without entry 27 keeps the answer; one with it wins.
        val without = Packet(Direction.Inbound, Command.RequestState, Hex.decode("03020164"))
        assertEquals(false, afterAnswer.applying(without, DeviceProfile.LibertyBuds2)?.wearingDetection)
        val with = Packet(Direction.Inbound, Command.RequestState, Hex.decode("030201641b050801000000"))
        assertEquals(true, afterAnswer.applying(with, DeviceProfile.LibertyBuds2)?.wearingDetection)
    }
}
