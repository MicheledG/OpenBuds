// SPDX-License-Identifier: GPL-3.0-or-later
// The translatable names of the earbud settings; the protocol keeps only ids
// (see adr/0024-italian-and-per-app-language.md).
package io.github.micheledg.openbuds.ui

import androidx.annotation.StringRes
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.BudSide
import io.github.micheledg.openbuds.protocol.Gesture

object Labels {
    @StringRes
    fun side(side: BudSide): Int = when (side) {
        BudSide.Left -> R.string.left
        BudSide.Right -> R.string.right
    }

    @StringRes
    fun gesture(gesture: Gesture): Int = when (gesture) {
        Gesture.Single -> R.string.gesture_single
        Gesture.Double -> R.string.gesture_double
        Gesture.Triple -> R.string.gesture_triple
        Gesture.Long -> R.string.gesture_long
    }

    /** By the action's id in the protocol (SettingsWrite.TOUCH_ACTIONS). */
    @StringRes
    fun touchAction(id: Int): Int = when (id) {
        0x06 -> R.string.touch_play_pause
        0x03 -> R.string.touch_next
        0x02 -> R.string.touch_previous
        0x00 -> R.string.touch_volume_up
        0x01 -> R.string.touch_volume_down
        0x04 -> R.string.touch_listening_mode
        0x05 -> R.string.touch_assistant
        0x0F -> R.string.touch_none
        else -> R.string.touch_other
    }

    /** By the preset's position (Equalizer.PRESETS); anything else is the custom curve. */
    @StringRes
    fun equalizer(id: Int): Int = when (id) {
        0 -> R.string.equalizer_signature
        1 -> R.string.equalizer_clear_vocals
        2 -> R.string.equalizer_powerful_bass
        3 -> R.string.equalizer_soothing_calm
        4 -> R.string.equalizer_balanced
        else -> R.string.equalizer_custom
    }
}
