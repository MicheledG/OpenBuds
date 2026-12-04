// SPDX-License-Identifier: GPL-3.0-or-later
// An unanswered send marks the controls as lost. The same cases as the
// Android ControlLivenessTest. See adr/0018-controls-lost-shows-audio-only.md.

import XCTest
@testable import OpenBudsKit

final class ControlLivenessTests: XCTestCase {
    func testAnAnsweredSendKeepsTheControls() {
        var l = ControlLiveness()
        l.sent(at: 0)
        l.received()
        XCTAssertFalse(l.isLost(at: 60))
    }

    func testAnUnansweredSendLosesTheControlsAfterTheTimeout() {
        var l = ControlLiveness()
        l.sent(at: 1)
        XCTAssertFalse(l.isLost(at: 1 + ControlLiveness.defaultTimeout - 0.001))
        XCTAssertTrue(l.isLost(at: 1 + ControlLiveness.defaultTimeout))
    }

    func testLaterSendsDoNotPushTheDeadlineBack() {
        var l = ControlLiveness()
        l.sent(at: 0)
        l.sent(at: 4)
        XCTAssertTrue(l.isLost(at: ControlLiveness.defaultTimeout))
    }

    func testNothingSentIsNeverLost() {
        XCTAssertFalse(ControlLiveness().isLost(at: 1_000_000))
    }
}
