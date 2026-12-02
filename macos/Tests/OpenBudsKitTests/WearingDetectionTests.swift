// SPDX-License-Identifier: GPL-3.0-or-later
// The wearing detection ("Pause when removed") write stays off in the apps
// until its field test passes (docs/research/probe-plan.md, step 2c).

import XCTest
@testable import OpenBudsKit

final class WearingDetectionTests: XCTestCase {
    private let state: BudsState = {
        var s = BudsState()
        s.wearingDetection = true
        s.wearingDetectionByte = 2
        return s
    }()

    override func tearDown() {
        WritePolicy.fieldTestOverride = false
        WritePolicy.untestedControlsEnabled = []
    }

    func testPacketShape() {
        XCTAssertEqual(Hex.encode(WritePolicy.wearingDetectionPacket(enabled: false).bytes()), "08ee00000001810b000083")
        XCTAssertEqual(Hex.encode(WritePolicy.wearingDetectionPacket(enabled: true).bytes()), "08ee00000001810b000184")
    }

    func testOffInTheAppsUntilTheFieldTest() {
        XCTAssertFalse(WritePolicy.wearingWritesEnabledByDefault)
        XCTAssertFalse(WritePolicy.canSetWearingDetection(state, profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.allows(WritePolicy.wearingDetectionPacket(enabled: false), profile: .libertyBuds2))
        XCTAssertFalse(MenuAvailability(connectedModes: SoundModes(body: [0, 0x50, 0, 0, 0, 0xff, 0, 0xff]), state: state).canSetWearingDetection)
    }

    func testFieldTestOverrideAllowsOnlyWellFormedPacketsToVerifiedModels() {
        WritePolicy.fieldTestOverride = true
        XCTAssertTrue(WritePolicy.canSetWearingDetection(state, profile: .libertyBuds2))
        XCTAssertTrue(WritePolicy.allows(WritePolicy.wearingDetectionPacket(byte: 2), profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.allows(WritePolicy.wearingDetectionPacket(byte: 3), profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: .setWearingDetection, body: [0, 0]), profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.canSetWearingDetection(BudsState(), profile: .libertyBuds2), "no toggle before the earbuds report it")
        XCTAssertTrue(MenuAvailability(connectedModes: SoundModes(body: [0, 0x50, 0, 0, 0, 0xff, 0, 0xff]), state: state).canSetWearingDetection)
    }

    func testNeverForUnverifiedOrUnknownModels() {
        WritePolicy.fieldTestOverride = true
        let p40i = DeviceCatalog.profile(modelCode: "A3955")!
        WritePolicy.untestedControlsEnabled = [p40i.modelCode]
        for profile in [p40i, DeviceProfile.unknown()] {
            XCTAssertFalse(WritePolicy.canSetWearingDetection(state, profile: profile))
            XCTAssertFalse(WritePolicy.allows(WritePolicy.wearingDetectionPacket(enabled: true), profile: profile))
        }
    }

    func testEntry58KeepsTheRawByte() {
        let body = Hex.decode("3a0102")!
        XCTAssertEqual(BudsState(stateBody: body)?.wearingDetectionByte, 2)
        XCTAssertEqual(BudsState(stateBody: body)?.wearingDetection, true)
    }
}
