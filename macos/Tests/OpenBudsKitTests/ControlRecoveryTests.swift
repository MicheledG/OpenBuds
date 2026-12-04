// SPDX-License-Identifier: GPL-3.0-or-later
// Automatic recovery reopens only the control channel, a bounded number of
// times. The same cases as the Android ControlRecoveryTest.
// See adr/0016-bounded-control-channel-recovery.md.

import XCTest
@testable import OpenBudsKit

final class ControlRecoveryTests: XCTestCase {
    func testAChannelThatNeverOpensIsRetriedThreeTimesThenTheAppWaits() {
        var recovery = ControlRecovery()
        var delays: [Double] = []
        while let delay = recovery.failed() {
            delays.append(delay)
            XCTAssertLessThan(delays.count, 10, "automatic recovery does not stop")
            if delays.count >= 10 { break }
        }
        XCTAssertEqual(delays, [2, 5, 15])
        XCTAssertNil(recovery.failed())
    }

    func testLaterFailuresDoNotStartAnotherRoundOnTheirOwn() {
        var recovery = ControlRecovery()
        while recovery.failed() != nil {}
        for _ in 0..<5 { XCTAssertNil(recovery.failed()) }
    }

    func testTheUserStartsANewRound() {
        var recovery = ControlRecovery()
        while recovery.failed() != nil {}
        recovery.userRequested()
        XCTAssertEqual(recovery.failed(), 2)
    }

    func testASuccessStartsANewRound() {
        var recovery = ControlRecovery()
        _ = recovery.failed()
        _ = recovery.failed()
        recovery.opened()
        XCTAssertEqual(recovery.failed(), 2)
    }
}
