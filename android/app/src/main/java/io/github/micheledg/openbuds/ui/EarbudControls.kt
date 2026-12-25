// SPDX-License-Identifier: GPL-3.0-or-later
// The earbuds' own settings on the home screen: remembered devices with connect and disconnect,
// sounds, game mode, auto power off, touch controls and find earbuds. Every control shows what the
// earbuds last reported and changes only by a write they then report back.
// See adr/0012-earbud-settings-beyond-listening-mode.md.
package io.github.micheledg.openbuds.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.AudioSwitch
import io.github.micheledg.openbuds.protocol.BudSide
import io.github.micheledg.openbuds.protocol.EarbudSettings
import io.github.micheledg.openbuds.protocol.Equalizer
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.protocol.customEqualizerWritesEnabled
import io.github.micheledg.openbuds.protocol.equalizerWritesEnabled
import io.github.micheledg.openbuds.protocol.FeatureSwitch
import io.github.micheledg.openbuds.protocol.FindTarget
import io.github.micheledg.openbuds.protocol.Gesture
import io.github.micheledg.openbuds.protocol.MultipointState
import io.github.micheledg.openbuds.protocol.SettingsWrite
import io.github.micheledg.openbuds.protocol.Tone
import io.github.micheledg.openbuds.service.BudsSnapshot

class EarbudControlActions(
    val apply: (SettingsWrite) -> Unit = {},
    val setDevice: (MultipointState.Entry, Boolean) -> Unit = { _, _ -> },
    val startFinding: (FindTarget) -> Unit = {},
    val stopFinding: () -> Unit = {},
    /** Moves the audio to the other connected device. */
    val switchAudio: (MultipointState.Entry) -> Unit = {},
    /** Disconnects this phone; opens the Bluetooth settings when the earbuds cannot do it. */
    val disconnectThisPhone: () -> Unit = {},
    /** "Move controls here". */
    val takeControl: () -> Unit = {},
    /** "Give controls to <device>": this phone lets go; audio stays on both devices. */
    val giveControl: () -> Unit = {},
)

/**
 * The earbud control sections, for a connected verified model ([canChange]). Only [live] (the
 * controls are on this phone) makes them work; otherwise they show the last values read, disabled.
 */
fun LazyListScope.earbudControlItems(snapshot: BudsSnapshot, canChange: Boolean, live: Boolean, actions: EarbudControlActions) {
    if (!canChange) return
    item { DevicesCard(snapshot, live, actions) }
    snapshot.state?.settings?.let { settings ->
        item { LastKnown(live) { SettingsCard(settings, actions) } }
        if (settings.touch.isNotEmpty()) item { LastKnown(live) { TouchCard(settings, actions) } }
    }
    item { LastKnown(live) { FindCard(snapshot.finding, actions) } }
}

/** Whether the rows inside can be used: only while the controls are on this phone. */
private val LocalLive = staticCompositionLocalOf { true }

private const val DISABLED_ALPHA = 0.38f

/** Shows [content] as the last values read, every control disabled, while the controls are not on this phone. */
@Composable
private fun LastKnown(live: Boolean, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLive provides live, content = content)

@Composable
private fun Card(title: Int, summary: Int? = null, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
            )
            summary?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            content()
        }
    }
}

/**
 * A text action inside a device row. A rectangle-shaped button with its normal padding, shifted
 * so the text lines up with the row: a zero-padding pill clipped the first letters of long names.
 */
@Composable
private fun RowAction(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = Modifier.offset(x = (-8).dp),
    ) {
        Text(label, textAlign = TextAlign.Start)
    }
}

private val rowColors: ListItemColors @Composable get() {
    val scheme = MaterialTheme.colorScheme
    val alpha = if (LocalLive.current) 1f else DISABLED_ALPHA
    return ListItemDefaults.colors(
        containerColor = scheme.surfaceContainerLow,
        headlineColor = scheme.onSurface.copy(alpha = alpha),
        supportingColor = scheme.onSurfaceVariant.copy(alpha = alpha),
    )
}

