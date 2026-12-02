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
            let wearingDetectionByte: UInt8
            let listeningMode: String
        }
        struct UpdateExpect: Decodable {
            let command: String
            let listeningMode: String
            let noiseCancelingLevel: Int
            let soundModes: String
            /// Outer nil: not checked. Inner nil: JSON null, the level must be unknown.
            let leftBattery: Int??
            let rightBattery: Int??
            let caseBattery: Int??

            enum CodingKeys: String, CodingKey {
                case command, listeningMode, noiseCancelingLevel, soundModes, leftBattery, rightBattery, caseBattery
            }

            init(from decoder: Decoder) throws {
                let c = try decoder.container(keyedBy: CodingKeys.self)
                command = try c.decode(String.self, forKey: .command)
                listeningMode = try c.decode(String.self, forKey: .listeningMode)
                noiseCancelingLevel = try c.decode(Int.self, forKey: .noiseCancelingLevel)
                soundModes = try c.decode(String.self, forKey: .soundModes)
                func level(_ key: CodingKeys) throws -> Int?? {
                    c.contains(key) ? .some(try c.decodeNil(forKey: key) ? nil : c.decode(Int.self, forKey: key)) : .none
                }
                leftBattery = try level(.leftBattery)
                rightBattery = try level(.rightBattery)
                caseBattery = try level(.caseBattery)
            }
        }
        struct Inbound: Decodable { let name: String; let hex: String; let expect: Expect }
        struct Update: Decodable { let name: String; let applyTo: Int; let hex: String; let expect: UpdateExpect }
        struct Invalid: Decodable { let name: String; let hex: String }
        let outbound: [Outbound]
        let inbound: [Inbound]
        let updates: [Update]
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
                XCTAssertEqual(state.wearingDetectionByte, e.wearingDetectionByte, i.name)
                XCTAssertEqual(state.listeningMode, mode(e.listeningMode), i.name)
            }
        }
    }

    func mode(_ name: String) -> ListeningMode? {
        ["noiseCanceling": .noiseCanceling, "transparency": .transparency, "normal": .normal][name]
    }

    func decodeOne(_ hex: String) throws -> Packet {
        var decoder = PacketDecoder()
        let packets = decoder.feed(Hex.decode(hex)!)
        XCTAssertEqual(packets.count, 1, hex)
        return try XCTUnwrap(packets.first)
    }

    func testUpdates() throws {
        for v in try loadVectors() {
            for u in v.updates {
                let base = try XCTUnwrap(BudsState(stateBody: try decodeOne(v.inbound[u.applyTo].hex).body))
                let packet = try decodeOne(u.hex)
                let e = u.expect
                XCTAssertEqual(packet.command, command(e.command), u.name)
                let state = base.applying(packet) ?? base
                XCTAssertEqual(state.listeningMode, mode(e.listeningMode), u.name)
                XCTAssertEqual(state.noiseCancelingLevel, e.noiseCancelingLevel, u.name)
                XCTAssertEqual(state.soundModes.map { Hex.encode($0.bytes) }, e.soundModes, u.name)
                if let left = e.leftBattery { XCTAssertEqual(state.left?.percent, left, u.name) }
                if let right = e.rightBattery { XCTAssertEqual(state.right?.percent, right, u.name) }
                if let caseLevel = e.caseBattery { XCTAssertEqual(state.caseBattery?.percent, caseLevel, u.name) }
            }
        }
    }

    func testSoundModesEditKeepsUnknownBytes() throws {
        let pushed = try XCTUnwrap(SoundModes(body: Hex.decode("0153000000ff00ff")!))
        XCTAssertEqual(Hex.encode(pushed.with(noiseCancelingLevel: 2).bytes), "0123000000ff00ff")
        XCTAssertEqual(Hex.encode(pushed.with(mode: .normal).bytes), "0253000000ff00ff")
        XCTAssertEqual(Hex.encode(pushed.with(noiseCancelingLevel: 9).bytes), "0153000000ff00ff")
        XCTAssertNil(SoundModes(body: Hex.decode("0350000000ff00ff")!))
        XCTAssertNil(SoundModes(body: Hex.decode("0050000000ff00")!))
    }

    func testFullStateKeepsPushedBytes() throws {
        let field = try loadVectors()[0].inbound[0].hex
        let base = try XCTUnwrap(BudsState(stateBody: try decodeOne(field).body))
        let pushed = try XCTUnwrap(base.applying(Packet(direction: .inbound, command: .soundModesUpdate, body: Hex.decode("01570000aaff00ff")!)))
        let refreshed = try XCTUnwrap(pushed.applying(try decodeOne(field)))
        XCTAssertEqual(refreshed.listeningMode, .noiseCanceling)
        XCTAssertEqual(Hex.encode(refreshed.soundModes!.bytes), "00570000aaff00ff")
    }

    func testUndecodedPushesAskForTheFullState() {
        XCTAssertTrue(BudsState.refreshTriggers.contains(Command(0x01, 0x02)))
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

    func testDefaultPolicyAllowsLevelAndModeChanges() {
        XCTAssertTrue(WritePolicy.levelWritesEnabledByDefault)
        XCTAssertTrue(WritePolicy.modeWritesEnabledByDefault)
        let nc5 = SoundModes.template(mode: .noiseCanceling, noiseCancelingLevel: 5, transparencyMode: 0)
        XCTAssertTrue(WritePolicy.allows(Packet(direction: .outbound, command: .requestState)))
        XCTAssertTrue(WritePolicy.allowsChange(from: nc5, to: nc5.with(noiseCancelingLevel: 3)))
        XCTAssertFalse(WritePolicy.allowsChange(from: nc5, to: nc5))
        XCTAssertTrue(WritePolicy.allowsChange(from: nc5, to: nc5.with(mode: .transparency)))
        XCTAssertTrue(WritePolicy.allowsChange(from: nc5, to: nc5.with(mode: .normal)))
        XCTAssertTrue(WritePolicy.allowsChange(from: nc5.with(mode: .normal), to: nc5))
        let transparency = nc5.with(mode: .transparency)
        XCTAssertFalse(WritePolicy.allowsChange(from: transparency, to: transparency.with(noiseCancelingLevel: 3)))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x01, 0x05))))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: .setSoundModes, body: [0, 0, 0, 0])))
    }

    func testFieldTestAllowsOnlyWellFormedSoundModes() {
        WritePolicy.fieldTestOverride = true
        defer { WritePolicy.fieldTestOverride = false }
        let nc5 = SoundModes.template(mode: .noiseCanceling, noiseCancelingLevel: 5, transparencyMode: 0)
        XCTAssertTrue(WritePolicy.allowsChange(from: nc5, to: nc5.with(mode: .transparency)))
        XCTAssertTrue(WritePolicy.allows(nc5.with(mode: .transparency).setPacket()))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: .setSoundModes, body: [0, 0, 0, 0])))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: .setSoundModes, body: Hex.decode("0000000000ff00ff")!)))
        XCTAssertFalse(WritePolicy.allows(Packet(direction: .outbound, command: Command(0x01, 0x81), body: [1])))
    }
}
