// SPDX-License-Identifier: GPL-3.0-or-later
// The wearing detection ("Pause when removed") write: on for the Liberty Buds 2
// after the field test (docs/research/probe-plan.md, step 2c), write-only
// because the earbuds do not report the setting.

import XCTest
@testable import OpenBudsKit

final class WearingDetectionTests: XCTestCase {
    private let state: BudsState = {
        var s = BudsState()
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

    func testOnForTheLibertyBuds2AfterTheFieldTest() {
        XCTAssertTrue(WritePolicy.wearingWritesEnabledByDefault)
        XCTAssertTrue(WritePolicy.canSetWearingDetection(state, profile: .libertyBuds2))
        XCTAssertTrue(WritePolicy.allows(WritePolicy.wearingDetectionPacket(enabled: false), profile: .libertyBuds2))
        XCTAssertTrue(WritePolicy.allows(WritePolicy.wearingDetectionPacket(enabled: true), profile: .libertyBuds2))
        XCTAssertTrue(MenuAvailability(connectedModes: SoundModes(body: [0, 0x50, 0, 0, 0, 0xff, 0, 0xff]), state: state).canSetWearingDetection)
    }

    func testOnlyWellFormedPacketsWhenConnected() {
        XCTAssertFalse(WritePolicy.canSetWearingDetection(nil, profile: .libertyBuds2), "no buttons before the earbuds are connected")
        XCTAssertTrue(WritePolicy.allows(WritePolicy.wearingDetectionPacket(byte: 2), profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.allows(WritePolicy.wearingDetectionPacket(byte: 3), profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: .setWearingDetection, body: [0, 0]), profile: .libertyBuds2))
        XCTAssertFalse(MenuAvailability(connectedModes: nil, state: state).canSetWearingDetection)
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

    func testEntry58KeepsTheRawByteOnly() {
        // Entry 58 does not follow the setting, so the state never claims a value for it.
        XCTAssertEqual(BudsState(stateBody: Hex.decode("3a0102")!)?.wearingDetectionByte, 2)
    }

    func testByteDiffNamesTheTLVEntry() {
        let before = Hex.decode("01020a0b3a0102")!
        let after = Hex.decode("01020a0c3a010003")!
        XCTAssertEqual(TLV.byteDiff(before, after), [
            ByteChange(offset: 3, entryType: 1, part: .value(1), before: 0x0b, after: 0x0c),
            ByteChange(offset: 6, entryType: 0x3a, part: .value(0), before: 0x02, after: 0x00),
            ByteChange(offset: 7, entryType: nil, part: nil, before: nil, after: 0x03),
        ])
        XCTAssertTrue(TLV.byteDiff(before, before).isEmpty)
    }

    func testProbeQueriesAreReadOnlyAndGated() {
        defer { WritePolicy.probeQueriesEnabled = false }
        let q = WritePolicy.probeQueries[0].packet
        XCTAssertEqual(Hex.encode(q.bytes()), "08ee00000041080b000852")
        XCTAssertFalse(WritePolicy.allows(q, profile: .libertyBuds2), "off unless the probe enables it")
        WritePolicy.probeQueriesEnabled = true
        for query in WritePolicy.probeQueries {
            XCTAssertFalse(query.packet.command.isWrite, query.label)
            XCTAssertTrue(WritePolicy.allows(query.packet, profile: .libertyBuds2), query.label)
            XCTAssertFalse(WritePolicy.allows(query.packet, profile: .unknown()), query.label)
        }
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x41, 0x88), body: [0x08, 0x00]), profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x02, 0x01)), profile: .libertyBuds2))
    }
}
