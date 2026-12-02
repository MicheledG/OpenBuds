// SPDX-License-Identifier: GPL-3.0-or-later

import XCTest
@testable import OpenBudsKit

final class DevicePresenceTests: XCTestCase {
    private func state(left: Int?, right: Int?) -> BudsState {
        var s = BudsState(stateBody: [])!
        s.left = left.map { Battery(percent: $0, isCharging: false) }
        s.right = right.map { Battery(percent: $0, isCharging: false) }
        s.caseBattery = Battery(percent: 70, isCharging: false)
        return s
    }

    func testMapping() {
        XCTAssertEqual(DevicePresence(connected: false, state: state(left: 90, right: 90)), .disconnected)
        XCTAssertEqual(DevicePresence(connected: true, state: nil), .disconnected)
        XCTAssertEqual(DevicePresence(connected: true, state: state(left: nil, right: nil)), .inCase)
        XCTAssertEqual(DevicePresence(connected: true, state: state(left: 90, right: nil)), .leftOnly)
        XCTAssertEqual(DevicePresence(connected: true, state: state(left: nil, right: 80)), .rightOnly)
        XCTAssertEqual(DevicePresence(connected: true, state: state(left: 90, right: 80)), .both)
    }

    func testBatteryPushWithFFMeansInCase() {
        let s = state(left: 90, right: 90)
        let pushed = s.applying(Packet(direction: .inbound, command: .batteryUpdate, body: [0x09, 0xff, 0x07]))!
        XCTAssertEqual(DevicePresence(connected: true, state: pushed), .leftOnly)
    }

    func testSymbolsAreGeneric() {
        let all: [DevicePresence] = [.disconnected, .inCase, .leftOnly, .rightOnly, .both]
        for presence in all {
            XCTAssertFalse(presence.symbolName.contains("airpod"))
        }
    }
}

final class CallTransparencyTests: XCTestCase {
    func testSwitchesAndRestores() {
        var calls = CallTransparency()
        XCTAssertEqual(calls.callStarted(currentMode: .noiseCanceling), .transparency)
        XCTAssertEqual(calls.callEnded(currentMode: .transparency), .noiseCanceling)
    }

    func testAlreadyInTransparencyDoesNothing() {
        var calls = CallTransparency()
        XCTAssertNil(calls.callStarted(currentMode: .transparency))
        XCTAssertNil(calls.callEnded(currentMode: .transparency))
    }

    func testUserChangeDuringCallIsKept() {
        var calls = CallTransparency()
        _ = calls.callStarted(currentMode: .normal)
        calls.userChangedMode()
        XCTAssertNil(calls.callEnded(currentMode: .transparency))
    }

    func testModeChangedOnTheBudsDuringCallIsKept() {
        var calls = CallTransparency()
        _ = calls.callStarted(currentMode: .normal)
        XCTAssertNil(calls.callEnded(currentMode: .noiseCanceling))
    }

    func testRepeatedEventsAreIgnored() {
        var calls = CallTransparency()
        XCTAssertEqual(calls.callStarted(currentMode: .noiseCanceling), .transparency)
        XCTAssertNil(calls.callStarted(currentMode: .transparency))
        XCTAssertEqual(calls.callEnded(currentMode: .transparency), .noiseCanceling)
        XCTAssertNil(calls.callEnded(currentMode: .transparency))
    }
}
