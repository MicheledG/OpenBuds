// SPDX-License-Identifier: GPL-3.0-or-later

import XCTest
@testable import OpenBudsKit

final class UpdateCheckTests: XCTestCase {
    func testReadsOnlyMacTags() {
        XCTAssertEqual(UpdateCheck.version(fromTag: "macos-v0.2.2"), "0.2.2")
        XCTAssertNil(UpdateCheck.version(fromTag: "android-v0.3.0"))
        XCTAssertNil(UpdateCheck.version(fromTag: "macos-vnext"))
    }

    func testComparesNumerically() {
        XCTAssertTrue(UpdateCheck.isNewer("0.2.10", than: "0.2.9"))
        XCTAssertTrue(UpdateCheck.isNewer("0.3", than: "0.2.9"))
        XCTAssertFalse(UpdateCheck.isNewer("0.2.2", than: "0.2.2"))
        XCTAssertFalse(UpdateCheck.isNewer("0.2.0", than: "0.2"))
        XCTAssertFalse(UpdateCheck.isNewer("0.2.1", than: "development"))
    }

    func testPicksTheNewestPublishedMacRelease() throws {
        let json = """
        [{"tag_name":"android-v0.9.0","draft":false,"prerelease":false},
         {"tag_name":"macos-v0.3.0","draft":true,"prerelease":false},
         {"tag_name":"macos-v0.2.10","draft":false,"prerelease":false},
         {"tag_name":"macos-v0.2.9","draft":false,"prerelease":false}]
        """
        let releases = try UpdateCheck.decode(Data(json.utf8))
        XCTAssertEqual(UpdateCheck.latestVersion(in: releases), "0.2.10")
    }

    func testTheUpdateNeedsTheZipAndItsChecksum() throws {
        let json = """
        [{"tag_name": "macos-v0.10.0", "draft": false, "prerelease": false, "assets": [
          {"name": "OpenBuds-macOS-0.10.0.zip", "browser_download_url": "https://github.com/MicheledG/OpenBuds/releases/download/macos-v0.10.0/OpenBuds-macOS-0.10.0.zip"},
          {"name": "OpenBuds-macOS-0.10.0.zip.sha256", "browser_download_url": "https://github.com/MicheledG/OpenBuds/releases/download/macos-v0.10.0/OpenBuds-macOS-0.10.0.zip.sha256"}]},
         {"tag_name": "android-v0.11.0", "draft": false, "prerelease": false, "assets": []}]
        """
        let update = try XCTUnwrap(UpdateCheck.latestUpdate(in: UpdateCheck.decode(Data(json.utf8))))
        XCTAssertEqual(update.version, "0.10.0")
        XCTAssertEqual(update.zip.lastPathComponent, "OpenBuds-macOS-0.10.0.zip")
        XCTAssertEqual(update.checksum.lastPathComponent, "OpenBuds-macOS-0.10.0.zip.sha256")
        let noSum = [UpdateCheck.Release(tagName: "macos-v1.0.0", assets: [
            UpdateCheck.Asset(name: "OpenBuds-macOS-1.0.0.zip", url: URL(string: "https://x/OpenBuds-macOS-1.0.0.zip")!),
        ])]
        XCTAssertNil(UpdateCheck.latestUpdate(in: noSum), "no checksum, no in-app update")
    }

    func testReadsTheShasumLine() {
        let hex = "d62edc7eae6551fa0fb6316f0569a44026947e9d95ae58fdfc9122af1cccda14"
        XCTAssertEqual(UpdateCheck.checksum(in: "\(hex)  OpenBuds-macOS-0.9.0.zip\n"), hex)
        XCTAssertEqual(UpdateCheck.checksum(in: hex.uppercased()), hex)
        XCTAssertNil(UpdateCheck.checksum(in: "nope"))
    }

    func testTheAutomaticCheckRunsAtMostEverySixHours() {
        let t = Date(timeIntervalSince1970: 1_800_000_000)
        XCTAssertTrue(UpdateCheck.isDue(now: t, lastCheck: nil))
        XCTAssertFalse(UpdateCheck.isDue(now: t, lastCheck: t.addingTimeInterval(-3600)))
        XCTAssertTrue(UpdateCheck.isDue(now: t, lastCheck: t.addingTimeInterval(-6 * 3600)))
        XCTAssertTrue(UpdateCheck.isDue(now: t, lastCheck: t.addingTimeInterval(60)), "the clock went back")
    }
}
