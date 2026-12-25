// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.micheledg.openbuds.settings.InstallPhase
import io.github.micheledg.openbuds.settings.UpdateState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import io.github.micheledg.openbuds.protocol.SupportStatus
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.BatteryReading
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.model.ControlView
import io.github.micheledg.openbuds.model.StatusAction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.micheledg.openbuds.model.UpdateCheck
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.Format
import io.github.micheledg.openbuds.service.LinkStatus
import io.github.micheledg.openbuds.ui.components.BatteryRow
import io.github.micheledg.openbuds.ui.components.BudsIllustration
import io.github.micheledg.openbuds.ui.components.LevelSlider
import io.github.micheledg.openbuds.ui.components.ModeButtonGroup

class HomeActions(
    val connect: () -> Unit = {},
    /** Without it Android lets the app see no earbuds: [connect] asks for it. */
    val bluetoothAllowed: Boolean = true,
    val setMode: (ListeningMode) -> Unit = {},
    val setLevel: (Int) -> Unit = {},
    val setWearing: (Boolean) -> Unit = {},
    val earbud: EarbudControlActions = EarbudControlActions(),
    /** A verified model, connected, with settings writes enabled. */
    val canChangeSettings: Boolean = false,
    val openSettings: () -> Unit = {},
    /** Opens the system Bluetooth settings: an app cannot drop and reconnect the earbuds' link itself. */
    val reconnectEarbuds: () -> Unit = {},
    /** Opens a URL in the browser: the update's APK download. */
    val openUrl: (String) -> Unit = {},
    /** Hides the update banner for this version. */
    val dismissUpdate: (String) -> Unit = {},
    /** "Update now": download, verify and install in the app. */
    val installUpdate: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    snapshot: BudsSnapshot,
    actions: HomeActions,
    update: UpdateCheck.Latest? = null,
    updateState: UpdateState = UpdateState(),
) {
    val presence = DevicePresence.of(snapshot)
    // One source of truth: every section below reads where the controls are from the snapshot.
    val control = ControlView.of(snapshot)
    val live = control.live
    val low = isLow()
    val wide = isWide()
    val scroll = if (low) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            // One line: a long model name shrinks before it is cut, never wraps.
            val title = @Composable {
                Text(
                    // Before any earbuds are known this is just the app.
                    if (snapshot.profile == null) stringResource(R.string.app_name) else Format.deviceName(LocalContext.current, snapshot.profile),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = LocalTextStyle.current.fontSize),
                )
            }
            // Says where the controls are, as the card below does.
            val subtitle = @Composable { Text(Format.header(LocalContext.current, snapshot, presence)) }
            val buttons: @Composable RowScope.() -> Unit = {
                IconButton(onClick = actions.openSettings) {
                    Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                }
            }
            if (low) {
                TopAppBar(title = title, subtitle = subtitle, actions = buttons, scrollBehavior = scroll)
            } else {
                LargeFlexibleTopAppBar(title = title, subtitle = subtitle, actions = buttons, scrollBehavior = scroll)
            }
        },
    ) { padding ->
        // With nothing to control yet there is nothing to put beside the earbuds.
        val state = snapshot.state
        val beside = wide && (presence.isConnected && state != null || snapshot.profile != null && snapshot.profile.support != SupportStatus.Verified)
        val insets = padding.calculateSides()
        val top = padding.calculateTopPadding() + 8.dp
        val bottom = padding.calculateBottomPadding() + 24.dp
        val side = if (beside) sideMargin(1240.dp) else sideMargin()
        val earbuds: LazyListScope.() -> Unit = {
            if (update != null) item { UpdateBanner(update, updateState, actions) }
            item { Hero(snapshot, presence, actions) }
        }
        val controls: LazyListScope.() -> Unit = {
            if (presence.isConnected && state != null) {
                item {
                    Column {
                        Section(R.string.listening_mode) {
                            ModeButtonGroup(state.listeningMode, live && WritePolicy.canSetMode(state), actions.setMode, modes = Format.modesOf(snapshot.profile))
                        }
                        // The level only exists in noise cancelling: the other modes do not show it.
                        state.noiseCancelingLevel?.let { level ->
                            AnimatedVisibility(
                                visible = state.listeningMode == ListeningMode.NoiseCanceling,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Box(Modifier.padding(top = 12.dp)) {
                                    Section(R.string.anc_level_title) {
                                        LevelSlider(level, live && WritePolicy.canSetLevel(state), actions.setLevel)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Bound to the setting the earbuds report; a change is read back from them.
            val wearing = state?.wearingDetection
            if (presence.isConnected && wearing != null && WritePolicy.canSetWearingDetection(state)) {
                item {
                    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.wearing_title)) },
                            trailingContent = { Switch(checked = wearing, onCheckedChange = null, enabled = live) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier
                                .toggleable(wearing, enabled = live, role = Role.Switch, onValueChange = actions.setWearing)
                                .padding(vertical = 4.dp),
                        )
                    }
                }
            }
            if (presence.isConnected) earbudControlItems(snapshot, actions.canChangeSettings, live, actions.earbud)
            if (snapshot.profile != null && snapshot.profile.support != SupportStatus.Verified) {
                item {
                    Section(R.string.settings_model) { UntestedControlsSetting(snapshot.profile) }
                }
            }
        }
        val column = @Composable { modifier: Modifier, start: Dp, end: Dp, content: LazyListScope.() -> Unit ->
            LazyColumn(
                contentPadding = PaddingValues(start = start, end = end, top = top, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = modifier.fillMaxHeight(),
                content = content,
            )
        }
        if (beside) {
            Row(Modifier.fillMaxSize().padding(insets)) {
                column(Modifier.weight(0.42f), side, 6.dp, earbuds)
                column(Modifier.weight(0.58f), 6.dp, side, controls)
            }
        } else {
            column(Modifier.fillMaxWidth().padding(insets), side, side) {
                earbuds()
                controls()
            }
        }
    }
}

/** The part of the insets beside the content: a camera cutout or navigation bar on a phone on its side. */
@Composable
private fun PaddingValues.calculateSides(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(start = calculateStartPadding(direction), end = calculateEndPadding(direction))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Hero(snapshot: BudsSnapshot, presence: DevicePresence, actions: HomeActions) {
    Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .size(132.dp)
                        .background(
                            if (presence.isConnected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialShapes.Cookie9Sided.toShape(),
                        ),
                )
                BudsIllustration(
                    presence,
                    description = stringResource(Format.presenceLabel(presence)),
                    modifier = Modifier.width(116.dp),
                )
            }
            val state = snapshot.state
            if (presence.isConnected && state != null) {
                Spacer(Modifier.height(12.dp))
                BatteryRow(
                    left = BatteryReading.bud(state.left, presence),
                    right = BatteryReading.bud(state.right, presence),
                    case = BatteryReading.case(state.case),
                    ringSize = 64,
                )
            }
            when (snapshot.status) {
                LinkStatus.Connecting -> {
                    Spacer(Modifier.height(12.dp))
                    LoadingIndicator()
                }
                LinkStatus.AudioOnly -> AudioOnlyPanel(snapshot, actions)
                LinkStatus.Disconnected, LinkStatus.Failed -> {
                    Spacer(Modifier.height(12.dp))
                    snapshot.error?.takeIf { actions.bluetoothAllowed && snapshot.status == LinkStatus.Failed }?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        stringResource(if (actions.bluetoothAllowed) R.string.disconnected_hint else R.string.error_permission),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    // Only actions that do something here: Connect, or Try again after an error.
                    val retry = StatusAction.TryAgain in StatusAction.of(snapshot)
                    Button(onClick = actions.connect, contentPadding = ButtonDefaults.MediumContentPadding, modifier = Modifier.heightIn(min = 56.dp)) {
                        Icon(painterResource(R.drawable.ic_bluetooth), null, Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(
                                when {
                                    !actions.bluetoothAllowed -> R.string.action_allow
                                    retry -> R.string.action_reconnect_controls
                                    else -> R.string.action_connect
                                },
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                LinkStatus.Connected -> if (snapshot.handedOff) HandedOffPanel(snapshot, actions)
            }
        }
    }
}

/** A newer release: version, download, and "Not now" for this version. */
@Composable
private fun UpdateBanner(update: UpdateCheck.Latest, state: UpdateState, actions: HomeActions) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                stringResource(R.string.update_available, update.version),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            updateProgress(state.install)?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { actions.dismissUpdate(update.version) }, enabled = !state.installing) {
                    Text(stringResource(R.string.update_not_now))
                }
                if (update.installable) {
                    TextButton(onClick = actions.installUpdate, enabled = !state.installing) { Text(stringResource(R.string.update_now)) }
                } else {
                    // An older release without its checksum: the browser, as before.
                    TextButton(onClick = { actions.openUrl(update.downloadUrl) }) { Text(stringResource(R.string.update_download)) }
                }
            }
        }
    }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

/**
 * Audio plays here and another device has the controls: a calm, good state. "Take control
 * here" moves them once the other device has let them go; Reconnect earbuds only after the
 * earbuds refused the user's request. See adr/0025-controls-follow-the-device-in-use.md.
 */
@Composable
private fun AudioOnlyPanel(snapshot: BudsSnapshot, actions: HomeActions) {
    Spacer(Modifier.height(12.dp))
    snapshot.audioBattery?.let {
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.audio_battery, it),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(if (snapshot.takingControl) R.string.taking_control else R.string.audio_only_hint),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    FilledTonalButton(onClick = actions.connect, enabled = !snapshot.takingControl) {
        Text(stringResource(R.string.action_take_control))
    }
    if (StatusAction.OpenBluetoothSettings in StatusAction.of(snapshot)) Troubleshooting(actions)
}

/** Only for a stuck link, folded away: one plain sentence and the Bluetooth settings. */
@Composable
private fun Troubleshooting(actions: HomeActions) {
    var open by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = { open = !open }) {
        Text(stringResource(if (open) R.string.troubleshooting_hide else R.string.troubleshooting))
    }
    if (open) {
        Text(
            stringResource(R.string.troubleshooting_text),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = actions.reconnectEarbuds) {
            Text(stringResource(R.string.action_open_bluetooth_settings))
        }
    }
}

