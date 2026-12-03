// SPDX-License-Identifier: GPL-3.0-or-later
// Wearing detection ("Pause when removed") on the Liberty Buds 2: written
// with 01 81, read from state entry 27 byte 1 or with 41 08 08
// (docs/research/probe-plan.md, steps 2c and 2d).

import XCTest
@testable import OpenBudsKit

final class WearingDetectionTests: XCTestCase {
    private let state: BudsState = {
        var s = BudsState()
        s.wearingDetection = true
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
        XCTAssertFalse(WritePolicy.canSetWearingDetection(nil, profile: .libertyBuds2), "no toggle before the earbuds are connected")
        XCTAssertFalse(WritePolicy.canSetWearingDetection(BudsState(), profile: .libertyBuds2), "no toggle before the earbuds report it")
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

    func testEntry27Byte1IsTheSetting() {
        XCTAssertEqual(BudsState(stateBody: Hex.decode("1b050801000000")!)?.wearingDetection, true)
        XCTAssertEqual(BudsState(stateBody: Hex.decode("1b050800000000")!)?.wearingDetection, false)
        XCTAssertNil(BudsState(stateBody: Hex.decode("1b050802000000")!)?.wearingDetection)
        XCTAssertNil(BudsState(stateBody: Hex.decode("3a0102")!)?.wearingDetection, "entry 58 is not the setting")
    }

    func testOnlyTheVerifiedModelReadsIt() {
        let packet = Packet(direction: .inbound, command: .requestState, body: Hex.decode("0302016404020164240100250102")! + Hex.decode("1b050801000000")!)
        XCTAssertEqual(BudsState().applying(packet, profile: .libertyBuds2)?.wearingDetection, true)
        XCTAssertNil(BudsState().applying(packet, profile: .unknown())?.wearingDetection)
        XCTAssertNil(BudsState().applying(packet, profile: DeviceCatalog.profile(modelCode: "A3955")!)?.wearingDetection)
    }

    func testQueryAnswerFillsInWhenTheStateLacksEntry27() {
        XCTAssertEqual(Hex.encode(WritePolicy.wearingDetectionQueryPacket.bytes()), "08ee00000041080b000852")
        XCTAssertTrue(WritePolicy.allows(WritePolicy.wearingDetectionQueryPacket, profile: .libertyBuds2))
        XCTAssertFalse(WritePolicy.allows(WritePolicy.wearingDetectionQueryPacket, profile: .unknown()))
        let answer = Packet(direction: .inbound, command: .wearingDetectionQuery, body: [0x08, 0x00])
        guard let afterAnswer = BudsState().applying(answer, profile: .libertyBuds2) else { return XCTFail() }
        XCTAssertEqual(afterAnswer.wearingDetection, false)
        XCTAssertNil(BudsState().applying(answer, profile: .unknown()))
        XCTAssertNil(BudsState().applying(Packet(direction: .inbound, command: .wearingDetectionQuery, body: [0x00, 0x01]), profile: .libertyBuds2))
        // A later state without entry 27 keeps the answer; one with it wins.
        let without = Packet(direction: .inbound, command: .requestState, body: Hex.decode("03020164")!)
        XCTAssertEqual(afterAnswer.applying(without, profile: .libertyBuds2)?.wearingDetection, false)
        let with = Packet(direction: .inbound, command: .requestState, body: Hex.decode("030201641b050801000000")!)
        XCTAssertEqual(afterAnswer.applying(with, profile: .libertyBuds2)?.wearingDetection, true)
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
        let q = WritePolicy.probeQueries[1].packet
        XCTAssertEqual(Hex.encode(q.bytes()), "08ee00000041080b00004a")
        XCTAssertFalse(WritePolicy.allows(q, profile: .libertyBuds2), "off unless the probe enables it")
        WritePolicy.probeQueriesEnabled = true
        for query in WritePolicy.probeQueries {
            XCTAssertFalse(query.packet.command.isWrite, query.label)
            XCTAssertTrue(WritePolicy.allows(query.packet, profile: .libertyBuds2), query.label)
            XCTAssertFalse(WritePolicy.allows(query.packet, profile: .unknown()), query.label)
        }
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x41, 0x88), body: [0x02, 0x00]), profile: .libertyBuds2), "LDAC stays off the catalogue")
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x02, 0x01)), profile: .libertyBuds2))
    }
}
