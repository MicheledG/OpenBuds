// SPDX-License-Identifier: GPL-3.0-or-later
// Decides when to ask the earbuds for their full state. There is no polling:
// the state is read when the channel opens, after a push the app cannot apply,
// and when someone looks (screen on, app, tile), at most once per interval.
// See adr/0008-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.model

class RefreshGate(private val minIntervalMs: Long = 30_000) {
    private var last: Long? = null

    /** Whether a look at [now] should read the state again. */
    fun isStale(now: Long): Boolean = last.let { it == null || now - it >= minIntervalMs }

    fun requested(now: Long) {
        last = now
    }

    fun reset() {
        last = null
    }
}
