// SPDX-License-Identifier: GPL-3.0-or-later
// Runs protocol/test-vectors/profiles/*.json, shared with the Android tests.
// See adr/0007-device-profiles-for-soundcore-models.md.

import Foundation
import XCTest
@testable import OpenBudsKit

final class ProfileVectorTests: XCTestCase {
    private var vectors: [[String: Any]] = []

    override func setUpWithError() throws {
        let dir = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("protocol/test-vectors/profiles")
        let files = try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)
            .filter { $0.pathExtension == "json" }
        XCTAssertFalse(files.isEmpty)
        vectors = try files.map { try JSONSerialization.jsonObject(with: Data(contentsOf: $0)) as! [String: Any] }
        WritePolicy.untestedControlsEnabled = []
    }

    override func tearDown() {
        WritePolicy.untestedControlsEnabled = []
    }

    private func items(_ key: String) -> [[String: Any]] {
        vectors.flatMap { $0[key] as? [[String: Any]] ?? [] }
    }

    private func profile(_ model: String) -> DeviceProfile {
        model == "unknown" ? .unknown() : DeviceCatalog.profile(modelCode: model)!
    }

    private func packet(_ hex: String) -> Packet {
        var decoder = PacketDecoder()
        let packets = decoder.feed(Hex.decode(hex)!)
        XCTAssertEqual(packets.count, 1, hex)
        return packets[0]
    }

    private func mode(_ name: Any?) -> ListeningMode? {
        switch name as? String {
        case "noiseCanceling": return .noiseCanceling
        case "transparency": return .transparency
        case "normal": return .normal
        default: return nil
        }
    }

    /// JSON null and a missing key both mean nil.
    private func int(_ value: Any?) -> Int? { value as? Int }

    func testDetection() {
        for item in items("detection") {
            let name = item["name"] as! String
            let found = DeviceCatalog.detect(
                serviceUUID: item["serviceUUID"] as? String,
                bluetoothName: item["bluetoothName"] as? String,
                serialNumber: item["serialNumber"] as? String
            )
            XCTAssertEqual(found.modelCode, item["model"] as? String, name)
            XCTAssertEqual(found.support.rawValue, item["support"] as? String, name)
        }
    }

    func testStates() {
        for item in items("states") {
            let name = item["name"] as! String
            let p = packet(item["hex"] as! String)
            XCTAssertEqual(p.command, .requestState, name)
            let state = BudsState().applying(p, profile: profile(item["model"] as! String))
            if item["rejected"] as? Bool == true {
                XCTAssertNil(state, name)
                continue
            }
            guard let state, let e = item["expect"] as? [String: Any] else { return XCTFail(name) }
            XCTAssertEqual(state.left?.percent, int(e["leftBattery"]), name)
            XCTAssertEqual(state.right?.percent, int(e["rightBattery"]), name)
            XCTAssertEqual(state.caseBattery?.percent, int(e["caseBattery"]), name)
            XCTAssertEqual(state.left?.isCharging, e["leftCharging"] as? Bool, name)
            XCTAssertEqual(state.right?.isCharging, e["rightCharging"] as? Bool, name)
            XCTAssertEqual(state.listeningMode, mode(e["listeningMode"]), name)
            XCTAssertEqual(state.noiseCancelingLevel, int(e["noiseCancelingLevel"]), name)
            if e["writable"] as? Bool == false {
                XCTAssertFalse(WritePolicy.canSetMode(state.soundModes, profile: profile(item["model"] as! String)), name)
            }
            if let digits = item["modelDigits"] as? String {
                XCTAssertEqual(BudsState.modelDigits(stateBody: p.body), digits, name)
            }
        }
    }

    func testPushes() {
        for item in items("pushes") {
            let name = item["name"] as! String
            let next = BudsState().applying(packet(item["hex"] as! String), profile: profile(item["model"] as! String))
            if item["ignored"] as? Bool == true {
                XCTAssertNil(next, name)
                continue
            }
            guard let next, let e = item["expect"] as? [String: Any] else { return XCTFail(name) }
            if e.keys.contains("listeningMode") {
                XCTAssertEqual(next.listeningMode, mode(e["listeningMode"]), name)
                XCTAssertEqual(next.noiseCancelingLevel, int(e["noiseCancelingLevel"]), name)
                XCTAssertEqual(next.soundModes.map { Hex.encode($0.bytes) }, e["soundModes"] as? String, name)
            }
            if e.keys.contains("leftBattery") {
                XCTAssertEqual(next.left?.percent, int(e["leftBattery"]), name)
                XCTAssertEqual(next.right?.percent, int(e["rightBattery"]), name)
            }
        }
    }

    func testWrites() {
        for item in items("writes") {
            let name = item["name"] as! String
            let p = profile(item["model"] as! String)
            WritePolicy.untestedControlsEnabled = item["untestedEnabled"] as? Bool == true ? [p.modelCode] : []
            guard let current = SoundModes(body: Hex.decode(item["current"] as! String)!, layout: p.soundModes) else {
                return XCTFail(name)
            }
            var target = current
            if let m = mode(item["mode"]) { target = target.with(mode: m) }
            if let level = item["level"] as? Int { target = target.with(noiseCancelingLevel: level) }
            let allowed = WritePolicy.allowsChange(from: current, to: target, profile: p)
                && WritePolicy.allows(target.setPacket(), profile: p)
            XCTAssertEqual(allowed, item["allowed"] as? Bool, name)
            if let hex = item["hex"] as? String {
                XCTAssertEqual(Hex.encode(target.setPacket().bytes()), hex, name)
            }
        }
    }

    func testEveryProfileIsWellFormed() {
        var codes = Set<String>()
        for p in DeviceCatalog.all {
            XCTAssertTrue(codes.insert(p.modelCode).inserted, "duplicate \(p.modelCode)")
            XCTAssertFalse(p.names.isEmpty, p.modelCode)
            XCTAssertEqual(DeviceCatalog.detect(serviceUUID: "0cf12d31-fac3-4553-bd80-d6832e7\(p.modelCode.lowercased())"), p)
            XCTAssertEqual(p.support == .verified, p.modelCode == "D1206", "only the Liberty Buds 2 is verified")
        }
    }

    func testUnknownProfileNeverWrites() {
        WritePolicy.untestedControlsEnabled = ["unknown"]
        let unknown = DeviceProfile.unknown()
        XCTAssertFalse(WritePolicy.profileAllowsWrites(unknown))
        XCTAssertFalse(WritePolicy.allows(SoundModes(body: Hex.decode("0150000000ff00ff")!)!.setPacket(), profile: unknown))
        XCTAssertTrue(WritePolicy.allows(Packet(direction: .outbound, command: .requestState), profile: unknown))
    }
}
