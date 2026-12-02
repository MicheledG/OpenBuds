// SPDX-License-Identifier: GPL-3.0-or-later
// An original, generic drawing of stem earbuds and their case. The buds lift
// out of the case as they leave it; the lid opens while the earbuds are
// connected (they only connect with the case open or a bud out).
package io.github.micheledg.openbuds.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.micheledg.openbuds.model.DevicePresence

@Composable
fun BudsIllustration(presence: DevicePresence, description: String, modifier: Modifier = Modifier) {
    val motion = MaterialTheme.motionScheme
    val leftOut by animateFloatAsState(
        if (presence == DevicePresence.LeftOnly || presence == DevicePresence.Both) 1f else 0f,
        motion.slowSpatialSpec(), label = "left",
    )
    val rightOut by animateFloatAsState(
        if (presence == DevicePresence.RightOnly || presence == DevicePresence.Both) 1f else 0f,
        motion.slowSpatialSpec(), label = "right",
    )
    val lidOpen by animateFloatAsState(
        if (presence == DevicePresence.Disconnected || presence == DevicePresence.Connecting) 0f else 1f,
        motion.defaultSpatialSpec(), label = "lid",
    )
    val connected by animateFloatAsState(if (presence.isConnected) 1f else 0f, motion.defaultEffectsSpec(), label = "tint")

    val colors = MaterialTheme.colorScheme
    val budColor = lerp(colors.outline, colors.primary, connected)
    val budDetail = lerp(colors.surfaceContainerHighest, colors.onPrimary, connected)
    val caseColor = colors.surfaceContainerHighest
    val caseEdge = colors.outlineVariant
    val caseInside = colors.surfaceContainerLow

    Canvas(modifier.aspectRatio(1.25f).semantics { contentDescription = description }) {
        // Design space: 200 × 160.
        val s = size.width / 200f
        scale(s, s, pivot = Offset.Zero) {
            // Lid: closed on top of the body, or opened up behind it (its inside showing).
            val lidTop = 70f - 44f * lidOpen
            val lidHeight = 26f + 44f * lidOpen
            val lidInset = 4f * lidOpen
            drawRoundRect(
                lerp(caseColor, caseInside, lidOpen), Offset(40f + lidInset, lidTop), Size(120f - 2 * lidInset, lidHeight), CornerRadius(22f),
            )
            drawRoundRect(caseEdge, Offset(40f + lidInset, lidTop), Size(120f - 2 * lidInset, lidHeight), CornerRadius(22f), style = Stroke(1.5f))
            bud(x = 78f, out = leftOut, mirror = false, budColor, budDetail)
            bud(x = 122f, out = rightOut, mirror = true, budColor, budDetail)
            // Body in front, hiding the stems of the buds in the case.
            drawRoundRect(caseColor, Offset(40f, 96f), Size(120f, 50f), CornerRadius(24f))
            drawRoundRect(caseEdge, Offset(40f, 96f), Size(120f, 50f), CornerRadius(24f), style = Stroke(1.5f))
            drawCircle(lerp(caseEdge, colors.primary, connected), radius = 3f, center = Offset(100f, 132f))
        }
    }
}

/** One stem bud: in the case at rest, lifted, spread and tilted when [out] is 1. */
private fun DrawScope.bud(x: Float, out: Float, mirror: Boolean, body: Color, detail: Color) {
    val dx = (if (mirror) 26f else -26f) * out
    val dy = -64f * out
    val tilt = (if (mirror) 14f else -14f) * out
    translate(x + dx, 78f + dy) {
        rotate(tilt, pivot = Offset.Zero) {
            val side = if (mirror) 1f else -1f
            // Stem, head, ear tip and a sensor dot.
            drawRoundRect(body, Offset(-5f, 0f), Size(10f, 40f), CornerRadius(5f))
            drawCircle(body, radius = 15f, center = Offset(0f, -4f))
            drawCircle(body, radius = 7f, center = Offset(side * -14f, -10f))
            drawCircle(detail, radius = 3f, center = Offset(side * 4f, -6f))
        }
    }
}
