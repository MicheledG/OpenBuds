// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.model

/**
 * Whether the control channel still answers. The earbuds answer every
 * request and acknowledge every write; a socket can stay open while nothing
 * comes back (another device took the controls, or the channel dropped
 * without closing). So every send starts a wait, any packet from the earbuds
 * ends it, and a wait longer than [timeoutMs] means the controls are lost.
 * Checked only after the app sends something: no polling.
 * The macOS app has the same type. See adr/0018-controls-lost-shows-audio-only.md.
 */
class ControlLiveness(val timeoutMs: Long = TIMEOUT_MS) {
    /** When the oldest unanswered send went out, or null when all were answered. */
    var waitingSinceMs: Long? = null
        private set

    fun sent(nowMs: Long) {
        if (waitingSinceMs == null) waitingSinceMs = nowMs
    }

    fun received() {
        waitingSinceMs = null
    }

    fun isLost(nowMs: Long): Boolean = waitingSinceMs?.let { nowMs - it >= timeoutMs } ?: false

    companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
