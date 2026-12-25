// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.TopAppBar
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
import io.github.micheledg.openbuds.settings.CheckResult
import io.github.micheledg.openbuds.settings.Settings
import io.github.micheledg.openbuds.settings.UpdateState
import io.github.micheledg.openbuds.widget.BudsWidgetReceiver
import io.github.micheledg.openbuds.widget.SmallBudsWidgetReceiver

class SettingsActions(
    val back: () -> Unit = {},
    val setPresence: (Boolean) -> Unit = {},
    val change: ((Settings) -> Settings) -> Unit = {},
    val openLiveUpdateSettings: () -> Unit = {},
    val checkForUpdates: () -> Unit = {},
    /** Opens a URL in the browser: the update's APK download. */
    val openUrl: (String) -> Unit = {},
    val installUpdate: () -> Unit = {},
    val setAutoInstall: (Boolean) -> Unit = {},
    val addTile: () -> Unit = {},
    val addWidget: (Class<*>) -> Unit = {},
)

/** What Settings shows that is not a stored preference. */
data class SystemStatus(
    val bluetoothAllowed: Boolean = true,
    val presenceSupported: Boolean = true,
    val presenceSetUp: Boolean = false,
    val canPromote: Boolean = true,
    val canAddTile: Boolean = false,
    val canAddWidget: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    settings: Settings,
    system: SystemStatus,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
    updates: UpdateState = UpdateState(),
) {
    val low = isLow()
    val scroll = if (low) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // With the app closed nothing else keeps it running to follow calls and playback.
    val needsPresence = system.presenceSupported && !system.presenceSetUp
    Scaffold(
        modifier = modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            val title = @Composable { Text(stringResource(R.string.settings)) }
            val back = @Composable {
                IconButton(onClick = actions.back) {
                    Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                }
            }
            if (low) {
                TopAppBar(title = title, navigationIcon = back, scrollBehavior = scroll)
            } else {
                LargeFlexibleTopAppBar(title = title, navigationIcon = back, scrollBehavior = scroll)
            }
        },
    ) { padding ->
        val side = sideMargin()
        LazyColumn(
            contentPadding = PaddingValues(start = side, end = side, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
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
                        if (system.presenceSetUp) null else R.string.setting_sheet_needs_presence,
                        checked = settings.connectSheet && system.presenceSetUp, enabled = system.presenceSetUp,
                    ) { on -> actions.change { it.copy(connectSheet = on) } }
                }
            }
            item {
                Group(R.string.settings_notification) {
                    Column(Modifier.selectableGroup()) {
                        RadioRow(R.string.live_off, R.string.live_off_summary, settings.liveUpdates == LiveUpdatePolicy.Off) {
                            actions.change { it.copy(liveUpdates = LiveUpdatePolicy.Off) }
                        }
                        RadioRow(R.string.live_charging, null, settings.liveUpdates == LiveUpdatePolicy.WhileCharging) {
                            actions.change { it.copy(liveUpdates = LiveUpdatePolicy.WhileCharging) }
                        }
                        RadioRow(R.string.live_connected, null, settings.liveUpdates == LiveUpdatePolicy.WhileConnected) {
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
                Group(R.string.settings_tile) {
                    Column(Modifier.selectableGroup()) {
                        RadioRow(R.string.tile_cycle, null, settings.tileBehaviour == TileBehaviour.CycleAll) {
                            actions.change { it.copy(tileBehaviour = TileBehaviour.CycleAll) }
                        }
                        RadioRow(
                            R.string.tile_toggle, null,
                            settings.tileBehaviour == TileBehaviour.ToggleNoiseCancelingTransparency,
                        ) { actions.change { it.copy(tileBehaviour = TileBehaviour.ToggleNoiseCancelingTransparency) } }
                    }
                    if (system.canAddTile) {
                        TextButton(onClick = actions.addTile, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(stringResource(R.string.tile_add))
                        }
                    }
                }
            }
            if (system.canAddWidget) {
                item {
                    Group(R.string.settings_widgets) {
                        AddRow(R.drawable.ic_earbuds_battery, R.string.widget_medium_name) { actions.addWidget(BudsWidgetReceiver::class.java) }
                        AddRow(R.drawable.ic_mode_nc, R.string.widget_small_name) { actions.addWidget(SmallBudsWidgetReceiver::class.java) }
                    }
                }
            }
            item {
                Group(R.string.settings_calls) {
                    SwitchRow(
                        R.drawable.ic_mode_transparency, R.string.setting_calls,
                        if (needsPresence) R.string.setting_sheet_needs_presence else R.string.setting_calls_summary,
                        checked = settings.transparencyDuringCalls, enabled = true,
                    ) { on -> actions.change { it.copy(transparencyDuringCalls = on) } }
                    SwitchRow(
                        R.drawable.ic_pause, R.string.setting_pause_media, null,
                        checked = settings.pauseMediaOnMic, enabled = settings.transparencyDuringCalls,
                    ) { on -> actions.change { it.copy(pauseMediaOnMic = on) } }
                }
            }
            item {
                Group(R.string.settings_case) {
                    SwitchRow(
                        R.drawable.ic_play, R.string.setting_resume_from_case,
                        if (needsPresence) R.string.setting_sheet_needs_presence else R.string.setting_resume_from_case_summary,
                        checked = settings.resumeFromCase, enabled = true,
                    ) { on -> actions.change { it.copy(resumeFromCase = on) } }
                }
            }
            item { UpdatesGroup(updates, actions) }
            item { AboutGroup(updates.installed, actions) }
        }
    }
}

