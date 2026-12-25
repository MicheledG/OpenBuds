// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.service

import io.github.micheledg.openbuds.model.ControlSession
import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.Command
import io.github.micheledg.openbuds.protocol.DeviceCatalog
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.FindTarget
import io.github.micheledg.openbuds.protocol.MultipointState
import io.github.micheledg.openbuds.protocol.SettingsWrite
import io.github.micheledg.openbuds.protocol.SupportStatus
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.protocol.Packet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * [AudioOnly]: the earbuds' audio link is up and another device holds the
 * control channel (the earbuds serve one at a time): a good state, not an
 * error. [Connected]: the audio link is up and the controls are here or free;
 * the channel is open only while something here uses it
 * (adr/0025-controls-follow-the-device-in-use.md).
 */
enum class LinkStatus { Disconnected, Connecting, Connected, AudioOnly, Failed }

data class BudsSnapshot(
    val status: LinkStatus = LinkStatus.Disconnected,
    val state: BudsState? = null,
    val updatedAt: Long? = null,
    val error: String? = null,
    /** The connected model, detected on connect. */
    val profile: DeviceProfile? = null,
    /** The earbuds' remembered devices, identified by address (in memory only, never shown or logged). */
    val devices: MultipointState = MultipointState(),
    /** The buds playing the find sound, while it plays. */
    val finding: FindTarget? = null,
    /**
     * The one overall level Android reads over standard Bluetooth (hands-free
     * battery indicator), whoever has the controls. Shown only in [LinkStatus.AudioOnly].
     */
    val audioBattery: Int? = null,
    /** The other connected device from the last device list read here, when exactly one (in memory only). */
    val otherDevice: String? = null,
    /** The user's "Take control here" is running. */
    val takingControl: Boolean = false,
    /** The user asked and the earbuds still refused. */
    val stillElsewhere: Boolean = false,
    /** Refused for longer than another device keeps the controls: maybe a stuck link. */
    val looksStuck: Boolean = false,
    /** The controls are being taken, or asked for again until the other device lets go. */
    val waitingForControls: Boolean = false,
    /** The control channel is open on this phone. */
    val controlsHere: Boolean = false,
    /** The user gave the controls to the other device and has not taken them back. */
    val handedOff: Boolean = false,
)

/** The latest earbud state, shared by the service, the tile, the widget and the app screen. */
object BudsRepository {
    private val _snapshot = MutableStateFlow(BudsSnapshot())
    val snapshot: StateFlow<BudsSnapshot> = _snapshot.asStateFlow()

    fun setStatus(status: LinkStatus, error: String? = null) =
        _snapshot.update { it.copy(status = status, error = error) }

    /** Sets the connected model; the write policy follows it. */
    fun setProfile(profile: DeviceProfile) {
        WritePolicy.connectedProfile = profile
        _snapshot.update { it.copy(profile = profile) }
    }

    /** Tells this phone's own entry in the device list apart; set on connect. */
    @Volatile var isHost: (ByteArray, String) -> Boolean = { _, _ -> false }

    fun setAudioBattery(percent: Int?) = _snapshot.update { it.copy(audioBattery = percent) }

    fun setFinding(target: FindTarget?) = _snapshot.update { it.copy(finding = target) }

    fun setControl(otherDevice: String?, session: ControlSession, here: Boolean, waiting: Boolean) =
        _snapshot.update {
            it.copy(
                otherDevice = otherDevice,
                takingControl = session.takingControl,
                stillElsewhere = session.refusedAfterUserAsked,
                looksStuck = session.looksStuck,
                waitingForControls = waiting,
                controlsHere = here,
                handedOff = session.handedOff,
            )
        }

    /** Another device has the controls: no values from here are live. */
    fun clearState() = _snapshot.update { it.copy(state = null, updatedAt = null) }

    /** Forgets the device list and the find sound when the link closes. */
    fun clearDevices() = _snapshot.update { it.copy(devices = MultipointState(), finding = null) }

    fun setState(state: BudsState) =
        _snapshot.update { it.copy(state = state, updatedAt = System.currentTimeMillis(), status = LinkStatus.Connected, error = null) }

    /** Sets a whole snapshot: previews, screenshot tests and the debug build's demo mode. */
    fun replaceForPreview(snapshot: BudsSnapshot) {
        _snapshot.value = snapshot
    }

    /** Applies a packet from the earbuds. Returns false when the full state should be read. */
    fun apply(packet: Packet): Boolean {
        if (packet.command in BudsState.refreshTriggers) return false
        if (packet.command.group == 0x0B) {
            packet.takeIf { it.body.isNotEmpty() && !it.command.isWrite }?.let { p ->
                _snapshot.update { s -> s.devices.applying(p, isHost)?.let { s.copy(devices = it) } ?: s }
            }
            return true
        }
        // The empty acknowledgement of a settings write; the state read back afterwards is what shows.
        if (packet.command in SettingsWrite.ACKNOWLEDGED && packet.body.isEmpty()) return true
        if (packet.command == Command.RequestState && _snapshot.value.profile?.support == SupportStatus.Unknown) {
            // Last detection step: the model digits a serial number starts with. Only the digits are read.
            BudsState.modelDigits(packet.body)?.let(DeviceCatalog::profileForSerial)?.let(::setProfile)
        }
        val profile = _snapshot.value.profile ?: DeviceProfile.unknown()
        val current = _snapshot.value.state
        val next = when {
            current != null -> current.applying(packet, profile)
            packet.command == Command.RequestState -> BudsState().applying(packet, profile)
            else -> return false
        }
        next?.let(::setState)
        return true
    }
}
