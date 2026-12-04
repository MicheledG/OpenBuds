// SPDX-License-Identifier: GPL-3.0-or-later
// When the app takes the earbuds' one control channel and when it lets it go,
// including control moving between this Mac and a phone. The same cases as
// the Android ControlSessionTest. See docs/design/control-handover.md and
// adr/0019-control-handover-between-devices.md.

import XCTest
@testable import OpenBudsKit

/// The earbuds: one control channel, refused while another device holds it.
private final class Earbuds {
    var holder: String?
    func open(_ by: String) -> Bool {
        if holder == nil || holder == by { holder = by; return true }
        return false
    }
    func close(_ by: String) { if holder == by { holder = nil } }
}

/// One device running the app, applying the session's effects to the earbuds.
private struct Device {
    let name: String
    var session = ControlSession()
    var opens = 0

    init(_ name: String) { self.name = name }

    mutating func apply(_ effect: ControlSession.Effect?, _ buds: Earbuds) {
        switch effect {
        case .open?:
            opens += 1
            if buds.open(name) { session.opened() } else { session.refused() }
        case .close?:
            buds.close(name)
        case nil:
            break
        }
    }

    mutating func tick(_ now: Double, _ buds: Earbuds) { apply(session.tick(at: now), buds) }
}

final class ControlSessionTests: XCTestCase {
    func testTheWindowTakesTheChannelAndLetsItGoAfterTheLinger() {
        var s = ControlSession()
        XCTAssertEqual(s.uiOpened(at: 0), .open)
        s.opened()
        XCTAssertNil(s.tick(at: 100), "held while the window is open")
        s.uiClosed(at: 100)
        XCTAssertEqual(s.nextTick(at: 100), 100 + ControlSession.linger)
        XCTAssertNil(s.tick(at: 110))
        XCTAssertEqual(s.tick(at: 116), .close)
        XCTAssertEqual(s.control, .released)
        XCTAssertNil(s.nextTick(at: 116))
    }

    func testARefusalSettlesWithoutRetries() {
        var s = ControlSession()
        XCTAssertEqual(s.linkUp(at: 0), .open)
        s.refused()
        XCTAssertEqual(s.control, .elsewhere)
        XCTAssertTrue(s.showsElsewhere)
        XCTAssertFalse(s.refusedAfterUserAsked)
        for t in stride(from: 0.0, through: 600, by: 1) { XCTAssertNil(s.tick(at: t)) }
        XCTAssertNil(s.nextTick(at: 600), "nothing scheduled: no retry")
    }

    func testOnlyATriggerTriesAgainAndTheScreenStaysOnAudioOnlyMeanwhile() {
        var s = ControlSession()
        _ = s.linkUp(at: 0)
        s.refused()
        XCTAssertEqual(s.uiOpened(at: 10), .open)
        XCTAssertTrue(s.showsElsewhere, "no flicker to Connecting while the window's attempt runs")
        XCTAssertFalse(s.takingControl)
        XCTAssertNil(s.uiOpened(at: 10.1), "one attempt per trigger")
        s.refused()
        XCTAssertEqual(s.userAction(at: 20), .open)
        XCTAssertTrue(s.takingControl)
        s.refused()
        XCTAssertTrue(s.refusedAfterUserAsked)
    }

    func testCallsAndPlaybackKeepTheChannel() {
        var s = ControlSession()
        _ = s.linkUp(at: 0)
        s.opened()
        s.playbackChanged(playing: true, at: 5)
        XCTAssertNil(s.tick(at: 1000))
        s.playbackChanged(playing: false, at: 1000)
        XCTAssertNil(s.tick(at: 1059), "a removed bud can still go in the case")
        s.callChanged(active: true, at: 1059)
        XCTAssertNil(s.tick(at: 2000))
        s.callChanged(active: false, at: 2000)
        XCTAssertNil(s.tick(at: 2014))
        XCTAssertEqual(s.tick(at: 2015), .close)
    }

    func testALostChannelIsNotReopened() {
        var s = ControlSession()
        _ = s.uiOpened(at: 0)
        s.opened()
        s.lost()
        XCTAssertEqual(s.control, .elsewhere)
        XCTAssertNil(s.tick(at: 100))
        XCTAssertNil(s.nextTick(at: 100))
    }

    func testTheLinkGoingDownForgetsEverything() {
        var s = ControlSession()
        _ = s.userAction(at: 0)
        s.refused()
        s.linkDown()
        XCTAssertEqual(s.control, .released)
        XCTAssertFalse(s.showsElsewhere)
        XCTAssertEqual(s.linkUp(at: 50), .open)
    }

    // MARK: Two devices, one channel

