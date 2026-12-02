// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsService
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.Format
import io.github.micheledg.openbuds.service.LinkStatus
import io.github.micheledg.openbuds.ui.MainActivity

class BudsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val snapshot by BudsRepository.snapshot.collectAsState()
            GlanceTheme { Content(context, snapshot) }
        }
    }

    @Composable
    private fun Content(context: Context, snapshot: BudsSnapshot) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(20.dp)
                .padding(12.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                context.getString(R.string.device_name),
                style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, color = GlanceTheme.colors.onSurface),
            )
            Spacer(GlanceModifier.height(6.dp))
            val state = snapshot.state
            if (snapshot.status == LinkStatus.Connected && state != null) {
                Row(modifier = GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Cell(context.getString(R.string.left), Format.battery(state.left))
                    Cell(context.getString(R.string.right), Format.battery(state.right))
                    Cell(context.getString(R.string.case_label), Format.battery(state.case))
                }
                val mode = state.listeningMode
                if (mode != null) {
                    Spacer(GlanceModifier.height(6.dp))
                    val level = state.noiseCancelingLevel?.takeIf { mode == ListeningMode.NoiseCanceling }
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (WritePolicy.canSetMode(state)) {
                            Button(context.getString(Format.modeLabel(mode)), onClick = actionRunCallback<CycleModeAction>())
                        } else {
                            Text(
                                context.getString(Format.modeLabel(mode)),
                                style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                                modifier = GlanceModifier.padding(horizontal = 6.dp),
                            )
                        }
                        if (level != null) {
                            val canSetLevel = WritePolicy.canSetLevel(state)
                            if (canSetLevel && level > 1) {
                                Button("−", onClick = actionRunCallback<SetLevelAction>(actionParametersOf(SetLevelAction.level to level - 1)))
                            }
                            Text(
                                context.getString(R.string.anc_short, level),
                                style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurface),
                                modifier = GlanceModifier.padding(horizontal = 6.dp),
                            )
                            if (canSetLevel && level < 5) {
                                Button("+", onClick = actionRunCallback<SetLevelAction>(actionParametersOf(SetLevelAction.level to level + 1)))
                            }
                        }
                    }
                }
            } else {
                Text(
                    Format.summary(context, snapshot),
                    style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                )
                Spacer(GlanceModifier.height(6.dp))
                Button(context.getString(R.string.action_connect), onClick = actionRunCallback<RefreshAction>())
            }
        }
    }

    @Composable
    private fun Cell(label: String, value: String) {
        Column(modifier = GlanceModifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface))
            Text(label, style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
        }
    }

    companion object {
        suspend fun refreshAll(context: Context) = BudsWidget().updateAll(context)
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        BudsService.start(context, BudsService.ACTION_REFRESH)
    }
}

class CycleModeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        BudsService.start(context, BudsService.ACTION_CYCLE_MODE)
    }
}

class SetLevelAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val target = parameters[level]?.takeIf { it in 1..5 } ?: return
        BudsService.start(context, BudsService.ACTION_SET_LEVEL) { putExtra(BudsService.EXTRA_LEVEL, target) }
    }

    companion object {
        val level = ActionParameters.Key<Int>("level")
    }
}

class BudsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BudsWidget()
}
