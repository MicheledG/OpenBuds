// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

private val READABLE_WIDTH = 640.dp

/** Wide enough for the earbuds beside their controls: a phone on its side, a tablet, an open foldable. */
@Composable
fun isWide(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

/** Too low for a tall title bar: a phone on its side. */
@Composable
fun isLow(): Boolean = LocalConfiguration.current.screenHeightDp < 480

/** The margin that keeps a single column at a readable width in the middle of a wide screen. */
@Composable
fun sideMargin(width: Dp = READABLE_WIDTH): Dp =
    ((LocalConfiguration.current.screenWidthDp.dp - width) / 2).coerceAtLeast(16.dp)
