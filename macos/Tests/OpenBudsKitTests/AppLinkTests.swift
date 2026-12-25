// SPDX-License-Identifier: GPL-3.0-or-later
// The openbuds:// links for Shortcuts and Raycast.

import OpenBudsKit
import XCTest

final class AppLinkTests: XCTestCase {
    private func link(_ text: String) -> AppLink? { URL(string: text).flatMap(AppLink.init) }

    func testEachLinkNamesOneAction() {
        XCTAssertEqual(link("openbuds://noise-cancelling"), .mode(.noiseCanceling))
        XCTAssertEqual(link("openbuds://noise-canceling"), .mode(.noiseCanceling))
        XCTAssertEqual(link("openbuds://noise-cancelling/3"), .level(3))
        XCTAssertEqual(link("OpenBuds://Transparency"), .mode(.transparency))
        XCTAssertEqual(link("openbuds://transparency/"), .mode(.transparency))
        XCTAssertEqual(link("openbuds://off"), .mode(.normal))
        XCTAssertEqual(link("openbuds://next-mode"), .nextMode)
        XCTAssertEqual(link("openbuds://connect"), .connect)
        XCTAssertEqual(link("openbuds://panel"), .panel)
    }

    func testAnythingElseIsIgnored() {
        for text in ["openbuds://", "openbuds://loud", "openbuds://noise-cancelling/9", "openbuds://noise-cancelling/x",
                     "openbuds://transparency/3", "https://transparency", "openbuds:transparency"] {
            XCTAssertNil(link(text), text)
        }
    }

    func testNextStepsThroughTheModesOfTheModel() {
        XCTAssertEqual(ListeningMode.noiseCanceling.next(in: ListeningMode.allCases), .transparency)
        XCTAssertEqual(ListeningMode.normal.next(in: ListeningMode.allCases), .noiseCanceling)
        XCTAssertEqual(ListeningMode.transparency.next(in: [.transparency, .normal]), .normal)
        XCTAssertEqual(ListeningMode.normal.next(in: [.transparency, .normal]), .transparency)
    }
}
