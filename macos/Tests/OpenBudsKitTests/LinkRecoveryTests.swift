// SPDX-License-Identifier: GPL-3.0-or-later
// Automatic recovery after a failed open never loops.
// See adr/0004-macos-menu-bar-app.md criterion 10.

import XCTest
@testable import OpenBudsKit

final class LinkRecoveryTests: XCTestCase {
    /// Drives the policy like the app does when every open fails the same
    /// way: counts automatic opens and link resets until it stops on its own.
    private func runUntilStopped(_ recovery: inout LinkRecovery, timedOut: Bool) -> (opens: Int, resets: Int) {
        var opens = 0, resets = 0
        while true {
            opens += 1
            if recovery.beginOpen(byUser: false) { resets += 1 }
            guard recovery.failed(timedOut: timedOut) != nil else { break }
            XCTAssertLessThan(opens, 20, "automatic recovery does not stop")
            if opens >= 20 { break }
        }
        return (opens, resets)
    }

    func testAChannelThatKeepsTimingOutResetsTheLinkOnceThenWaitsForTheUser() {
        var recovery = LinkRecovery()
        // The first open (from the connect notification) times out.
        XCTAssertFalse(recovery.beginOpen(byUser: false))
        XCTAssertEqual(recovery.failed(timedOut: true), LinkRecovery.resetDelay)
        // The one automatic reset, which times out too: no further attempt.
        XCTAssertTrue(recovery.beginOpen(byUser: false))
        XCTAssertNil(recovery.failed(timedOut: true))
    }

    func testTheEarbudsReconnectingDoNotEarnAnotherAutomaticReset() {
        var recovery = LinkRecovery()
        _ = runUntilStopped(&recovery, timedOut: true)
        // Each later connect notification opens once, without a reset.
        for _ in 0..<5 {
            XCTAssertFalse(recovery.beginOpen(byUser: false))
            XCTAssertNil(recovery.failed(timedOut: true))
        }
    }

    func testAutomaticRecoveryAlwaysStops() {
        for timedOut in [true, false] {
            var recovery = LinkRecovery()
            let run = runUntilStopped(&recovery, timedOut: timedOut)
            XCTAssertLessThanOrEqual(run.resets, 1)
            XCTAssertLessThanOrEqual(run.opens, LinkRecovery.retryDelays.count + 1)
        }
    }

    func testOtherFailuresRetryAPlainOpenAFewTimesThenStop() {
        var recovery = LinkRecovery()
        var delays: [Double] = []
        while true {
            XCTAssertFalse(recovery.beginOpen(byUser: false))
            guard let delay = recovery.failed(timedOut: false) else { break }
            delays.append(delay)
        }
        XCTAssertEqual(delays, LinkRecovery.retryDelays)
    }

    func testTheUserCanResetAStuckLinkOnce() {
        var recovery = LinkRecovery()
        _ = runUntilStopped(&recovery, timedOut: true)
        // Waiting for the user, after a timeout: Connect resets the link.
        recovery.userRequested()
        XCTAssertTrue(recovery.beginOpen(byUser: true))
        // It did not help: no automatic reset follows the user's.
        XCTAssertNil(recovery.failed(timedOut: true))
    }

    func testAUserOpenThatTimesOutGetsOneAutomaticReset() {
        // A plain open by the user that times out.
        var fresh = LinkRecovery()
        fresh.userRequested()
        XCTAssertFalse(fresh.beginOpen(byUser: true))
        XCTAssertEqual(fresh.failed(timedOut: true), LinkRecovery.resetDelay)
        XCTAssertTrue(fresh.beginOpen(byUser: false))
        XCTAssertNil(fresh.failed(timedOut: true))
    }

    func testASuccessDoesNotGiveTheAutomaticResetBack() {
        var recovery = LinkRecovery()
        XCTAssertFalse(recovery.beginOpen(byUser: false))
        _ = recovery.failed(timedOut: true)
        XCTAssertTrue(recovery.beginOpen(byUser: false))
        recovery.opened()
        // The channel closes and the next open times out: no second reset.
        XCTAssertFalse(recovery.beginOpen(byUser: false))
        XCTAssertNil(recovery.failed(timedOut: true))
        XCTAssertFalse(recovery.beginOpen(byUser: false))
    }
}
