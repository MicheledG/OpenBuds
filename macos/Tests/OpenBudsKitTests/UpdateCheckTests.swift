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
}
