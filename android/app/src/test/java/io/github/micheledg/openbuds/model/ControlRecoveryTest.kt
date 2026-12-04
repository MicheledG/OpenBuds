// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0016-bounded-control-channel-recovery.md: automatic recovery reopens
// only the control channel, a bounded number of times. The same cases as the
// macOS ControlRecoveryTests.
package io.github.micheledg.openbuds.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlRecoveryTest {
    @Test
    fun aChannelThatNeverOpensIsRetriedThreeTimesThenTheAppWaits() {
        val recovery = ControlRecovery()
        val delays = mutableListOf<Long>()
        while (true) {
            val delay = recovery.failed() ?: break
            delays += delay
            assertTrue("automatic recovery does not stop", delays.size < 10)
        }
        assertEquals(listOf(2_000L, 5_000L, 15_000L), delays)
        assertNull(recovery.failed())
    }

    @Test
    fun laterFailuresDoNotStartAnotherRoundOnTheirOwn() {
        val recovery = ControlRecovery()
        while (recovery.failed() != null) Unit
        repeat(5) { assertNull(recovery.failed()) }
    }

    @Test
    fun theUserStartsANewRound() {
        val recovery = ControlRecovery()
        while (recovery.failed() != null) Unit
        recovery.userRequested()
        assertEquals(2_000L, recovery.failed())
    }

    @Test
    fun aSuccessStartsANewRound() {
        val recovery = ControlRecovery()
        recovery.failed()
        recovery.failed()
        recovery.opened()
        assertEquals(2_000L, recovery.failed())
    }
}
