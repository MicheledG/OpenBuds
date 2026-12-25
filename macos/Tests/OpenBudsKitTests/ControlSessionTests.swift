// SPDX-License-Identifier: GPL-3.0-or-later
// When the app takes the earbuds' one control channel and when it lets it go,
// including control moving between this Mac and a phone. The same cases as
// the Android ControlSessionTest. See docs/design/control-handover.md and
// adr/0025-controls-follow-the-device-in-use.md.

import XCTest
@testable import OpenBudsKit

/// The earbuds: one control channel, refused while another device holds it.
private final class Earbuds {
    var holder: String?
    func open(_ by: String) -> Bool {
        if holder == nil { holder = by }
        return holder == by
    }
    func close(_ by: String) { if holder == by { holder = nil } }
}

/// One device running the app, applying the session's effects to the earbuds.
private struct Device {
    let name: String
    var session = ControlSession()
    var opens = 0

    init(_ name: String) { self.name = name }

    mutating func apply(_ effect: ControlSession.Effect?, at now: Double, _ buds: Earbuds) {
        switch effect {
        case .open?:
            opens += 1
            if buds.open(name) {
                apply(session.opened(at: now), at: now, buds)
                session.answered()
            } else {
                session.refused(at: now)
            }
        case .close?:
            buds.close(name)
        case nil:
            break
        }
    }

    /// Runs the timer the app would set, up to `now`.
    mutating func run(to now: Double, _ buds: Earbuds) {
        guard let due = session.nextTick(at: now), due <= now else { return }
        apply(session.tick(at: now), at: now, buds)
    }
}

/// SplitMix64: the randomised test runs the same way every time.
private struct SeededGenerator: RandomNumberGenerator {
    private var state: UInt64

    init(seed: UInt64) { state = seed }

    mutating func next() -> UInt64 {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return z ^ (z >> 31)
    }
}

final class ControlSessionTests: XCTestCase {
    private var buds = Earbuds()
    private var phone = Device("phone")
    private var mac = Device("mac")

    override func setUp() {
        super.setUp()
        buds = Earbuds()
        phone = Device("phone")
        mac = Device("mac")
    }

    private func run(from: Double, to: Double) {
        for t in stride(from: from, through: to, by: 0.25) {
            phone.run(to: t, buds)
            mac.run(to: t, buds)
        }
    }

    // MARK: One device

    func testThePanelTakesTheChannelAndLetsItGoAfterTheLinger() {
        var s = ControlSession()
        XCTAssertEqual(s.uiOpened(), .open)
        s.opened(at: 0)
        XCTAssertNil(s.tick(at: 100), "held while the panel is open")
        s.uiClosed(at: 100)
        XCTAssertEqual(s.nextTick(at: 100), 100 + ControlSession.linger)
        XCTAssertNil(s.tick(at: 100 + ControlSession.linger - 0.001))
        XCTAssertEqual(s.tick(at: 100 + ControlSession.linger), .close)
        XCTAssertEqual(s.control, .released)
        XCTAssertNil(s.nextTick(at: 200))
    }

    func testARefusalWithNobodyLookingEndsWithTheWindow() {
        var s = ControlSession()
        XCTAssertEqual(s.linkUp(at: 0), .open)
        s.refused(at: 0)
        var opens = 0
        var now = 0.0
        while let next = s.nextTick(at: now) {
            now = next
            guard now <= ControlSession.linkWindow else {
                XCTFail("asks forever")
                break
            }
            if s.tick(at: now) == .open {
                opens += 1
                s.refused(at: now)
            }
        }
        XCTAssertTrue((3...10).contains(opens), "asked again \(opens) times")
        XCTAssertEqual(s.control, .elsewhere)
        XCTAssertFalse(s.isWaiting(at: now))
    }

