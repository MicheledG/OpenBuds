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
import io.github.micheledg.openbuds.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Quick Settings tile. The label is the listening mode, the subtitle the
 * battery, the icon the mode. A tap cycles the mode (or toggles noise
 * cancelling and transparency, per Settings); when the earbuds are not
 * connected it connects. A long press opens the quick view (the activity
 * declares ACTION_QS_TILE_PREFERENCES).
 *
 * A normal tile, on purpose: the system starts it listening each time the
 * shade opens, which is when someone looks at the earbuds. Then it reads them
 * (taking the controls when free, as the app screen does) and renders every
 * change while the shade stays open. An active tile would update with the
 * shade closed, which nobody sees, but would not hear the shade open.
 * See adr/0021-tile-reads-the-earbuds-when-the-shade-opens.md. It keeps no
 * value of its own.
 */
class ListeningModeTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sync = TileSync(scope) { render(it) }
    private var looking = false
    /** What the tile was last given. */
    private var shown: TileLook? = null

    override fun onTileAdded() {
        super.onTileAdded()
        AppSettings.setTileAdded(this, true)
    }

    override fun onTileRemoved() {
        AppSettings.setTileAdded(this, false)
        super.onTileRemoved()
    }

    override fun onStartListening() {
        super.onStartListening()
        // Also for a tile that was there before the app kept track.
        AppSettings.setTileAdded(this, true)
        BudsController.init(this)
        sync.start(BudsRepository.snapshot) { TileLook.of(this, it) }
        if (!looking) {
            looking = true
            BudsController.tileLookStarted(this)
        }
    }

    override fun onStopListening() {
        sync.stop()
        endLook()
        super.onStopListening()
    }

    override fun onDestroy() {
        endLook()
        scope.cancel()
        super.onDestroy()
    }

    private fun endLook() {
        if (!looking) return
        looking = false
        BudsController.tileLookEnded(this)
    }

    override fun onClick() {
        super.onClick()
        val snapshot = BudsRepository.snapshot.value
        if (DevicePresence.of(snapshot).isConnected && WritePolicy.canSetMode(snapshot.state)) {
            BudsController.cycleMode()
        } else {
            BudsController.connectOrRefresh(this)
        }
        render(TileLook.of(this, BudsRepository.snapshot.value))
    }

    private fun render(look: TileLook) {
        val tile = qsTile ?: return
        // Android keeps only a few app tiles ready to answer at once, and each update moves this one
        // further back: nothing is sent for a tile that already shows this.
        if (look == shown && tile.label == look.label && tile.subtitle == look.subtitle && tile.state == look.state) return
        shown = look
        tile.label = look.label
        tile.subtitle = look.subtitle
        tile.state = look.state
        tile.icon = Icon.createWithResource(this, look.icon)
        tile.contentDescription = "${look.label}, ${look.subtitle}"
        tile.stateDescription = look.subtitle
        tile.updateTile()
    }
}

/**
 * Renders the tile from the shared state while it listens: the current value
 * at once, then every change. Kept apart from the service so it can be tested.
 */
class TileSync(private val scope: CoroutineScope, private val render: (TileLook) -> Unit) {
    private var job: Job? = null

    fun start(snapshots: StateFlow<BudsSnapshot>, look: (BudsSnapshot) -> TileLook) {
        job?.cancel()
        job = scope.launch { snapshots.map(look).distinctUntilChanged().collect { render(it) } }
    }

    fun stop() {
        job?.cancel()
        job = null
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
