// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.service

import io.github.micheledg.openbuds.protocol.BudsState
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
)

/** The latest earbud state, shared by the service, the tile, the widget and the app screen. */
object BudsRepository {
    private val _snapshot = MutableStateFlow(BudsSnapshot())
    val snapshot: StateFlow<BudsSnapshot> = _snapshot.asStateFlow()

    fun setStatus(status: LinkStatus, error: String? = null) =
        _snapshot.update { it.copy(status = status, error = error) }

    fun setState(state: BudsState) =
        _snapshot.update { it.copy(state = state, updatedAt = System.currentTimeMillis(), status = LinkStatus.Connected, error = null) }
}
