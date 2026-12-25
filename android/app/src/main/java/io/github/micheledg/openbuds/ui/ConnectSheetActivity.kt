// SPDX-License-Identifier: GPL-3.0-or-later
// The connect sheet: slides up when the earbuds connect, like the Pixel's
// device-connected sheet, then goes away by itself. Needs background presence
// (a companion app may start an activity from the background).
// See adr/0009-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.micheledg.openbuds.model.ControlView
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.BatteryReading
import io.github.micheledg.openbuds.model.DevicePresence
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsController
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.Format
import io.github.micheledg.openbuds.service.LinkStatus
import io.github.micheledg.openbuds.ui.components.BatteryRow
import io.github.micheledg.openbuds.ui.components.BudsIllustration
import io.github.micheledg.openbuds.ui.components.ModeButtonGroup
import io.github.micheledg.openbuds.ui.theme.OpenBudsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ConnectSheetActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        BudsController.uiVisible(this, true)
    }

    override fun onStop() {
        BudsController.uiVisible(this, false)
        super.onStop()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BudsController.init(this)
        setContent {
            OpenBudsTheme {
                val snapshot by BudsRepository.snapshot.collectAsStateWithLifecycle()
                val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                val scope = rememberCoroutineScope()
                // Any touch restarts the countdown.
                var touches by remember { mutableIntStateOf(0) }
                fun close() {
                    scope.launch { sheet.hide() }.invokeOnCompletion { finish() }
                }
                LaunchedEffect(touches) {
                    delay(AUTO_DISMISS_MS)
                    close()
                }
                LaunchedEffect(snapshot.status) {
                    if (snapshot.status == LinkStatus.Disconnected || snapshot.status == LinkStatus.Failed || snapshot.status == LinkStatus.AudioOnly) close()
                }
                ModalBottomSheet(
                    onDismissRequest = { finish() },
                    sheetState = sheet,
                    modifier = Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                touches++
                            }
                        }
                    },
                ) {
                    ConnectSheetContent(
                        snapshot,
                        onMode = BudsController::setMode,
                        onOpenApp = {
                            startActivity(Intent(this@ConnectSheetActivity, MainActivity::class.java))
                            finish()
                        },
                        onDone = { close() },
                    )
                }
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val AUTO_DISMISS_MS = 8_000L
    }
}

@Composable
fun ConnectSheetContent(snapshot: BudsSnapshot, onMode: (ListeningMode) -> Unit, onOpenApp: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val presence = DevicePresence.of(snapshot)
    val state = snapshot.state
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.sheet_title, Format.deviceName(context, snapshot.profile)), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        BudsIllustration(
            presence,
            description = stringResource(Format.presenceLabel(presence)),
            modifier = Modifier.width(if (isLow()) 120.dp else 200.dp),
        )
        if (state != null) {
            BatteryRow(
                left = BatteryReading.bud(state.left, presence),
                right = BatteryReading.bud(state.right, presence),
                case = BatteryReading.case(state.case),
                ringSize = 64,
            )
            ModeButtonGroup(state.listeningMode, ControlView.of(snapshot).live && WritePolicy.canSetMode(state), onMode, modes = Format.modesOf(snapshot.profile))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onOpenApp) { Text(stringResource(R.string.sheet_open_app)) }
            TextButton(onClick = onDone) { Text(stringResource(R.string.sheet_done)) }
        }
    }
}
