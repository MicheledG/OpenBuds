// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.model

/**
 * What the app does on its own after the control channel fails to open: it
 * only reopens the control channel, a few times with a growing wait, then
 * stops and waits for the user. It never drops the Bluetooth link to the
 * earbuds. The macOS app has the same type.
 * See adr/0016-bounded-control-channel-recovery.md.
 */
class ControlRecovery {
    /** Automatic reopens since the last success or user request. */
    var retries = 0
        private set

    /** The user asked to reconnect: automatic reopens start over. */
    fun userRequested() {
        retries = 0
    }

    /** The control channel opened. */
    fun opened() {
        retries = 0
    }

    /** An open failed. Returns the wait in ms before the next automatic reopen, or null to wait for the user. */
    fun failed(): Long? {
        if (retries >= RETRY_DELAYS_MS.size) return null
        return RETRY_DELAYS_MS[retries++]
    }

    companion object {
        val RETRY_DELAYS_MS = listOf(2_000L, 5_000L, 15_000L)
    }
}
