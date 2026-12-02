// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsService
import io.github.micheledg.openbuds.service.Format
import io.github.micheledg.openbuds.service.LinkStatus

/**
 * Quick Settings tile. Shows battery; once mode writes are confirmed a tap
 * cycles noise cancelling → transparency → off. Until then a tap connects
 * or refreshes.
 */
class ListeningModeTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        update()
    }

    override fun onClick() {
        super.onClick()
        if (!WritePolicy.WRITES_ENABLED || BudsRepository.snapshot.value.status != LinkStatus.Connected) {
            BudsService.start(this, BudsService.ACTION_REFRESH)
        }
        update()
    }

    private fun update() {
        val tile = qsTile ?: return
        val snapshot = BudsRepository.snapshot.value
        tile.label = getString(R.string.device_name)
        tile.subtitle = Format.summary(this, snapshot)
        tile.state = if (snapshot.status == LinkStatus.Connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
