// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.LiveUpdatePolicy
import io.github.micheledg.openbuds.model.TileBehaviour
import io.github.micheledg.openbuds.settings.Settings

class SettingsActions(
    val back: () -> Unit = {},
    val setPresence: (Boolean) -> Unit = {},
    val change: ((Settings) -> Settings) -> Unit = {},
    val openLiveUpdateSettings: () -> Unit = {},
    val openMediaAccess: () -> Unit = {},
)

/** What Settings shows that is not a stored preference. */
data class SystemStatus(
    val presenceSupported: Boolean = true,
    val presenceSetUp: Boolean = false,
    val canPromote: Boolean = true,
    val mediaAccess: Boolean = true,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(settings: Settings, system: SystemStatus, actions: SettingsActions, modifier: Modifier = Modifier) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = actions.back) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Group(R.string.settings_connection) {
                    SwitchRow(
                        R.drawable.ic_bluetooth, R.string.setting_presence, R.string.setting_presence_summary,
                        checked = system.presenceSetUp, enabled = system.presenceSupported, onChange = actions.setPresence,
                    )
                    SwitchRow(
                        R.drawable.ic_earbuds, R.string.setting_sheet,
                        if (system.presenceSetUp) R.string.setting_sheet_summary else R.string.setting_sheet_needs_presence,
                        checked = settings.connectSheet, enabled = true,
                    ) { on -> actions.change { it.copy(connectSheet = on) } }
                }
            }
            item {
                Group(R.string.settings_notification, icon = R.drawable.ic_notifications) {
                    Column(Modifier.selectableGroup()) {
                        RadioRow(R.string.live_off, R.string.live_off_summary, settings.liveUpdates == LiveUpdatePolicy.Off) {
                            actions.change { it.copy(liveUpdates = LiveUpdatePolicy.Off) }
                        }
                        RadioRow(R.string.live_charging, R.string.live_charging_summary, settings.liveUpdates == LiveUpdatePolicy.WhileCharging) {
                            actions.change { it.copy(liveUpdates = LiveUpdatePolicy.WhileCharging) }
                        }
                        RadioRow(R.string.live_connected, R.string.live_connected_summary, settings.liveUpdates == LiveUpdatePolicy.WhileConnected) {
                            actions.change { it.copy(liveUpdates = LiveUpdatePolicy.WhileConnected) }
                        }
                    }
                    if (!system.canPromote && settings.liveUpdates != LiveUpdatePolicy.Off) {
                        Text(
                            stringResource(R.string.live_updates_off_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        TextButton(onClick = actions.openLiveUpdateSettings, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(stringResource(R.string.live_updates_open_settings))
                        }
                    }
                }
            }
            item {
                Group(R.string.settings_tile, icon = R.drawable.ic_tile) {
                    Column(Modifier.selectableGroup()) {
                        RadioRow(R.string.tile_cycle, R.string.tile_cycle_summary, settings.tileBehaviour == TileBehaviour.CycleAll) {
                            actions.change { it.copy(tileBehaviour = TileBehaviour.CycleAll) }
                        }
                        RadioRow(
                            R.string.tile_toggle, R.string.tile_toggle_summary,
                            settings.tileBehaviour == TileBehaviour.ToggleNoiseCancelingTransparency,
                        ) { actions.change { it.copy(tileBehaviour = TileBehaviour.ToggleNoiseCancelingTransparency) } }
                    }
                }
            }
            item {
                Group(R.string.settings_calls) {
                    SwitchRow(
                        R.drawable.ic_mode_transparency, R.string.setting_calls, R.string.setting_calls_summary,
                        checked = settings.transparencyDuringCalls, enabled = true,
                    ) { on -> actions.change { it.copy(transparencyDuringCalls = on) } }
                    SwitchRow(
                        R.drawable.ic_pause, R.string.setting_pause_media, R.string.setting_pause_media_summary,
                        checked = settings.pauseMediaOnMic, enabled = settings.transparencyDuringCalls,
                    ) { on -> actions.change { it.copy(pauseMediaOnMic = on) } }
                }
            }
            item {
                Group(R.string.settings_case) {
                    SwitchRow(
                        R.drawable.ic_play, R.string.setting_resume_from_case, R.string.setting_resume_from_case_summary,
                        checked = settings.resumeFromCase, enabled = true,
                    ) { on -> actions.change { it.copy(resumeFromCase = on) } }
                    if (!system.mediaAccess && (settings.resumeFromCase || (settings.transparencyDuringCalls && settings.pauseMediaOnMic))) {
                        Text(
                            stringResource(R.string.media_access_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        TextButton(onClick = actions.openMediaAccess, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(stringResource(R.string.media_access_open))
                        }
                    }
                }
            }
        }
    }
}

/**
 * A titled group in the Android 16 Settings style: the header in the primary
 * colour (with an optional icon), then the rows on a rounded surface.
 */
@Composable
private fun Group(@StringRes title: Int, @DrawableRes icon: Int? = null, content: @Composable () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp, top = 8.dp)) {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
        }
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

/** The setting's symbol in a tonal circle, as Android 16 Settings rows show it. */
@Composable
private fun RowIcon(@DrawableRes icon: Int, enabled: Boolean = true, shape: Shape = CircleShape) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (enabled) 1f else 0.38f), shape),
    ) {
        Icon(
            painterResource(icon), null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = if (enabled) 1f else 0.38f),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SwitchRow(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes summary: Int,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        leadingContent = { RowIcon(icon, enabled) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

@Composable
private fun RadioRow(@StringRes title: Int, @StringRes summary: Int, selected: Boolean, onSelect: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
    )
}
