// SPDX-License-Identifier: GPL-3.0-or-later
// The quick view's backdrop: blur and a light dim, or a stronger dim alone.
// See adr/0023-quick-view-looks-like-a-system-layer.md.
package io.github.micheledg.openbuds.model

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickViewBackdropTest {
    @Test
    fun blurAndALightDimWhenAndroidCanBlur() {
        val shown = QuickViewBackdrop.of(blurEnabled = true, density = 3f, progress = 1f)
        assertEquals(96, shown.blurRadiusPx)
        assertEquals(QuickViewBackdrop.DIM_WITH_BLUR, shown.dimAmount, 0.001f)
    }

    @Test
    fun aStrongerDimAloneWhenItCannot() {
        val shown = QuickViewBackdrop.of(blurEnabled = false, density = 3f, progress = 1f)
        assertEquals(0, shown.blurRadiusPx)
        assertEquals(QuickViewBackdrop.DIM_WITHOUT_BLUR, shown.dimAmount, 0.001f)
    }

    @Test
    fun bothFadeWithTheMotion() {
        assertEquals(QuickViewBackdrop(0, 0f), QuickViewBackdrop.of(true, 3f, 0f))
        assertEquals(48, QuickViewBackdrop.of(true, 3f, 0.5f).blurRadiusPx)
        assertEquals(QuickViewBackdrop(0, 0f), QuickViewBackdrop.of(false, 3f, -1f))
    }
}