/** Installed and latest version, the last check's result, and the manual check. */
@Composable
private fun UpdatesGroup(updates: UpdateState, actions: SettingsActions) {
    val latest = updates.latest
    val result = when (updates.result) {
        CheckResult.Checking -> stringResource(R.string.update_result_checking)
        CheckResult.UpToDate -> stringResource(R.string.update_result_up_to_date, latest?.version ?: updates.installed)
        CheckResult.Available -> stringResource(R.string.update_result_available, latest?.version.orEmpty())
        CheckResult.RateLimited -> stringResource(R.string.update_result_rate_limited)
        CheckResult.Offline -> stringResource(R.string.update_result_offline)
        CheckResult.None -> latest?.let { stringResource(R.string.update_last_known, it.version) } ?: stringResource(R.string.update_result_none)
    }
    Group(R.string.settings_updates) {
        ListItem(
            headlineContent = { Text(result) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        )
        // Two long labels do not fit one line at a large font size.
        FlowRow(modifier = Modifier.padding(horizontal = 4.dp)) {
            TextButton(onClick = actions.checkForUpdates, enabled = updates.result != CheckResult.Checking) {
                Text(stringResource(R.string.update_check))
            }
            if (latest != null && updates.canInstallInApp) {
                TextButton(onClick = actions.installUpdate, enabled = !updates.installing) {
                    Text(stringResource(R.string.update_now_version, latest.version))
                }
            } else if (latest != null && updates.isAvailable) {
                TextButton(onClick = { actions.openUrl(latest.downloadUrl) }) {
                    Text(stringResource(R.string.update_download_version, latest.version))
                }
            }
        }
        updateProgress(updates.install)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        ListItem(
            headlineContent = { Text(stringResource(R.string.update_auto_title)) },
            supportingContent = { Text(stringResource(R.string.update_auto_summary)) },
            trailingContent = { Switch(checked = updates.autoInstall, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.toggleable(updates.autoInstall, role = Role.Switch, onValueChange = actions.setAutoInstall),
        )
    }
}

/** Version, source code and the non-affiliation note. */
@Composable
private fun AboutGroup(version: String, actions: SettingsActions) {
    val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    Group(R.string.settings_about) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.about_version)) },
            supportingContent = { Text(version.ifEmpty { "?" }) },
            colors = colors,
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.about_source)) },
            colors = colors,
            modifier = Modifier.clickable(role = Role.Button) { actions.openUrl(SOURCE_URL) },
        )
        Text(
            stringResource(R.string.disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        )
    }
}

private const val SOURCE_URL = "https://github.com/MicheledG/OpenBuds"

/**
 * A titled group in the Android 16 Settings style: the header in the primary
 * colour, then the rows on a rounded surface.
 */
@Composable
private fun Group(@StringRes title: Int, content: @Composable () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp, top = 8.dp)) {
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
    @StringRes summary: Int?,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = summary?.let { { Text(stringResource(it)) } },
        leadingContent = { RowIcon(icon, enabled) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

/** A row that adds something, through a dialog of Android's. */
@Composable
private fun AddRow(@DrawableRes icon: Int, @StringRes title: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        leadingContent = { RowIcon(icon) },
        trailingContent = { Icon(painterResource(R.drawable.ic_add), null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.widget_add), role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun RadioRow(@StringRes title: Int, @StringRes summary: Int?, selected: Boolean, onSelect: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = summary?.let { { Text(stringResource(it)) } },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
    )
}
