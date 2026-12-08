// SPDX-License-Identifier: GPL-3.0-or-later
// The quick view: what a long press on the Quick Settings tile opens. A small
// dialog-style panel over the current screen, like the Pixel flashlight's
// strength dialog or the earbud popups of other phones: batteries, listening
// mode, noise-cancelling level and the earbuds' quick toggles, all editable,
// and a way into the full app. Android lets only system tiles draw over the
// shade, so the shade collapses and the panel draws over the screen below.
// See adr/0022-tile-long-press-opens-a-quick-view.md.
package io.github.micheledg.openbuds.ui

import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.BatteryReading
import io.github.micheledg.openbuds.model.ControlView
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.protocol.FeatureSwitch
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.SettingsWrite
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsController
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.Format
import io.github.micheledg.openbuds.service.LinkStatus
import io.github.micheledg.openbuds.ui.components.BatteryRow
import io.github.micheledg.openbuds.ui.components.LevelSlider
import io.github.micheledg.openbuds.ui.components.ModeButtonGroup
import io.github.micheledg.openbuds.ui.theme.OpenBudsTheme

class QuickViewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Exported only for the tile's long press: other launches would take the controls.
        if (intent?.action != TileService.ACTION_QS_TILE_PREFERENCES) {
            finish()
            return
        }
        enableEdgeToEdge()
        BudsController.init(this)
        setContent {
            OpenBudsTheme {
                val snapshot by BudsRepository.snapshot.collectAsStateWithLifecycle()
                QuickViewScreen(
                    snapshot,
                    QuickViewActions(
                        setMode = BudsController::setMode,
                        setLevel = BudsController::setLevel,
                        setWearing = BudsController::setWearingDetection,
                        apply = BudsController::apply,
                        // Without the Bluetooth permission the app screen asks for it first.
                        connect = { if (BudsController.hasBluetoothPermission(this)) BudsController.connectOrRefresh(this) else openApp() },
                        canChangeSettings = BudsController.canChangeSettings(snapshot),
                        openApp = ::openApp,
                        close = ::finish,
                    ),
                )
            }
        }
    }

    /** The full app on its main screen. */
    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    // The controls stay on this phone while the quick view is on screen, as for the app screen.
    override fun onStart() {
        super.onStart()
        BudsController.uiVisible(this, true)
    }

    override fun onStop() {
        BudsController.uiVisible(this, false)
        super.onStop()
        // A quick view is a glance: it does not wait in the background.
        if (!isChangingConfigurations) finish()
    }
}

class QuickViewActions(
    val setMode: (ListeningMode) -> Unit = {},
    val setLevel: (Int) -> Unit = {},
    val setWearing: (Boolean) -> Unit = {},
    val apply: (SettingsWrite) -> Unit = {},
    /** Connect, or take the controls back when they are elsewhere. */
    val connect: () -> Unit = {},
    /** A verified model, connected, with settings writes enabled. */
    val canChangeSettings: Boolean = false,
    val openApp: () -> Unit = {},
    val close: () -> Unit = {},
)

/** The dimmed screen and the panel in the middle; a tap outside the panel closes it. */
@Composable
fun QuickViewScreen(snapshot: BudsSnapshot, actions: QuickViewActions, animate: Boolean = true) {
    val shown = remember { MutableTransitionState(!animate).apply { targetState = true } }
    val closeLabel = stringResource(R.string.sheet_done)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.4f))
            // A tap outside the panel closes it, with TalkBack too.
            .pointerInput(Unit) { detectTapGestures { actions.close() } }
            .semantics { onClick(label = closeLabel) { actions.close(); true } }
            .safeDrawingPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(shown, enter = fadeIn() + scaleIn(initialScale = 0.92f)) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    // Taps on the panel stay on the panel, without making it a button.
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                QuickViewContent(snapshot, actions)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun QuickViewContent(snapshot: BudsSnapshot, actions: QuickViewActions) {
    val context = LocalContext.current
    val presence = DevicePresence.of(snapshot)
    val control = ControlView.of(snapshot)
    val live = control.live
    val state = snapshot.state
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .background(
                        if (presence.isConnected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialShapes.Cookie9Sided.toShape(),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val icon = state?.listeningMode?.takeIf { presence.isConnected }?.let(Format::modeIcon) ?: Format.presenceIcon(presence)
                Icon(
                    painterResource(icon), null, Modifier.size(24.dp),
                    tint = if (presence.isConnected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                Text(Format.deviceName(context, snapshot.profile), style = MaterialTheme.typography.titleLarge)
                Text(
                    Format.header(context, snapshot, presence),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            snapshot.status == LinkStatus.Connecting -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            snapshot.status == LinkStatus.AudioOnly -> TakeControl(
                Format.audioOnlyTitle(context, snapshot),
                snapshot.audioBattery?.let { stringResource(R.string.audio_battery, it) },
                busy = snapshot.takingControl,
                actions.connect,
            )
            !presence.isConnected -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                snapshot.error?.takeIf { snapshot.status == LinkStatus.Failed }?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    stringResource(R.string.disconnected_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = actions.connect) {
                    Icon(painterResource(R.drawable.ic_bluetooth), null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.action_connect))
                }
            }
            state != null -> {
                BatteryRow(
                    left = BatteryReading.bud(state.left, presence),
                    right = BatteryReading.bud(state.right, presence),
                    case = BatteryReading.case(state.case),
                    ringSize = 60,
                )
                ModeButtonGroup(state.listeningMode, live && WritePolicy.canSetMode(state), actions.setMode, modes = Format.modesOf(snapshot.profile))
                state.noiseCancelingLevel?.let { level ->
                    Column {
                        Text(
                            stringResource(R.string.anc_level_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LevelSlider(level, live && WritePolicy.canSetLevel(state) && state.listeningMode == ListeningMode.NoiseCanceling, actions.setLevel)
                    }
                }
                val toggles = buildList<@Composable () -> Unit> {
                    val wearing = state.wearingDetection
                    if (wearing != null && WritePolicy.canSetWearingDetection(state)) {
                        add { Toggle(R.string.wearing_title, wearing, live, actions.setWearing) }
                    }
                    val game = state.settings?.gameMode
                    if (game != null && actions.canChangeSettings) {
                        add { Toggle(R.string.game_mode_title, game, live) { actions.apply(SettingsWrite.SetSwitch(FeatureSwitch.Game, it)) } }
                    }
                }
                if (toggles.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column { toggles.forEach { it() } }
                    }
                }
                when (control) {
                    ControlView.GivenAway -> TakeControl(null, null, busy = snapshot.takingControl, actions.connect)
                    ControlView.NotHereYet -> Hint(R.string.last_known_hint)
                    else -> Unit
                }
            }
            else -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = actions.openApp) { Text(stringResource(R.string.sheet_open_app)) }
            TextButton(onClick = actions.close) { Text(stringResource(R.string.sheet_done)) }
        }
    }
}

@Composable
private fun Toggle(title: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(enabled = enabled) { onChange(!checked) },
    )
}

@Composable
private fun TakeControl(title: String?, detail: String?, busy: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        title?.let { Text(it, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
        detail?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(onClick = onClick, enabled = !busy) { Text(stringResource(R.string.action_take_control)) }
    }
}

@Composable
private fun Hint(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