@Composable
private fun DevicesCard(snapshot: BudsSnapshot, live: Boolean, actions: EarbudControlActions) {
    val devices = snapshot.devices
    var confirmDisconnect by remember { mutableStateOf<MultipointState.Entry?>(null) }
    val other = devices.devices.firstOrNull { it.isConnected && !it.isHost }
    val otherName = other?.name?.ifEmpty { null } ?: stringResource(R.string.audio_only_other_device_lower)
    Card(R.string.devices_title, R.string.devices_summary) {
        if (devices.devices.isEmpty()) {
            ListItem(headlineContent = { Text(stringResource(R.string.devices_loading)) }, colors = rowColors)
        }
        devices.devices.forEach { device ->
            ListItem(
                headlineContent = { Text(device.name.ifEmpty { stringResource(R.string.device_unnamed) }) },
                supportingContent = {
                    val status = stringResource(
                        when {
                            device.isPlaying -> R.string.device_playing
                            device.isConnected -> R.string.device_connected
                            else -> R.string.device_not_connected
                        },
                    )
                    Column {
                        Text(if (device.isHost) stringResource(R.string.device_this_phone) + " · " + status else status)
                        // Moving the controls never touches the audio links; Disconnect stays apart.
                        // The row reads the same control view as the header and the card above.
                        when {
                            device.isHost && live -> Text(stringResource(R.string.controls_here))
                            device.isHost -> RowAction(stringResource(R.string.action_move_controls_here), actions.takeControl)
                            device.isConnected && live -> RowAction(
                                stringResource(R.string.action_give_controls, device.name.ifEmpty { stringResource(R.string.device_unnamed) }),
                                actions.giveControl,
                            )
                        }
                    }
                },
                trailingContent = {
                    when {
                        device.isHost -> OutlinedButton(onClick = {
                            if (other != null) confirmDisconnect = other else actions.disconnectThisPhone()
                        }) { Text(stringResource(R.string.device_disconnect)) }
                        // Other devices' links change through the controls: only while they are here.
                        device.isConnected -> OutlinedButton(onClick = { actions.setDevice(device, false) }, enabled = live && devices.hostKnown) {
                            Text(stringResource(R.string.device_disconnect))
                        }
                        else -> FilledTonalButton(onClick = { actions.setDevice(device, true) }, enabled = live) { Text(stringResource(R.string.device_connect)) }
                    }
                },
                colors = rowColors,
            )
        }
        AudioSwitch.target(devices)?.takeIf { AudioSwitch.effectiveMethod != null }?.let { target ->
            FilledTonalButton(
                onClick = { actions.switchAudio(target) },
                enabled = live,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.switch_audio_to, target.name.ifEmpty { stringResource(R.string.device_unnamed) }))
            }
        }
        if (other != null) {
            Text(
                stringResource(if (snapshot.handedOff) R.string.devices_controls_given else R.string.devices_controls_summary, otherName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (devices.devices.isNotEmpty() && !devices.hostKnown) {
            Text(
                stringResource(R.string.device_host_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            TextButton(onClick = actions.disconnectThisPhone, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.disconnect_in_settings))
            }
        }
    }
    confirmDisconnect?.let { taker ->
        AlertDialog(
            onDismissRequest = { confirmDisconnect = null },
            title = { Text(stringResource(R.string.disconnect_confirm_title)) },
            text = { Text(stringResource(R.string.disconnect_confirm_text, taker.name.ifEmpty { stringResource(R.string.device_unnamed) })) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisconnect = null
                    actions.disconnectThisPhone()
                }) { Text(stringResource(R.string.device_disconnect)) }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SwitchItem(title: Int, summary: Int?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = summary?.let { { Text(stringResource(it)) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = LocalLive.current) },
        colors = rowColors,
        // The whole row is the switch, so a screen reader says what it switches.
        modifier = Modifier.toggleable(checked, enabled = LocalLive.current, role = Role.Switch, onValueChange = onChange),
    )
}

@Composable
private fun SettingsCard(s: EarbudSettings, actions: EarbudControlActions) {
    Card(R.string.earbud_settings_title) {
        s.tapTone?.let { on ->
            SwitchItem(R.string.tap_tone_title, null, on) { actions.apply(SettingsWrite.SetTone(Tone.Tap, it)) }
        }
        s.lowBatteryTone?.let { on ->
            SwitchItem(R.string.low_battery_tone_title, null, on) { actions.apply(SettingsWrite.SetTone(Tone.LowBattery, it)) }
        }
        s.wearingTone?.let { on ->
            SwitchItem(R.string.wearing_tone_title, null, on) { actions.apply(SettingsWrite.SetTone(Tone.Wearing, it)) }
        }
        s.gameMode?.let { on ->
            SwitchItem(R.string.game_mode_title, R.string.game_mode_summary, on) { actions.apply(SettingsWrite.SetSwitch(FeatureSwitch.Game, it)) }
        }
        if (s.autoPowerOffEnabled != null) {
            val current = if (s.autoPowerOffEnabled) s.autoPowerOffMinutes else null
            val options = SettingsWrite.AUTO_POWER_OFF_MINUTES.map<Int, Int?> { it } + listOf(null)
            MenuItem(stringResource(R.string.auto_off_title), current, options, label = { minutesLabel(it) }) {
                actions.apply(SettingsWrite.AutoPowerOff(it))
            }
        }
        s.equalizerPosition?.let { position ->
            val title = stringResource(R.string.equalizer_title)
            val customGains = s.customEqualizerGains ?: List(Equalizer.CUSTOM_BANDS.size) { 0f }
            if (WritePolicy.equalizerWritesEnabled) {
                val options = Equalizer.PRESETS.map { it.id } + Equalizer.CUSTOM
                MenuItem(title, position, if (position in options) options else options + position, label = { eqLabel(it) }) { id ->
                    when {
                        Equalizer.preset(id) != null -> actions.apply(SettingsWrite.SetEqualizer(id, s.hearId))
                        id == Equalizer.CUSTOM && WritePolicy.customEqualizerWritesEnabled ->
                            actions.apply(SettingsWrite.SetCustomEqualizer(customGains, s.hearId))
                    }
                }
                if (position == Equalizer.CUSTOM) {
                    CustomEqualizerBands(customGains, WritePolicy.customEqualizerWritesEnabled, LocalLive.current) {
                        actions.apply(SettingsWrite.SetCustomEqualizer(it, s.hearId))
                    }
                }
            } else {
                ListItem(
                    headlineContent = { Text(title) },
                    supportingContent = { Text(stringResource(R.string.equalizer_testing, eqLabel(position))) },
                    colors = rowColors,
                )
            }
        }
    }
}

/** The custom curve's eight bands; a band is written when its slider is let go. */
@Composable
private fun CustomEqualizerBands(gains: List<Float>, enabled: Boolean, live: Boolean, write: (List<Float>) -> Unit) {
    var editing by remember(gains) { mutableStateOf<List<Float>?>(null) }
    val shown = editing ?: gains
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Equalizer.CUSTOM_BANDS.forEachIndexed { i, hz ->
            val label = if (hz >= 1000f) "${(hz / 1000f).let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }} kHz" else "${hz.toInt()} Hz"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
                Slider(
                    value = shown[i],
                    onValueChange = { v -> editing = shown.toMutableList().also { it[i] = Math.round(v * 2) / 2f } },
                    onValueChangeFinished = { editing?.let(write); editing = null },
                    valueRange = -Equalizer.CUSTOM_RANGE..Equalizer.CUSTOM_RANGE,
                    steps = (Equalizer.CUSTOM_RANGE * 4).toInt() - 1,
                    enabled = enabled && live,
                    modifier = Modifier.weight(1f).semantics { contentDescription = label },
                )
                Text("%+.1f".format(shown[i]), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp))
            }
        }
        if (!enabled) {
            Text(
                stringResource(R.string.equalizer_custom_testing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun eqLabel(id: Int): String = stringResource(Labels.equalizer(id))

@Composable
private fun minutesLabel(minutes: Int?): String =
    if (minutes == null) stringResource(R.string.auto_off_never) else stringResource(R.string.auto_off_minutes, minutes)

@Composable
private fun TouchCard(s: EarbudSettings, actions: EarbudControlActions) {
    Card(R.string.touch_title, R.string.touch_summary) {
        s.touchSensitivity?.let { level ->
            MenuItem(stringResource(R.string.sensitivity_title), level, listOf(0, 1, 2), label = { sensitivityLabel(it) }) {
                actions.apply(SettingsWrite.TouchSensitivity(it))
            }
        }
        BudSide.entries.forEach { side ->
            Gesture.entries.forEach { gesture ->
                s.touch[side to gesture]?.let { action ->
                    val known = SettingsWrite.TOUCH_ACTIONS.map { it.first }
                    val options = if (action.bothBuds in known) known else known + action.bothBuds
                    MenuItem(
                        stringResource(R.string.touch_side_gesture, stringResource(Labels.side(side)), stringResource(Labels.gesture(gesture))),
                        action.bothBuds, options, label = { stringResource(Labels.touchAction(it)) },
                    ) { actions.apply(SettingsWrite.Touch(side, gesture, it, action.oneBud)) }
                }
            }
        }
    }
}

@Composable
private fun sensitivityLabel(level: Int): String = stringResource(
    when (level) {
        0 -> R.string.sensitivity_low
        1 -> R.string.sensitivity_medium
        else -> R.string.sensitivity_high
    },
)

/** A row showing the current choice; tapping opens the options. */
@Composable
private fun <T> MenuItem(title: String, current: T, options: List<T>, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val live = LocalLive.current
    Box {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(label(current), color = MaterialTheme.colorScheme.primary.copy(alpha = if (live) 1f else DISABLED_ALPHA)) },
            colors = rowColors,
            modifier = Modifier.clickable(enabled = live, role = Role.Button) { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                    open = false
                    if (option != current) onPick(option)
                })
            }
        }
    }
}

@Composable
private fun FindCard(finding: FindTarget?, actions: EarbudControlActions) {
    var confirm by remember { mutableStateOf<FindTarget?>(null) }
    val live = LocalLive.current
    Card(R.string.find_title, if (finding == null) null else R.string.find_playing) {
        // A button that does not fit goes to the next line rather than breaking its word.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (finding != null) {
                FilledTonalButton(onClick = actions.stopFinding, enabled = live) { Text(stringResource(R.string.find_stop)) }
            } else {
                OutlinedButton(onClick = { confirm = FindTarget(left = true, right = false) }, enabled = live) { Text(stringResource(R.string.find_left)) }
                OutlinedButton(onClick = { confirm = FindTarget(left = false, right = true) }, enabled = live) { Text(stringResource(R.string.find_right)) }
                OutlinedButton(onClick = { confirm = FindTarget(left = true, right = true) }, enabled = live) { Text(stringResource(R.string.find_both)) }
            }
        }
    }
    confirm?.let { target ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.find_confirm_title)) },
            text = { Text(stringResource(R.string.find_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    actions.startFinding(target)
                }) { Text(stringResource(R.string.find_confirm_play)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
