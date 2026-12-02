// SPDX-License-Identifier: GPL-3.0-or-later
// Runs protocol/test-vectors/*.json, shared with the Android tests.

import Foundation
import XCTest
@testable import OpenBudsKit

final class TestVectorTests: XCTestCase {
    struct Vectors: Decodable {
        struct Outbound: Decodable { let name: String; let command: String; let body: String; let hex: String }
        struct Expect: Decodable {
            let command: String
            let tlvCount: Int
            let leftBattery: Int
            let rightBattery: Int
            let caseBattery: Int
            let leftCharging: Bool
            let rightCharging: Bool
            let caseCharging: Bool
            let leftFirmware: String
            let rightFirmware: String
            let noiseCancelingLevel: Int
            let wearingDetection: Bool
        }
        struct Inbound: Decodable { let name: String; let hex: String; let expect: Expect }
        struct Invalid: Decodable { let name: String; let hex: String }
        let outbound: [Outbound]
        let inbound: [Inbound]
        let invalid: [Invalid]
    }

    func loadVectors() throws -> [Vectors] {
        let dir = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("protocol/test-vectors")
        let files = try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)
            .filter { $0.pathExtension == "json" }
        XCTAssertFalse(files.isEmpty)
        return try files.map { try JSONDecoder().decode(Vectors.self, from: Data(contentsOf: $0)) }
    }

    func command(_ hex: String) -> Command {
        let b = Hex.decode(hex)!
        return Command(b[0], b[1])
    }

    func testOutbound() throws {
        for v in try loadVectors() {
            for o in v.outbound {
                let packet = Packet(direction: .outbound, command: command(o.command), body: Hex.decode(o.body)!)
                XCTAssertEqual(Hex.encode(packet.bytes()), o.hex, o.name)
            }
        }
    }

    func testInbound() throws {
        for v in try loadVectors() {
            for i in v.inbound {
                var decoder = PacketDecoder()
                let packets = decoder.feed(Hex.decode(i.hex)!)
                XCTAssertEqual(packets.count, 1, i.name)
                guard let packet = packets.first else { continue }
                XCTAssertEqual(packet.command, command(i.expect.command), i.name)
                let state = try XCTUnwrap(BudsState(stateBody: packet.body), i.name)
                let e = i.expect
                XCTAssertEqual(state.entries.count, e.tlvCount, i.name)
                XCTAssertEqual(state.left, Battery(percent: e.leftBattery, isCharging: e.leftCharging), i.name)
                XCTAssertEqual(state.right, Battery(percent: e.rightBattery, isCharging: e.rightCharging), i.name)
                XCTAssertEqual(state.caseBattery, Battery(percent: e.caseBattery, isCharging: e.caseCharging), i.name)
                XCTAssertEqual(state.leftFirmware, e.leftFirmware, i.name)
                XCTAssertEqual(state.rightFirmware, e.rightFirmware, i.name)
                XCTAssertEqual(state.noiseCancelingLevel, e.noiseCancelingLevel, i.name)
                XCTAssertEqual(state.wearingDetection, e.wearingDetection, i.name)
            }
        }
    }

    func testInvalidPacketsAreDropped() throws {
        for v in try loadVectors() {
            for i in v.invalid {
                var decoder = PacketDecoder()
                XCTAssertTrue(decoder.feed(Hex.decode(i.hex)!).isEmpty, i.name)
            }
        }
    }

    func testDecoderReassemblesSplitAndConcatenatedPackets() throws {
        let bytes = Hex.decode(try loadVectors()[0].inbound[0].hex)!
        var decoder = PacketDecoder()
        XCTAssertTrue(decoder.feed([0x00, 0x42] + bytes.prefix(20)).isEmpty)
        XCTAssertEqual(decoder.feed(bytes.dropFirst(20) + bytes).count, 2)
    }

    func testOnlyTheStateRequestIsAllowedWhileWritesAreDisabled() {
        XCTAssertTrue(WritePolicy.allows(Packet(direction: .outbound, command: .requestState)))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x06, 0x81), body: [0, 0, 0, 0])))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x01, 0x05))))
    }
}
