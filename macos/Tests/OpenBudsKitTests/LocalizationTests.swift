// SPDX-License-Identifier: GPL-3.0-or-later
// The Italian table against the texts in the code: nothing missing, nothing
// left over, the same placeholders. See adr/0027-italian-on-the-mac.md.

import Foundation
import XCTest
@testable import OpenBudsKit

final class LocalizationTests: XCTestCase {
    private static let package = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()

    private func italian() throws -> [String: String] {
        let data = try Data(contentsOf: Self.package.appendingPathComponent("Resources/it.lproj/Localizable.strings"))
        let list = try PropertyListSerialization.propertyList(from: data, format: nil)
        return try XCTUnwrap(list as? [String: String])
    }

    /// The app's sources; the probe is a developer tool and stays English.
    private func sources() throws -> [(name: String, text: String)] {
        var found: [(String, String)] = []
        for target in ["OpenBuds", "OpenBudsBluetooth", "OpenBudsKit", "OpenBudsUI"] {
            // The test rig on Linux links only some targets.
            let directory = Self.package.appendingPathComponent("Sources/\(target)").resolvingSymlinksInPath()
            guard let names = try? FileManager.default.contentsOfDirectory(atPath: directory.path) else { continue }
            for name in names where name.hasSuffix(".swift") && name != "Localization.swift" {
                found.append((name, try String(contentsOf: directory.appendingPathComponent(name), encoding: .utf8)))
            }
        }
        return found
    }

    private func matches(_ pattern: String, in text: String) throws -> [[String?]] {
        let regex = try NSRegularExpression(pattern: pattern)
        return regex.matches(in: text, range: NSRange(text.startIndex..., in: text)).map { match in
            (0..<match.numberOfRanges).map { Range(match.range(at: $0), in: text).map { String(text[$0]) } }
        }
    }

    private func keysInCode() throws -> Set<String> {
        var keys = Set<String>()
        for source in try sources() {
            let literal = #"\bL\("((?:[^"\\]|\\.)*)"(?:, context: "([^"]*)")?"#
            for match in try matches(literal, in: source.text) {
                let key = try XCTUnwrap(match[1])
                XCTAssertFalse(key.contains("\\"), "\(source.name): write \(key) without escapes or interpolation")
                keys.insert(match[2].map { "\(key) [\($0)]" } ?? key)
            }
            // A computed key would escape this test.
            XCTAssertEqual(try matches(#"\bL\((?!")"#, in: source.text).count, 0, "\(source.name): L() takes a literal")
        }
        return keys
    }

    func testEveryTextHasAnItalianEntryAndNoEntryIsUnused() throws {
        // Every target is there in the repository; the Linux rig has OpenBudsKit alone.
        let ui = Self.package.appendingPathComponent("Sources/OpenBudsUI")
        let complete = FileManager.default.fileExists(atPath: ui.path)
        let code = try keysInCode(), table = Set(try italian().keys)
        XCTAssertGreaterThan(code.count, 20)
        XCTAssertEqual(code.subtracting(table).sorted(), [], "no Italian entry")
        if complete { XCTAssertEqual(table.subtracting(code).sorted(), [], "unused entries") }
    }

    /// The placeholder types in argument order.
    private func placeholders(_ text: String) throws -> [String] {
        var next = 0
        var found: [Int: String] = [:]
        for match in try matches(#"%(?:(\d+)\$)?([@d%])"#, in: text) where match[2] != "%" {
            let index = match[1].flatMap { Int($0) } ?? { next += 1; return next }()
            found[index] = match[2]
        }
        return found.sorted { $0.key < $1.key }.map { "\($0.key):\($0.value)" }
    }

    func testTranslationsKeepThePlaceholders() throws {
        for (key, value) in try italian() {
            XCTAssertEqual(try placeholders(value), try placeholders(key), key)
        }
    }

    func testTextsFallBackToEnglishAndFillPlaceholders() {
        defer { Localization.table = nil }
        XCTAssertEqual(L("Controls on %@", "Mac"), "Controls on Mac")
        XCTAssertEqual(Localization.fill("%2$@, %1$d, 100%%", [3, "a"]), "a, 3, 100%")
        Localization.table = ["Connected": "Connessi", "Connected [device]": "Connesso"]
        XCTAssertEqual(DevicePresence.both.summary, "Connessi")
        XCTAssertEqual(L("Connected", context: "device"), "Connesso")
        XCTAssertEqual(L("Not there"), "Not there")
    }
}
