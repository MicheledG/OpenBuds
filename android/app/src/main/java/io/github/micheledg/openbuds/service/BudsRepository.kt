// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.service

import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.Command
import io.github.micheledg.openbuds.protocol.DeviceCatalog
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.SupportStatus
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.protocol.Packet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class LinkStatus { Disconnected, Connecting, Connected, Failed }

data class BudsSnapshot(
    val status: LinkStatus = LinkStatus.Disconnected,
    val state: BudsState? = null,
    val updatedAt: Long? = null,
    val error: String? = null,
    /** The connected model, detected on connect. */
    val profile: DeviceProfile? = null,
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

    fun setState(state: BudsState) =
        _snapshot.update { it.copy(state = state, updatedAt = System.currentTimeMillis(), status = LinkStatus.Connected, error = null) }

    /** Sets a whole snapshot: previews, screenshot tests and the debug build's demo mode. */
    fun replaceForPreview(snapshot: BudsSnapshot) {
        _snapshot.value = snapshot
    }

    /** Applies a packet from the earbuds. Returns false when the full state should be read. */
    fun apply(packet: Packet): Boolean {
        if (packet.command in BudsState.refreshTriggers) return false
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
