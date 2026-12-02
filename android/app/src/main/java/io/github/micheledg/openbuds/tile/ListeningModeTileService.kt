// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.tile

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsController
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.Format

/**
 * Quick Settings tile. The label is the listening mode, the subtitle the
 * battery, the icon the mode. A tap cycles the mode (or toggles noise
 * cancelling and transparency, per Settings); when the earbuds are not
 * connected it connects. A long press opens the app's settings (the activity
 * declares ACTION_QS_TILE_PREFERENCES).
 */
class ListeningModeTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        BudsController.init(this)
        BudsController.refreshIfStale()
        update()
    }

    override fun onClick() {
        super.onClick()
        val snapshot = BudsRepository.snapshot.value
        if (DevicePresence.of(snapshot).isConnected && WritePolicy.canSetMode(snapshot.state)) {
            BudsController.cycleMode()
        } else {
            BudsController.connectOrRefresh(this)
        }
        update()
    }

    private fun update() {
        val tile = qsTile ?: return
        val look = TileLook.of(this, BudsRepository.snapshot.value)
        tile.label = look.label
        tile.subtitle = look.subtitle
        tile.state = look.state
        tile.icon = Icon.createWithResource(this, look.icon)
        tile.contentDescription = "${look.label}, ${look.subtitle}"
        tile.stateDescription = look.subtitle
        tile.updateTile()
    }
}

/** What the tile shows for a snapshot, kept apart so it can be tested. */
data class TileLook(val label: String, val subtitle: String, val state: Int, val icon: Int) {
    companion object {
        fun of(context: android.content.Context, snapshot: BudsSnapshot): TileLook {
            val presence = DevicePresence.of(snapshot)
            val mode = snapshot.state?.listeningMode.takeIf { presence.isConnected }
            val label = mode?.let { context.getString(Format.modeLabel(it)) } ?: Format.deviceName(context, snapshot.profile)
            val subtitle = if (presence.isConnected) {
                tileBattery(context, snapshot)
            } else {
                Format.summary(context, snapshot)
            }
            val state = when {
                !presence.isConnected -> Tile.STATE_INACTIVE
                mode == ListeningMode.Normal -> Tile.STATE_INACTIVE
                else -> Tile.STATE_ACTIVE
            }
            val icon = mode?.let(Format::modeIcon) ?: Format.presenceIcon(presence)
            return TileLook(label, subtitle, state, icon)
        }

        /** Short enough for the tile: the lower bud level and the case. */
        private fun tileBattery(context: android.content.Context, snapshot: BudsSnapshot): String {
            val state = snapshot.state ?: return context.getString(R.string.status_reading)
            val buds = listOfNotNull(state.left?.percent, state.right?.percent).minOrNull()
            val case = state.case?.percent
            return when {
                buds != null && case != null -> context.getString(R.string.tile_battery, buds, case)
                buds != null -> "$buds%"
                case != null -> context.getString(R.string.tile_case_only, case)
                else -> context.getString(Format.presenceLabel(DevicePresence.of(snapshot)))
            }
        }
    }
}
