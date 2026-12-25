// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsController
import io.github.micheledg.openbuds.service.BudsRepository

/**
 * The listening modes on the app icon's long press. It sets the mode and shows nothing when the
 * earbuds are at hand; otherwise the quick view opens to show the connection as it goes.
 */
class ModeShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = ListeningMode.entries.firstOrNull { it.name == intent?.getStringExtra(EXTRA_MODE) }
        if (mode != null) {
            BudsController.init(this)
            val snapshot = BudsRepository.snapshot.value
            if (!BudsController.hasBluetoothPermission(this)) {
                // Only the app screen can ask for it.
                startActivity(Intent(this, MainActivity::class.java))
            } else {
                BudsController.setMode(mode)
                if (!DevicePresence.of(snapshot).isConnected || !WritePolicy.canSetMode(snapshot.state)) {
                    startActivity(Intent(this, QuickViewActivity::class.java).setAction(TileService.ACTION_QS_TILE_PREFERENCES))
                }
            }
        }
        finish()
    }

    companion object {
        const val EXTRA_MODE = "mode"
    }
}