    func testAnOpenPanelAsksAgainQuietlyAndSlowsDown() {
        var s = ControlSession()
        _ = s.uiOpened()
        s.refused(at: 0)
        XCTAssertEqual(s.nextTick(at: 0), 1)
        XCTAssertNil(s.tick(at: 0.999))
        XCTAssertEqual(s.tick(at: 1), .open)
        XCTAssertTrue(s.showsElsewhere, "no flicker to Connecting")
        XCTAssertFalse(s.takingControl)
        for _ in 0..<20 { s.refused(at: 1) }
        XCTAssertEqual(s.nextTick(at: 1), 9, "a minute of asking did not help")
        XCTAssertTrue(s.looksStuck)
        s.uiClosed(at: 2)
        XCTAssertNil(s.nextTick(at: 3), "nobody looks: nothing is asked")
    }

    func testTheUsersRequestShowsOnceAndItsExplanationStaysThroughTheRepeats() {
        var s = ControlSession()
        _ = s.uiOpened()
        s.refused(at: 0)
        XCTAssertFalse(s.refusedAfterUserAsked)
        XCTAssertEqual(s.userAction(at: 0.1), .open)
        XCTAssertTrue(s.takingControl)
        s.refused(at: 0.2)
        XCTAssertTrue(s.refusedAfterUserAsked)
        XCTAssertEqual(s.tick(at: 1.2), .open)
        XCTAssertFalse(s.takingControl, "a quiet repeat")
        XCTAssertTrue(s.refusedAfterUserAsked)
        s.opened(at: 2)
        s.answered()
        XCTAssertFalse(s.refusedAfterUserAsked)
        XCTAssertFalse(s.showsElsewhere)
    }

    func testAnOldRequestDoesNotComeBackOnTheNextVisit() {
        var s = ControlSession()
        _ = s.uiOpened()
        s.refused(at: 0)
        _ = s.userAction(at: 0)
        s.refused(at: 0)
        s.uiClosed(at: ControlSession.userWindow)
        XCTAssertEqual(s.uiOpened(), .open)
        s.refused(at: 600)
        XCTAssertFalse(s.refusedAfterUserAsked)
    }

    func testAUserWhoAsksDuringAQuietRepeatSeesIt() {
        var s = ControlSession()
        _ = s.uiOpened()
        XCTAssertNil(s.userAction(at: 0.1), "one open at a time")
        XCTAssertTrue(s.takingControl)
    }

    func testAClaimThatCannotStartIsNotRepeated() {
        var s = ControlSession()
        _ = s.uiOpened()
        s.refused(at: 0)
        _ = s.tick(at: 1)
        s.notStarted()
        XCTAssertEqual(s.control, .released)
        XCTAssertNil(s.nextTick(at: 2))
        XCTAssertEqual(s.uiOpened(), .open, "the next look tries again")
    }

    func testTheReadAfterTheLinkComesUpLetsGoALingerAfterItOpens() {
        var s = ControlSession()
        _ = s.linkUp(at: 0)
        s.opened(at: 1)
        XCTAssertNil(s.tick(at: 5))
        XCTAssertEqual(s.tick(at: 6), .close)
    }

    func testACallTakesItAtBothEndsForTheModeChange() {
        var s = ControlSession()
        XCTAssertEqual(s.callEdge(at: 0), .open)
        s.opened(at: 1)
        XCTAssertNil(s.tick(at: 10), "the mode changes 3 s in")
        XCTAssertEqual(s.tick(at: 1 + ControlSession.callHold), .close)
        XCTAssertEqual(s.callEdge(at: 600), .open)
    }

    func testARemovedBudHoldsTheChannelUntilItCanReachTheCase() {
        var s = ControlSession()
        _ = s.playbackStopped(at: 0)
        s.opened(at: 1)
        s.hold(at: 2, for: ControlSession.removedBudHold)
        XCTAssertNil(s.tick(at: 46))
        XCTAssertEqual(s.tick(at: 47), .close)
    }

