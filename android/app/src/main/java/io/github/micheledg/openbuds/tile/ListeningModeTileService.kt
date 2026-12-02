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
 * Quick Settings tile. Shows the listening mode and battery; once mode
 * writes are enabled a tap cycles noise cancelling → transparency → off.
 * Until then a tap connects or refreshes.
 */
class ListeningModeTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        update()
    }

    override fun onClick() {
        super.onClick()
        val snapshot = BudsRepository.snapshot.value
        if (WritePolicy.writesEnabled && snapshot.status == LinkStatus.Connected && snapshot.state?.soundModes != null) {
            BudsService.start(this, BudsService.ACTION_CYCLE_MODE)
        } else {
            BudsService.start(this, BudsService.ACTION_REFRESH)
        }
        update()
    }

    private fun update() {
        val tile = qsTile ?: return
        val snapshot = BudsRepository.snapshot.value
        val mode = snapshot.state?.listeningMode.takeIf { snapshot.status == LinkStatus.Connected }
        tile.label = mode?.let { getString(Format.modeLabel(it)) } ?: getString(R.string.device_name)
        tile.subtitle = Format.summary(this, snapshot, includeMode = mode == null)
        tile.state = if (snapshot.status == LinkStatus.Connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