    func testControlMovesFromThePhoneToTheMacOnceThePhoneAppCloses() {
        let buds = Earbuds()
        var phone = Device("phone"), mac = Device("mac")
        phone.apply(phone.session.uiOpened(at: 0), buds)
        XCTAssertEqual(buds.holder, "phone")
        mac.apply(mac.session.linkUp(at: 1), buds)
        XCTAssertEqual(mac.session.control, .elsewhere, "the Mac settles in audio only")
        // The Mac does not retry while the phone holds it.
        for t in stride(from: 1.0, through: 120, by: 1) { mac.tick(t, buds); phone.tick(t, buds) }
        XCTAssertEqual(mac.opens, 1)
        phone.session.uiClosed(at: 120)
        phone.tick(135, buds)
        XCTAssertNil(buds.holder, "the phone lets go after the linger")
        mac.apply(mac.session.userAction(at: 140), buds)
        XCTAssertEqual(buds.holder, "mac")
        XCTAssertEqual(mac.session.control, .held)
    }

    func testTakeControlHereFailsCalmlyWhileTheOtherAppIsOpen() {
        let buds = Earbuds()
        var phone = Device("phone"), mac = Device("mac")
        phone.apply(phone.session.uiOpened(at: 0), buds)
        mac.apply(mac.session.uiOpened(at: 1), buds)
        mac.apply(mac.session.userAction(at: 2), buds)
        XCTAssertTrue(mac.session.refusedAfterUserAsked)
        XCTAssertEqual(buds.holder, "phone")
        XCTAssertEqual(phone.session.control, .held, "the holder is not disturbed")
    }

    func testBothDevicesConnectingAtOnceEndWithOneHolderAndNoLoop() {
        let buds = Earbuds()
        var phone = Device("phone"), mac = Device("mac")
        phone.apply(phone.session.linkUp(at: 0), buds)
        mac.apply(mac.session.linkUp(at: 0), buds)
        XCTAssertEqual(buds.holder, "phone")
        XCTAssertEqual(mac.session.control, .elsewhere)
        for t in stride(from: 0.0, through: 30, by: 1) { phone.tick(t, buds); mac.tick(t, buds) }
        XCTAssertNil(buds.holder, "the phone let go: nobody uses it")
        XCTAssertEqual(mac.opens + phone.opens, 2)
        mac.apply(mac.session.uiOpened(at: 40), buds)
        XCTAssertEqual(buds.holder, "mac")
    }

    func testTheMacTakesItBackWhenItsPanelOpensAfterThePhoneLetGo() {
        let buds = Earbuds()
        var phone = Device("phone"), mac = Device("mac")
        mac.apply(mac.session.uiOpened(at: 0), buds)
        mac.session.uiClosed(at: 5)
        mac.tick(20, buds)
        XCTAssertNil(buds.holder)
        phone.apply(phone.session.userAction(at: 25), buds)
        XCTAssertEqual(buds.holder, "phone", "a tile tap on the phone takes it")
        mac.apply(mac.session.uiOpened(at: 30), buds)
        XCTAssertEqual(mac.session.control, .elsewhere)
        phone.tick(39, buds)
        XCTAssertNotNil(buds.holder, "the tap's linger")
        phone.tick(40, buds)
        XCTAssertNil(buds.holder)
        mac.apply(mac.session.userAction(at: 42), buds)
        XCTAssertEqual(buds.holder, "mac")
    }

    // MARK: Giving the controls to another device

    func testGivingTheControlsAwayLetsGoAtOnceEvenWithTheWindowOpen() {
        let buds = Earbuds()
        var mac = Device("mac"), phone = Device("phone")
        mac.apply(mac.session.uiOpened(at: 0), buds)
        mac.apply(mac.session.handOff(at: 5), buds)
        XCTAssertNil(buds.holder, "let go although the Settings window is open")
        XCTAssertTrue(mac.session.handedOff)
        XCTAssertNil(mac.session.uiOpened(at: 6), "opening the panel does not take them back")
        XCTAssertNil(mac.session.linkUp(at: 7), "nor the earbuds reconnecting")
        phone.apply(phone.session.uiOpened(at: 20), buds)
        XCTAssertEqual(buds.holder, "phone", "the phone takes them on its next use")
        mac.apply(mac.session.userAction(at: 30), buds)
        XCTAssertEqual(mac.session.control, .elsewhere, "Move controls here while the phone app is open")
        XCTAssertFalse(mac.session.handedOff)
    }

    func testMoveControlsHereAfterGivingThemAway() {
        let buds = Earbuds()
        var mac = Device("mac")
        mac.apply(mac.session.uiOpened(at: 0), buds)
        mac.apply(mac.session.handOff(at: 1), buds)
        mac.apply(mac.session.userAction(at: 2), buds)
        XCTAssertEqual(buds.holder, "mac")
        XCTAssertNil(mac.session.tick(at: 100), "held again while the window is open")
    }

    func testTheLinkGoingDownForgetsAHandOff() {
        var s = ControlSession()
        _ = s.handOff(at: 0)
        s.linkDown()
        XCTAssertFalse(s.handedOff)
        XCTAssertEqual(s.linkUp(at: 1), .open)
    }

    func testAnOpenThatLandsAfterGivingTheControlsAwayLetsGoAtOnce() {
        var s = ControlSession()
        XCTAssertEqual(s.uiOpened(at: 0), .open)
        XCTAssertEqual(s.handOff(at: 0.5), .close, "closes the open under way, if it can")
        XCTAssertEqual(s.opened(), .close)
        XCTAssertEqual(s.control, .released)
        XCTAssertTrue(s.handedOff)
    }
}
