// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui.components

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.BatteryReading
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.service.Format

/** A battery ring with the level inside and the part's name below. */
@Composable
fun BatteryRing(@StringRes part: Int, reading: BatteryReading, modifier: Modifier = Modifier, size: Int = 72) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val color = when {
        reading.isLow -> colors.error
        reading.isCharging -> colors.tertiary
        else -> colors.primary
    }
    Column(
        modifier.clearAndSetSemantics { contentDescription = Format.readingDescription(context, part, reading) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { (reading.percent ?: 0) / 100f },
                modifier = Modifier.size(size.dp),
                color = color,
                trackColor = colors.surfaceContainerHighest,
                strokeWidth = 6.dp,
                gapSize = 4.dp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (reading.isCharging) {
                    Icon(painterResource(R.drawable.ic_bolt), null, Modifier.size(14.dp), tint = color)
                }
                val style = if (reading.percent != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelSmall
                // Stays inside the ring at large font sizes.
                Text(
                    text = Format.reading(context, reading),
                    style = style,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = style.fontSize),
                    modifier = Modifier.width((size - 16).dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        // At large font sizes the three names would run into each other; each stays in its third.
        val labelStyle = MaterialTheme.typography.labelLarge
        Text(
            stringResource(part),
            style = labelStyle,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = labelStyle.fontSize),
        )
    }
}

@Composable
fun BatteryRow(left: BatteryReading, right: BatteryReading, case: BatteryReading, modifier: Modifier = Modifier, ringSize: Int = 72) {
    Row(modifier.fillMaxWidth()) {
        val third = Modifier.weight(1f).padding(horizontal = 4.dp)
        BatteryRing(R.string.left, left, third, size = ringSize)
        BatteryRing(R.string.right, right, third, size = ringSize)
        BatteryRing(R.string.case_label, case, third, size = ringSize)
    }
}

/** The listening mode as a connected button group: one choice of three. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModeButtonGroup(
    selected: ListeningMode?,
    enabled: Boolean,
    onSelect: (ListeningMode) -> Unit,
    modifier: Modifier = Modifier,
    modes: List<ListeningMode> = ListeningMode.entries,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        modes.forEachIndexed { index, mode ->
            val label = stringResource(Format.modeShortLabel(mode))
            val fullLabel = stringResource(Format.modeLabel(mode))
            ToggleButton(
                checked = selected == mode,
                onCheckedChange = { if (it) onSelect(mode) },
                enabled = enabled,
                // The default side padding cut "Transparency" on a 360 dp wide phone.
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .semantics {
                        role = Role.RadioButton
                        contentDescription = fullLabel
                    },
            ) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(Format.modeIcon(mode)), contentDescription = null, Modifier.size(20.dp))
                    val style = MaterialTheme.typography.labelMedium
                    Text(
                        label,
                        style = style,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = style.fontSize),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Noise-cancelling level 1–5 as a stepped slider. */
@Composable
fun LevelSlider(level: Int, enabled: Boolean, onLevel: (Int) -> Unit, modifier: Modifier = Modifier) {
    var dragging by remember { mutableFloatStateOf(Float.NaN) }
    val shown = if (dragging.isNaN()) level.toFloat() else dragging
    val description = stringResource(R.string.anc_level, shown.toInt())
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("1", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Slider(
            value = shown,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                if (!dragging.isNaN()) onLevel(Math.round(dragging))
                dragging = Float.NaN
            },
            valueRange = 1f..5f,
            steps = 3,
            enabled = enabled,
            modifier = Modifier.weight(1f).semantics { stateDescription = description },
        )
        Spacer(Modifier.width(12.dp))
        Text("5", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