    func testAChannelThatOpensButNeverAnswersSlowsDown() throws {
        var s = ControlSession()
        _ = s.uiOpened()
        var now = 0.0
        for _ in 0..<20 {
            s.opened(at: now)
            now += 5
            s.lost(at: now)
            now = try XCTUnwrap(s.nextTick(at: now))
            XCTAssertEqual(s.tick(at: now), .open)
        }
        s.lost(at: now)
        XCTAssertEqual(s.nextTick(at: now), now + 8)
    }

    func testALostChannelWithNobodyLookingStaysClosed() {
        var s = ControlSession()
        _ = s.linkUp(at: 0)
        s.opened(at: 0)
        s.lost(at: 1)
        XCTAssertNil(s.nextTick(at: 1))
    }

    func testTheLinkGoingDownForgetsEverything() {
        var s = ControlSession()
        _ = s.userAction(at: 0)
        s.refused(at: 0)
        s.linkDown()
        XCTAssertEqual(s.control, .released)
        XCTAssertFalse(s.showsElsewhere)
        XCTAssertNil(s.nextTick(at: 1))
        XCTAssertEqual(s.linkUp(at: 50), .open)
    }

    // MARK: Two devices, one channel

    func testTheControlsMoveToTheOpenAppWhenTheOtherOneCloses() {
        phone.apply(phone.session.uiOpened(), at: 0, buds)
        mac.apply(mac.session.uiOpened(), at: 1, buds)
        run(from: 1, to: 60)
        XCTAssertEqual(buds.holder, "phone", "the holder is not disturbed")
        phone.session.uiClosed(at: 60)
        run(from: 60, to: 74)
        XCTAssertEqual(buds.holder, "mac", "without a click on the Mac")
    }

    func testMusicOnTheMacLeavesTheControlsToThePhone() {
        mac.apply(mac.session.linkUp(at: 0), at: 0, buds)
        run(from: 0, to: 10)
        phone.apply(phone.session.userAction(at: 60), at: 60, buds)
        XCTAssertEqual(buds.holder, "phone")
    }

    func testATileTapRightAfterTheMacWasUsedWaitsForItsLinger() {
        mac.apply(mac.session.uiOpened(), at: 0, buds)
        mac.session.uiClosed(at: 5)
        phone.apply(phone.session.userAction(at: 5), at: 5, buds)
        XCTAssertEqual(buds.holder, "mac")
        run(from: 5, to: 12)
        XCTAssertEqual(buds.holder, "phone")
    }

    func testBothDevicesConnectingAtOnceAreReadOneAfterTheOther() {
        phone.apply(phone.session.linkUp(at: 0), at: 0, buds)
        mac.apply(mac.session.linkUp(at: 0), at: 0, buds)
        XCTAssertEqual(buds.holder, "phone")
        run(from: 0, to: 10)
        XCTAssertEqual(buds.holder, "mac")
        run(from: 10, to: 60)
        XCTAssertNil(buds.holder)
        XCTAssertEqual(mac.session.control, .released, "both ended as Connected")
        XCTAssertEqual(phone.session.control, .released)
    }

    // MARK: Giving the controls to another device

    func testGivingTheControlsAwayLetsGoAtOnceUntilTheAppIsUsedAgain() {
        mac.apply(mac.session.uiOpened(), at: 0, buds)
        mac.apply(mac.session.handOff(), at: 5, buds)
        XCTAssertNil(buds.holder, "let go although the panel is open")
        XCTAssertTrue(mac.session.handedOff)
        run(from: 5, to: 60)
        XCTAssertNil(buds.holder, "the open panel does not take them back")
        XCTAssertNil(mac.session.uiOpened(takesBack: false), "nor a window that is no new visit")
        XCTAssertNil(mac.session.linkUp(at: 60), "nor the earbuds reconnecting")
        XCTAssertNil(mac.session.playbackStopped(at: 60), "nor a pause")
        mac.session.uiClosed(at: 61)
        mac.apply(mac.session.uiOpened(), at: 90, buds)
        XCTAssertEqual(buds.holder, "mac", "a new visit does")
        XCTAssertFalse(mac.session.handedOff)
    }

