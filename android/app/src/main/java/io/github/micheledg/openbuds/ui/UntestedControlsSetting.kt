// SPDX-License-Identifier: GPL-3.0-or-later
// The per-model "Enable untested controls for this model" switch, shown only
// for models not verified on hardware. Kept in its own composable so the app
// screen can be restyled around it. See
// adr/0007-device-profiles-for-soundcore-models.md (criterion 7).
package io.github.micheledg.openbuds.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.SupportStatus
import io.github.micheledg.openbuds.service.UntestedControls

@Composable
fun UntestedControlsSetting(profile: DeviceProfile?, modifier: Modifier = Modifier) {
    if (profile == null || profile.support == SupportStatus.Verified) return
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (profile.support == SupportStatus.Unknown) {
            Text(stringResource(R.string.unknown_model_note), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        var enabled by remember(profile.modelCode) { mutableStateOf(UntestedControls.isEnabled(profile)) }
        val change = { on: Boolean ->
            UntestedControls.set(context, profile, on)
            enabled = on
        }
        Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.untested_controls), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(checked = enabled, onCheckedChange = null)
        }
        Text(stringResource(R.string.untested_controls_warning), style = MaterialTheme.typography.bodySmall)
    }
}
