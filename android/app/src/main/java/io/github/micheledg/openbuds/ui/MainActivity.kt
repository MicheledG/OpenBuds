// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.service.BudsRepository
import io.github.micheledg.openbuds.service.BudsService
import io.github.micheledg.openbuds.service.Format
import io.github.micheledg.openbuds.service.LinkStatus

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) { Screen() }
        }
    }

    @Composable
    private fun Screen() {
        val snapshot by BudsRepository.snapshot.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted[Manifest.permission.BLUETOOTH_CONNECT] == true) BudsService.start(context)
        }
        Scaffold { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(BudsService.deviceName(context, snapshot.profile), style = MaterialTheme.typography.headlineMedium)
                Text(Format.summary(context, snapshot), style = MaterialTheme.typography.bodyLarge)
                val state = snapshot.state
                if (snapshot.status == LinkStatus.Connected && state != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        BatteryCard(stringResource(R.string.left), Format.battery(state.left), Modifier.weight(1f))
                        BatteryCard(stringResource(R.string.right), Format.battery(state.right), Modifier.weight(1f))
                        BatteryCard(stringResource(R.string.case_label), Format.battery(state.case), Modifier.weight(1f))
                    }
                    val canSetMode = WritePolicy.canSetMode(state)
                    Text(stringResource(R.string.listening_mode), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ListeningMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.listeningMode == mode,
                                onClick = {
                                    BudsService.start(context, BudsService.ACTION_SET_MODE) { putExtra(BudsService.EXTRA_MODE, mode.name) }
                                },
                                enabled = canSetMode,
                                label = { Text(stringResource(Format.modeLabel(mode))) },
                            )
                        }
                    }
                    state.noiseCancelingLevel?.let { current ->
                        Text(stringResource(R.string.anc_level_title), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (1..5).forEach { level ->
                                FilterChip(
                                    selected = current == level,
                                    onClick = {
                                        BudsService.start(context, BudsService.ACTION_SET_LEVEL) { putExtra(BudsService.EXTRA_LEVEL, level) }
                                    },
                                    enabled = WritePolicy.canSetLevel(state),
                                    label = { Text(level.toString()) },
                                )
                            }
                        }
                        if (state.listeningMode != ListeningMode.NoiseCanceling) {
                            Text(stringResource(R.string.anc_level_hint), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    // Write-only: the earbuds do not report this setting, so no current value is shown.
                    if (WritePolicy.canSetWearingDetection(state)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.wearing_label), style = MaterialTheme.typography.bodyMedium)
                            for (enabled in listOf(true, false)) {
                                OutlinedButton(onClick = {
                                    BudsService.start(context, BudsService.ACTION_SET_WEARING) { putExtra(BudsService.EXTRA_ENABLED, enabled) }
                                }) {
                                    Text(stringResource(if (enabled) R.string.wearing_set_on else R.string.wearing_set_off))
                                }
                            }
                        }
                    }
                }
                Button(onClick = {
                    if (BudsService.hasBluetoothPermission(context)) {
                        BudsService.start(context, BudsService.ACTION_REFRESH)
                    } else {
                        permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS))
                    }
                }) {
                    Text(stringResource(if (snapshot.status == LinkStatus.Connected) R.string.action_refresh else R.string.action_connect))
                }
                UntestedControlsSetting(snapshot.profile)
                Text(stringResource(R.string.disclaimer), style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    @Composable
    private fun BatteryCard(label: String, value: String, modifier: Modifier) {
        Card(modifier = modifier) {
            Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = MaterialTheme.typography.headlineSmall)
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