    func testTheDeviceThatWaitsGetsTheControlsGivenAway() {
        mac.apply(mac.session.uiOpened(), at: 0, buds)
        phone.apply(phone.session.uiOpened(), at: 1, buds)
        mac.apply(mac.session.handOff(), at: 10, buds)
        run(from: 10, to: 15)
        XCTAssertEqual(buds.holder, "phone")
        mac.apply(mac.session.userAction(at: 20), at: 20, buds)
        XCTAssertEqual(mac.session.control, .elsewhere)
        XCTAssertFalse(mac.session.handedOff)
    }

    func testMoveControlsHereAfterGivingThemAway() {
        mac.apply(mac.session.uiOpened(), at: 0, buds)
        mac.apply(mac.session.handOff(), at: 1, buds)
        mac.apply(mac.session.userAction(at: 2), at: 2, buds)
        XCTAssertEqual(buds.holder, "mac")
        run(from: 2, to: 100)
        XCTAssertEqual(buds.holder, "mac", "held again while the panel is open")
    }

    func testAnOpenThatLandsAfterGivingTheControlsAwayLetsGoAtOnce() {
        var s = ControlSession()
        XCTAssertEqual(s.uiOpened(), .open)
        XCTAssertEqual(s.handOff(), .close)
        XCTAssertEqual(s.opened(at: 0.5), .close)
        XCTAssertEqual(s.control, .released)
        XCTAssertTrue(s.handedOff)
    }

    /// Whatever happened before, a few seconds after one device alone is in use
    /// it has the controls, and a while after nobody uses anything nobody has
    /// them.
    func testTheControlsAlwaysFollowTheDeviceInUse() {
        for seed in 0..<400 {
            var random = SeededGenerator(seed: UInt64(seed))
            let buds = Earbuds()
            var devices = [Device("phone"), Device("mac")]
            var open = [false, false]
            // Whole milliseconds, so that time does not drift.
            var ms = 0
            var now: Double { Double(ms) / 1000 }
            func advance(_ duration: Int) {
                let end = ms + duration
                while ms < end {
                    ms += 100
                    for i in devices.indices { devices[i].run(to: now, buds) }
                }
            }
            for _ in 0..<60 {
                let d = Int.random(in: 0..<2, using: &random)
                switch Int.random(in: 0..<9, using: &random) {
                case 0, 1:
                    if !open[d] {
                        open[d] = true
                        devices[d].apply(devices[d].session.uiOpened(), at: now, buds)
                    }
                case 2, 3:
                    if open[d] {
                        open[d] = false
                        devices[d].session.uiClosed(at: now)
                    }
                case 4:
                    devices[d].apply(devices[d].session.userAction(at: now), at: now, buds)
                case 5:
                    devices[d].apply(devices[d].session.playbackStopped(at: now), at: now, buds)
                case 6:
                    devices[d].apply(devices[d].session.callEdge(at: now), at: now, buds)
                case 7:
                    devices[d].apply(devices[d].session.handOff(), at: now, buds)
                default:
                    if devices[d].session.control == .held {
                        buds.close(devices[d].name)
                        devices[d].session.lost(at: now)
                    }
                }
                advance(Int.random(in: 0..<8000, using: &random))
                XCTAssertLessThanOrEqual(
                    devices.filter { $0.session.control == .held }.count, 1, "seed \(seed): two holders")
            }
            let used = Int.random(in: 0..<2, using: &random)
            let other = 1 - used
            if open[other] { devices[other].session.uiClosed(at: now) }
            if open[used] { devices[used].session.uiClosed(at: now) }
            devices[used].apply(devices[used].session.uiOpened(), at: now, buds)
            advance(30_000)
            XCTAssertEqual(buds.holder, devices[used].name, "seed \(seed): the device in use")
            devices[used].session.uiClosed(at: now)
            advance(60_000)
            XCTAssertNil(buds.holder, "seed \(seed): nobody")
        }
    }
}
