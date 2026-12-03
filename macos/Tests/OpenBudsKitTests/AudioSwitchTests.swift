// SPDX-License-Identifier: GPL-3.0-or-later
// The switch sequences. See adr/0014-switch-audio-and-disconnect-this-device.md.

import XCTest
@testable import OpenBudsKit

final class AudioSwitchTests: XCTestCase {
    // Fake addresses.
    let host: [UInt8] = [0x00, 0x11, 0x22, 0x33, 0x44, 0x55]
    let phone: [UInt8] = [0x66, 0x77, 0x88, 0x99, 0xAA, 0xBB]
    let laptop: [UInt8] = [0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F]

    func testTheOtherDeviceIsTheOneOtherConnectedDevice() {
        let list = [
            Multipoint.Device(isConnected: true, address: host, name: "Mac"),
            Multipoint.Device(isConnected: false, address: laptop, name: "Laptop"),
            Multipoint.Device(isConnected: true, address: phone, name: "Phone"),
        ]
        XCTAssertEqual(AudioSwitch.other(in: list, isHost: { $0 == self.host })?.address, phone)
    }

    func testNoOtherWithoutTheHostOrWithTwoOthers() {
        let others = [
            Multipoint.Device(isConnected: true, address: laptop, name: "Laptop"),
            Multipoint.Device(isConnected: true, address: phone, name: "Phone"),
        ]
        XCTAssertNil(AudioSwitch.other(in: others, isHost: { $0 == self.host }))
        let both = others + [Multipoint.Device(isConnected: true, address: host, name: "Mac")]
        XCTAssertNil(AudioSwitch.other(in: both, isHost: { $0 == self.host }))
    }

    func testSequences() {
        XCTAssertEqual(AudioSwitch.steps(.reconnect, host: host, other: phone), [.send(.connect(address: phone))])
        XCTAssertEqual(AudioSwitch.steps(.bounceOther, host: host, other: phone),
                       [.send(.disconnect(address: phone)), .wait(seconds: 3), .send(.connect(address: phone))])
        XCTAssertEqual(AudioSwitch.steps(.bounceSelf, host: host, other: phone),
                       [.send(.disconnect(address: host)), .wait(seconds: 3), .reopenHostLink])
        XCTAssertEqual(AudioSwitch.steps(.closeLink, host: host, other: phone).first, .closeHostLink)
        XCTAssertTrue(AudioSwitch.Method.dropSelf.dropsHost)
        XCTAssertFalse(AudioSwitch.Method.bounceOther.dropsHost)
    }

    func testEveryWriteIsAllowedOnTheLibertyBuds2() {
        for method in AudioSwitch.Method.allCases {
            for case .send(let w) in AudioSwitch.steps(method, host: host, other: phone) {
                XCTAssertTrue(WritePolicy.allows(w.packet, profile: .libertyBuds2), method.rawValue)
            }
        }
    }
}
