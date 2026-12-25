// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.settings.AppSettings
import io.github.micheledg.openbuds.tile.ListeningModeTileService

/** Android's own dialogs that put the tile in Quick Settings and a widget on the home screen. */
object HomeScreenShortcuts {
    /** Android 13 and later can offer the tile; it is not offered again once it is there. */
    fun canAddTile(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AppSettings.isTileAdded(context)

    fun addTile(context: Context, onDone: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
            ComponentName(context, ListeningModeTileService::class.java),
            context.getString(R.string.app_name),
            Icon.createWithResource(context, R.drawable.ic_earbuds),
            context.mainExecutor,
        ) { result ->
            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            ) {
                AppSettings.setTileAdded(context, true)
            }
            onDone()
        }
    }

    fun canAddWidget(context: Context): Boolean =
        AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true

    fun addWidget(context: Context, receiver: Class<*>) {
        AppWidgetManager.getInstance(context)?.requestPinAppWidget(ComponentName(context, receiver), null, null)
    }
}
