// SPDX-License-Identifier: GPL-3.0-or-later
// Runs protocol/test-vectors/settings/*.json, shared with the Android tests:
// the settings writes, the settings decode and the multipoint device list.
// See adr/0012-earbud-settings-beyond-listening-mode.md.

import Foundation
import XCTest
@testable import OpenBudsKit

final class SettingsVectorTests: XCTestCase {
    private var vectors: [[String: Any]] = []

    override func setUpWithError() throws {
        let dir = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("protocol/test-vectors/settings")
        let files = try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)
            .filter { $0.pathExtension == "json" }
        XCTAssertFalse(files.isEmpty)
        vectors = try files.map { try JSONSerialization.jsonObject(with: Data(contentsOf: $0)) as! [String: Any] }
    }

    private func bytes(_ hex: Any?) -> [UInt8] { Hex.decode(hex as! String)! }
    private func command(_ hex: Any?) -> Command { let b = bytes(hex); return Command(b[0], b[1]) }

    private func side(_ s: Any?) -> SettingsWrite.Side { (s as! String) == "left" ? .left : .right }
    private func gesture(_ s: Any?) -> SettingsWrite.Gesture {
        switch s as! String {
        case "single": return .single
        case "double": return .double
        case "triple": return .triple
        default: return .long
        }
    }

    private func write(_ v: [String: Any]) -> SettingsWrite {
        switch v["kind"] as! String {
        case "find": return .findEarbuds(left: v["left"] as! Bool, right: v["right"] as! Bool)
        case "tone": return .tone(SettingsWrite.Tone(rawValue: UInt8(v["id"] as! Int))!, on: v["on"] as! Bool)
        case "switch": return .featureSwitch(SettingsWrite.Switch(rawValue: UInt8(v["id"] as! Int))!, on: v["on"] as! Bool)
        case "touch": return .touch(side: side(v["side"]), gesture: gesture(v["gesture"]),
                                    bothBuds: UInt8(v["both"] as! Int), oneBud: UInt8(v["one"] as! Int))
        case "autoOff": return .autoPowerOff(minutes: v["minutes"] as? Int)
        case "disconnect": return .disconnect(address: bytes(v["address"]))
        default: return .connect(address: bytes(v["address"]))
        }
    }

    func testWrites() {
        for file in vectors {
            for v in file["writes"] as! [[String: Any]] {
                let w = write(v)
                XCTAssertEqual(Hex.encode(w.packet.bytes()), v["hex"] as? String, v["name"] as! String)
                XCTAssertTrue(WritePolicy.allows(w.packet, profile: .libertyBuds2), v["name"] as! String)
            }
            for v in file["refused"] as! [[String: Any]] {
                let p = Packet(direction: .outbound, command: command(v["command"]), body: bytes(v["body"]))
                XCTAssertFalse(WritePolicy.allows(p, profile: .libertyBuds2), v["why"] as! String)
            }
        }
    }

    func testSettingsDecode() {
        for file in vectors {
            for v in file["settings"] as! [[String: Any]] {
                let name = v["name"] as! String
                let entries = (v["entries"] as! [[String: Any]]).map { TLVEntry(type: UInt8($0["type"] as! Int), value: bytes($0["value"])) }
                let settings = EarbudSettings(entries: entries)
                guard let e = v["expect"] as? [String: Any] else { XCTAssertNil(settings, name); continue }
                guard let s = settings else { XCTFail(name); continue }
                XCTAssertEqual(s.tapTone, e["tapTone"] as? Bool, name)
                XCTAssertEqual(s.lowBatteryTone, e["lowBatteryTone"] as? Bool, name)
                XCTAssertEqual(s.wearingTone, e["wearingTone"] as? Bool, name)
                XCTAssertEqual(s.gameMode, e["gameMode"] as? Bool, name)
                XCTAssertEqual(s.multipoint, e["multipoint"] as? Bool, name)
                XCTAssertEqual(s.autoPowerOffEnabled, e["autoPowerOffEnabled"] as? Bool, name)
                XCTAssertEqual(s.autoPowerOffMinutes, e["autoPowerOffMinutes"] as? Int, name)
                let touch = e["touch"] as! [[String: Any]]
                XCTAssertEqual(s.touch.count, touch.count, name)
                for t in touch {
                    let action = s.touch[.init(side(t["side"]), gesture(t["gesture"]))]
                    XCTAssertEqual(action, .init(bothBuds: UInt8(t["both"] as! Int), oneBud: UInt8(t["one"] as! Int)), name)
                }
            }
        }
    }

    func testMultipointList() {
        for file in vectors {
            for v in file["multipoint"] as! [[String: Any]] {
                let name = v["name"] as! String
                let host = v["host"] as! String
                var state = MultipointState()
                for p in v["packets"] as! [[String: Any]] {
                    _ = state.apply(Packet(direction: .inbound, command: command(p["command"]), body: bytes(p["body"]))) { address, _ in
                        multipointAddressMatches(address, host: host)
                    }
                }
                let expect = v["expect"] as! [[String: Any]]
                XCTAssertEqual(state.devices.count, expect.count, name)
                for (d, e) in zip(state.devices, expect) {
                    XCTAssertEqual(Hex.encode(d.address), e["address"] as? String, name)
                    XCTAssertEqual(d.name, e["name"] as? String, name)
                    XCTAssertEqual(d.isConnected, e["connected"] as? Bool, name)
                    XCTAssertEqual(d.isPlaying, e["playing"] as? Bool, name)
                    XCTAssertEqual(d.isHost, e["host"] as? Bool, name)
                }
                XCTAssertTrue(state.hostKnown, name)
            }
        }
    }

    func testAnIncompleteListIsNotShown() {
        var state = MultipointState()
        let page = Packet(direction: .inbound, command: Multipoint.listCommand, body: [2, 1])
        XCTAssertFalse(state.apply(page) { _, _ in false })
        XCTAssertTrue(state.devices.isEmpty)
    }
}
