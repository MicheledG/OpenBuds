// SPDX-License-Identifier: GPL-3.0-or-later
// Debug builds only. Puts a sample state on every surface, for emulator screenshots:
//   adb shell am broadcast -a io.github.micheledg.openbuds.DEMO -p io.github.micheledg.openbuds.debug --es state both [--ez sheet true]
package io.github.micheledg.openbuds.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.micheledg.openbuds.service.BudsController
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.ui.ConnectSheetActivity
import io.github.micheledg.openbuds.ui.Samples

class DemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        BudsController.init(context)
        val snapshot = Samples.all[intent.getStringExtra("state") ?: "both"] ?: return
        BudsRepository.replaceForPreview(snapshot)
        if (intent.getBooleanExtra("sheet", false)) {
            context.startActivity(Intent(context, ConnectSheetActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
