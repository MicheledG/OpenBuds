// SPDX-License-Identifier: GPL-3.0-or-later
// docs/design/resume-from-case.md: the resume rules.

import XCTest
@testable import OpenBudsKit

final class CaseResumeTests: XCTestCase {
    private let t0 = Date(timeIntervalSince1970: 1_000_000)
    private func at(_ seconds: TimeInterval) -> Date { t0.addingTimeInterval(seconds) }

    /// Both buds worn and playing.
    private func playingWithBothOut() -> CaseResume {
        var machine = CaseResume()
        _ = machine.presence(.both, at: at(0))
        machine.playback(true, at: at(0))
        return machine
    }

    func testResumesOnceWhenTheRemovedBudGoesIntoTheCase() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(11))
        XCTAssertTrue(machine.isArmed)
        XCTAssertTrue(machine.presence(.rightOnly, at: at(40)))
        XCTAssertFalse(machine.isArmed)
        XCTAssertFalse(machine.presence(.rightOnly, at: at(41)))
    }

    func testArmsWhenThePauseIsSeenBeforeTheSignal() {
        var machine = playingWithBothOut()
        machine.playback(false, at: at(10))
        machine.budSignal(at: at(12))
        XCTAssertTrue(machine.presence(.leftOnly, at: at(20)))
    }

    func testAPauseFarFromABudSignalIsTheUsers() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(14))
        XCTAssertFalse(machine.isArmed)
        XCTAssertFalse(machine.presence(.rightOnly, at: at(20)))
    }

    func testDoesNotResumeAfterTwoMinutes() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(10))
        XCTAssertFalse(machine.presence(.rightOnly, at: at(131)))
    }

    func testPlaybackInBetweenCancels() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(10))
        machine.playback(true, at: at(20))
        machine.playback(false, at: at(30))
        XCTAssertFalse(machine.presence(.rightOnly, at: at(40)))
    }

    func testBothBudsInTheCaseCancels() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(10))
        XCTAssertFalse(machine.presence(.inCase, at: at(20)))
        XCTAssertFalse(machine.presence(.rightOnly, at: at(25)))
    }

    func testNeedsBothBudsOutWhenPaused() {
        var machine = CaseResume()
        _ = machine.presence(.leftOnly, at: at(0))
        machine.playback(true, at: at(0))
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(10))
        XCTAssertFalse(machine.isArmed)
        XCTAssertFalse(machine.presence(.inCase, at: at(20)))
    }

    func testStoppingWithoutHavingPlayedDoesNotArm() {
        var machine = CaseResume()
        _ = machine.presence(.both, at: at(0))
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(10))
        XCTAssertFalse(machine.isArmed)
    }
}
