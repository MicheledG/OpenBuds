// SPDX-License-Identifier: GPL-3.0-or-later
// The quick view: what a long press on the Quick Settings tile opens. A small
// dialog-style panel over the current screen, like the Pixel flashlight's
// strength dialog or the earbud popups of other phones: batteries, listening
// mode, noise-cancelling level and the earbuds' quick toggles, all editable,
// and a way into the full app. Android lets only system tiles draw over the
// shade, so the shade collapses and the panel draws over the screen below.
// See adr/0022-tile-long-press-opens-a-quick-view.md; it looks like a system
// layer per adr/0023-quick-view-looks-like-a-system-layer.md.
package io.github.micheledg.openbuds.ui

import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.TransformOrigin
import io.github.micheledg.openbuds.model.QuickViewBackdrop
import java.util.function.Consumer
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.TextAutoSize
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
    /** Whether Android blurs behind windows now; it changes with battery saver and the setting. */
    private var blurEnabled = false
    private val blurListener = Consumer<Boolean> {
        blurEnabled = it
        applyBackdrop(backdropProgress)
    }
    private var backdropProgress = 0f
    private var appliedBackdrop: QuickViewBackdrop? = null
    /** Shown or closing; it starts hidden so the panel drops in. */
    private val shown = MutableTransitionState(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Exported only for the tile's long press: other launches would take the controls.
        if (intent?.action != TileService.ACTION_QS_TILE_PREFERENCES) {
            finish()
            return
        }
        enableEdgeToEdge()
        // A system-style layer: the window manager blurs and dims the screen behind.
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        applyBackdrop(0f)
        shown.targetState = true
        BudsController.init(this)
        setContent {
            OpenBudsTheme {
                val snapshot by BudsRepository.snapshot.collectAsStateWithLifecycle()
                val close = { shown.targetState = false }
                // Once it is closing, nothing more reaches the earbuds.
                val open = { shown.targetState }
                // Gone once the exit motion, panel and backdrop, has played.
                LaunchedEffect(shown.isIdle, shown.currentState) {
                    if (shown.isIdle && !shown.currentState) finish()
                }
                // While it closes, Back does nothing more than close it.
                BackHandler { close() }
                QuickViewScreen(
                    snapshot,
                    QuickViewActions(
                        setMode = { if (open()) BudsController.setMode(it) },
                        setLevel = { if (open()) BudsController.setLevel(it) },
                        setWearing = { if (open()) BudsController.setWearingDetection(it) },
                        apply = { if (open()) BudsController.apply(it) },
                        // Without the Bluetooth permission the app screen asks for it first.
                        connect = { if (BudsController.hasBluetoothPermission(this)) BudsController.connectOrRefresh(this) else openApp() },
                        canChangeSettings = BudsController.canChangeSettings(snapshot),
                        openApp = ::openApp,
                        close = close,
                    ),
                    shown,
                    onBackdrop = ::applyBackdrop,
                )
            }
        }
    }

    // A long press while it closes brings it back instead of being lost.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == TileService.ACTION_QS_TILE_PREFERENCES) shown.targetState = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        blurEnabled = windowManager.isCrossWindowBlurEnabled
        applyBackdrop(backdropProgress)
        windowManager.addCrossWindowBlurEnabledListener(blurListener)
    }

    override fun onDetachedFromWindow() {
        windowManager.removeCrossWindowBlurEnabledListener(blurListener)
        super.onDetachedFromWindow()
    }

    private fun applyBackdrop(progress: Float) {
        backdropProgress = progress
        val backdrop = QuickViewBackdrop.of(blurEnabled, resources.displayMetrics.density, progress)
        // Each change is a round trip to the window manager: skip frames that change nothing.
        if (backdrop == appliedBackdrop) return
        appliedBackdrop = backdrop
        window.attributes = window.attributes.apply {
            dimAmount = backdrop.dimAmount
            blurBehindRadius = backdrop.blurRadiusPx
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

    companion object {
        /** Like the shade: a short emphasized entrance, a quicker exit. */
        const val ENTER_MS = 350
        const val EXIT_MS = 200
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

/**
 * The panel over the blurred screen; a tap outside it closes it. It drops in from above like the
 * shade and lifts away on close. [scrim] stands in for the window's dim in screenshots.
 */
@Composable
fun QuickViewScreen(
    snapshot: BudsSnapshot,
    actions: QuickViewActions,
    shown: MutableTransitionState<Boolean> = remember { MutableTransitionState(true) },
    scrim: Color = Color.Transparent,
    onBackdrop: (Float) -> Unit = {},
) {
    val closeLabel = stringResource(R.string.sheet_done)
    // One transition for the panel and the backdrop, so the window closes only when both are done.
    val transition = rememberTransition(shown, label = "quick view")
    val backdrop = transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(QuickViewActivity.ENTER_MS, easing = EmphasizedDecelerate)
            else tween(QuickViewActivity.EXIT_MS, easing = EmphasizedAccelerate)
        },
        label = "backdrop",
    ) { if (it) 1f else 0f }
    // Read per frame outside composition: the panel does not recompose while it moves.
    val currentOnBackdrop by rememberUpdatedState(onBackdrop)
    LaunchedEffect(transition) { snapshotFlow { backdrop.value }.collect { currentOnBackdrop(it) } }
    val closing = !shown.targetState
    Box(
        Modifier
            .fillMaxSize()
            .background(scrim)
            // A tap outside the panel closes it, with TalkBack too.
            .pointerInput(Unit) { detectTapGestures { actions.close() } }
            .semantics { onClick(label = closeLabel) { actions.close(); true } }
            .safeDrawingPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        transition.AnimatedVisibility(
            visible = { it },
            enter = fadeIn(tween(QuickViewActivity.ENTER_MS)) +
                slideInVertically(tween(QuickViewActivity.ENTER_MS, easing = EmphasizedDecelerate)) { -it / 5 } +
                scaleIn(tween(QuickViewActivity.ENTER_MS, easing = EmphasizedDecelerate), initialScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f)),
            exit = fadeOut(tween(QuickViewActivity.EXIT_MS)) +
                slideOutVertically(tween(QuickViewActivity.EXIT_MS, easing = EmphasizedAccelerate)) { -it / 8 } +
                scaleOut(tween(QuickViewActivity.EXIT_MS, easing = EmphasizedAccelerate), targetScale = 0.96f, transformOrigin = TransformOrigin(0.5f, 0f)),
        ) {
            // The system's own popups: 28 dp corners, at most 412 dp wide, the dialog surface colour.
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .widthIn(max = 412.dp)
                    .fillMaxWidth()
                    // Taps on the panel stay on the panel, without making it a button.
                    .pointerInput(Unit) { detectTapGestures { } }
                    // Nothing on the panel acts once it is closing, by touch or TalkBack.
                    .then(if (closing) Modifier.clearAndSetSemantics { } else Modifier)
                    .pointerInput(closing) {
                        if (!closing) return@pointerInput
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    },
            ) {
                QuickViewContent(snapshot, actions)
            }
        }
    }
}

/** Material 3 emphasized easing, as the system's own panels use. */
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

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
                // One line, shrunk as on the app screen: no orphaned model number.
                val titleStyle = MaterialTheme.typography.titleLarge
                Text(
                    Format.deviceName(context, snapshot.profile),
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = titleStyle.fontSize),
                )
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
                    AnimatedVisibility(
                        visible = state.listeningMode == ListeningMode.NoiseCanceling,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column {
                            Text(
                                stringResource(R.string.anc_level_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LevelSlider(level, live && WritePolicy.canSetLevel(state), actions.setLevel)
                        }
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
