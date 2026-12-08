// SPDX-License-Identifier: GPL-3.0-or-later
// What sits behind the quick view: the screen blurred and lightly dimmed, like
// the shade and the system's own popups, or a stronger dim alone when Android
// cannot blur (blur turned off, battery saver, a device without it). Both fade
// with the panel. See adr/0023-quick-view-looks-like-a-system-layer.md.
package io.github.micheledg.openbuds.model

data class QuickViewBackdrop(val blurRadiusPx: Int, val dimAmount: Float) {
    companion object {
        /** Blur radius behind the window, in dp; converted with the screen density. */
        const val BLUR_RADIUS_DP = 32f
        const val DIM_WITH_BLUR = 0.3f
        const val DIM_WITHOUT_BLUR = 0.6f

        /** The backdrop at [progress] (0 hidden, 1 shown) of the enter or exit motion. */
        fun of(blurEnabled: Boolean, density: Float, progress: Float): QuickViewBackdrop {
            val p = progress.coerceIn(0f, 1f)
            return if (blurEnabled) {
                QuickViewBackdrop((BLUR_RADIUS_DP * density * p).toInt(), DIM_WITH_BLUR * p)
            } else {
                QuickViewBackdrop(0, DIM_WITHOUT_BLUR * p)
            }
        }
    }
}
