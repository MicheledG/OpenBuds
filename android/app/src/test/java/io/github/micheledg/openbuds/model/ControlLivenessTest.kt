// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0018-controls-lost-shows-audio-only.md: an unanswered send marks the
// controls as lost. The same cases as the macOS ControlLivenessTests.
package io.github.micheledg.openbuds.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlLivenessTest {
    @Test
    fun anAnsweredSendKeepsTheControls() {
        val l = ControlLiveness()
        l.sent(0)
        l.received()
        assertFalse(l.isLost(60_000))
    }

    @Test
    fun anUnansweredSendLosesTheControlsAfterTheTimeout() {
        val l = ControlLiveness()
        l.sent(1_000)
        assertFalse(l.isLost(1_000 + ControlLiveness.TIMEOUT_MS - 1))
        assertTrue(l.isLost(1_000 + ControlLiveness.TIMEOUT_MS))
    }

    @Test
    fun laterSendsDoNotPushTheDeadlineBack() {
        val l = ControlLiveness()
        l.sent(0)
        l.sent(4_000)
        assertTrue(l.isLost(ControlLiveness.TIMEOUT_MS))
    }

    @Test
    fun nothingSentIsNeverLost() {
        assertFalse(ControlLiveness().isLost(1_000_000))
    }
}
