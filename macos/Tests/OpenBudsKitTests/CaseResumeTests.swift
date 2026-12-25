// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0011-resume-playback-when-a-bud-goes-into-the-case.md: the resume rules.
// The Android CaseResumeTest runs the same cases.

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
        XCTAssertTrue(machine.isArmed)
        machine.playback(false, at: at(11))
        XCTAssertTrue(machine.pauseSeen)
        XCTAssertTrue(machine.presence(.rightOnly, at: at(40)))
        XCTAssertFalse(machine.isArmed)
        XCTAssertFalse(machine.presence(.rightOnly, at: at(41)))
    }

    func testArmsWhenThePauseIsSeenBeforeTheSignal() {
        var machine = playingWithBothOut()
        machine.playback(false, at: at(10))
        machine.budSignal(at: at(12))
        XCTAssertTrue(machine.isArmed)
        XCTAssertTrue(machine.presence(.leftOnly, at: at(20)))
    }

    /// Apps that keep their audio output running for a while after a pause.
    func testALateStopStillCountsAsThePause() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(25))
        XCTAssertTrue(machine.presence(.rightOnly, at: at(40)))
    }

    func testNoResumeWhenTheOutputNeverStopped() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10))
        XCTAssertFalse(machine.presence(.rightOnly, at: at(40)))
        XCTAssertFalse(machine.isArmed)
    }

    func testAPauseLongBeforeABudSignalIsTheUsers() {
        var machine = playingWithBothOut()
        machine.playback(false, at: at(10))
        machine.budSignal(at: at(30))
        XCTAssertFalse(machine.isArmed)
        XCTAssertFalse(machine.presence(.rightOnly, at: at(40)))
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
        XCTAssertFalse(machine.isArmed)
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

    func testNeedsBothBudsOutWhenTheBudLeavesTheEar() {
        var machine = CaseResume()
        _ = machine.presence(.leftOnly, at: at(0))
        machine.playback(true, at: at(0))
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(10))
        XCTAssertFalse(machine.isArmed)
        XCTAssertFalse(machine.presence(.inCase, at: at(20)))
    }

    func testNothingPlayedNothingArmed() {
        var machine = CaseResume()
        _ = machine.presence(.both, at: at(0))
        machine.budSignal(at: at(10))
        machine.playback(false, at: at(10))
        XCTAssertFalse(machine.isArmed)
    }

    /// The case push and the state read that shows the bud in the case come
    /// after the ear push; a second signal while armed changes nothing.
    func testASecondSignalWhileArmedKeepsTheArming() {
        var machine = playingWithBothOut()
        machine.budSignal(at: at(10), detail: "01 bc")
        machine.playback(false, at: at(11))
        machine.budSignal(at: at(30), detail: "01 02")
        XCTAssertTrue(machine.presence(.leftOnly, at: at(31)))
    }

    func testEveryStepIsNoted() {
        var lines: [String] = []
        var machine = CaseResume()
        machine.onNote = { lines.append($0) }
        _ = machine.presence(.both, at: at(0))
        machine.playback(true, at: at(0))
        machine.budSignal(at: at(10), detail: "01 bc")
        machine.playback(false, at: at(11))
        _ = machine.presence(.rightOnly, at: at(20))
        XCTAssertTrue(lines.contains { $0.hasPrefix("armed: bud signal 01 bc while media played") }, "\(lines)")
        XCTAssertTrue(lines.contains { $0.hasPrefix("pause seen") }, "\(lines)")
        XCTAssertTrue(lines.last?.hasSuffix("right still out: resume") == true, "\(lines)")
    }

    // The control channel was not open when the bud left the ear.

    private func state(left: Bool = true, right: Bool = true, _ mode: ListeningMode?) -> BudsState {
        var s = BudsState()
        if left { s.left = Battery(percent: 80, isCharging: false) }
        if right { s.right = Battery(percent: 80, isCharging: false) }
        s.listeningMode = mode
        return s
    }

    func testAStateReadAfterThePauseTellsWhetherABudLeftTheEar() {
        let before = state(.noiseCanceling)
        XCTAssertTrue(CaseResume.budLeftEar(before: before, after: state(.normal)), "the earbuds switch to Off by themselves")
        XCTAssertTrue(CaseResume.budLeftEar(before: before, after: state(left: false, .normal)), "already in the case")
        XCTAssertFalse(CaseResume.budLeftEar(before: before, after: state(.noiseCanceling)), "paused by hand")
        XCTAssertFalse(CaseResume.budLeftEar(before: before, after: state(left: false, right: false, .normal)))
        XCTAssertFalse(CaseResume.budLeftEar(before: state(.normal), after: state(.normal)), "cannot tell")
        XCTAssertFalse(CaseResume.budLeftEar(before: state(left: false, .noiseCanceling), after: state(left: false, .normal)))
    }

    func testAMissedSignalSeenInTheNextStateStillResumes() {
        var machine = playingWithBothOut()
        machine.playback(false, at: at(100))
        machine.budSignal(at: at(102))
        XCTAssertTrue(machine.presence(.rightOnly, at: at(102)))
    }
}
