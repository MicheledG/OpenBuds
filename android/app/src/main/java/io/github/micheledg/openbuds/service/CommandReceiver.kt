// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.micheledg.openbuds.protocol.ListeningMode

/**
 * Notification and widget actions. The control channel lives in this process
 * while the earbuds are connected, so a broadcast reaches it without starting
 * a service.
 */
class CommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        BudsController.init(context)
        when (intent.action) {
            ACTION_SET_MODE -> intent.getStringExtra(EXTRA_MODE)
                ?.let { name -> ListeningMode.entries.firstOrNull { it.name == name } }
                ?.let(BudsController::setMode)
            ACTION_CYCLE_MODE -> BudsController.cycleMode()
            ACTION_SET_LEVEL -> BudsController.setLevel(intent.getIntExtra(EXTRA_LEVEL, 0))
            ACTION_DISMISSED -> StatusNotifier.onDismissed(context)
            // Lets another device take the controls; audio keeps playing.
            ACTION_DISCONNECT -> BudsController.giveControl()
        }
    }

    companion object {
        const val ACTION_SET_MODE = "io.github.micheledg.openbuds.SET_MODE"
        const val ACTION_CYCLE_MODE = "io.github.micheledg.openbuds.CYCLE_MODE"
        const val ACTION_SET_LEVEL = "io.github.micheledg.openbuds.SET_LEVEL"
        const val ACTION_DISMISSED = "io.github.micheledg.openbuds.STATUS_DISMISSED"
        const val ACTION_DISCONNECT = "io.github.micheledg.openbuds.DISCONNECT"
        const val EXTRA_MODE = "mode"
        const val EXTRA_LEVEL = "level"

        fun intent(context: Context, action: String, extras: Intent.() -> Unit = {}): Intent =
            Intent(context, CommandReceiver::class.java).setAction(action).apply(extras)

        fun pending(context: Context, requestCode: Int, action: String, extras: Intent.() -> Unit = {}): PendingIntent =
            PendingIntent.getBroadcast(
                context, requestCode, intent(context, action, extras),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        fun setModePending(context: Context, mode: ListeningMode): PendingIntent =
            pending(context, 100 + mode.ordinal, ACTION_SET_MODE) { putExtra(EXTRA_MODE, mode.name) }
    }
}
