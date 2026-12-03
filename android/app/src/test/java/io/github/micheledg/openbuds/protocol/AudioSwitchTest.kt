// SPDX-License-Identifier: GPL-3.0-or-later
// The switch sequences, as on macOS. See adr/0014-switch-audio-and-disconnect-this-device.md.
package io.github.micheledg.openbuds.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSwitchTest {
    // Fake addresses.
    private val host = byteArrayOf(0x00, 0x11, 0x22, 0x33, 0x44, 0x55)
    private val phone = byteArrayOf(0x66, 0x77, 0x88.toByte(), 0x99.toByte(), 0xAA.toByte(), 0xBB.toByte())

    @Test
    fun sequences() {
        assertEquals(listOf(AudioSwitch.Step.Send(SettingsWrite.Connect(phone))), AudioSwitch.steps(AudioSwitch.Method.Reconnect, host, phone))
        assertEquals(
            listOf(AudioSwitch.Step.Send(SettingsWrite.Disconnect(phone)), AudioSwitch.Step.Wait(3_000), AudioSwitch.Step.Send(SettingsWrite.Connect(phone))),
            AudioSwitch.steps(AudioSwitch.Method.BounceOther, host, phone),
        )
        assertEquals(AudioSwitch.Step.Send(SettingsWrite.Disconnect(host)), AudioSwitch.steps(AudioSwitch.Method.DropSelf, host, phone).first())
    }

    @Test
    fun everyWriteIsAllowedOnTheLibertyBuds2() {
        for (method in AudioSwitch.Method.entries) {
            AudioSwitch.steps(method, host, phone).filterIsInstance<AudioSwitch.Step.Send>().forEach {
                assertTrue(method.probeName, WritePolicy.allows(it.write.packet(), DeviceProfile.LibertyBuds2))
            }
        }
    }

    @Test
    fun noSwitchWhileTheHostIsUnknown() {
        assertNull(AudioSwitch.target(MultipointState()))
        assertNull(AudioSwitch.APP_METHOD)
    }
}