/** The user gave the controls to the other device: say where they go, and offer them back. */
@Composable
private fun HandedOffPanel(snapshot: BudsSnapshot, actions: HomeActions) {
    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(R.string.controls_given_to, snapshot.otherDevice ?: stringResource(R.string.audio_only_other_device_lower)),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    FilledTonalButton(onClick = actions.connect) { Text(stringResource(R.string.action_move_controls_here)) }
}

/** One line for an in-app update in progress or failed; null when idle. */
@Composable
fun updateProgress(phase: InstallPhase): String? = when (phase) {
    InstallPhase.Idle -> null
    is InstallPhase.Downloading -> phase.percent?.let { stringResource(R.string.update_downloading_percent, it) }
        ?: stringResource(R.string.update_downloading)
    InstallPhase.Verifying -> stringResource(R.string.update_verifying)
    InstallPhase.Installing -> stringResource(R.string.update_installing)
    InstallPhase.NeedsPermission -> stringResource(R.string.update_needs_permission)
    is InstallPhase.Failed -> stringResource(
        when (phase.reason) {
            InstallPhase.Reason.Download -> R.string.update_failed_download
            InstallPhase.Reason.Checksum -> R.string.update_failed_checksum
            InstallPhase.Reason.NoChecksum -> R.string.update_failed_no_checksum
            InstallPhase.Reason.Install -> R.string.update_failed_install
            InstallPhase.Reason.Cancelled -> R.string.update_cancelled
        },
    )
}
