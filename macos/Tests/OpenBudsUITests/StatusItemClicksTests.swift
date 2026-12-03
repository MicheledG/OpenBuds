// SPDX-License-Identifier: GPL-3.0-or-later
// adr/0004-macos-menu-bar-app.md, criteria 7 and 8: clicks on the menu bar item.

import XCTest
@testable import OpenBudsUI

final class StatusItemClicksTests: XCTestCase {
    private let t0 = Date(timeIntervalSince1970: 1_000_000)
    private func at(_ seconds: TimeInterval) -> Date { t0.addingTimeInterval(seconds) }

    /// Michele's 0.2.2 field check: left, left, right (menu), dismiss, left must open.
    func testLeftClickAfterTheMenuOpensThePanel() {
        var clicks = StatusItemClicks()
        var visible = false
        XCTAssertEqual(clicks.leftClick(panelVisible: visible, at: at(0)), .open)
        visible = true
        XCTAssertEqual(clicks.leftClick(panelVisible: visible, at: at(2)), .close)
        visible = false
        clicks.reset() // right-click: the menu opens
        clicks.reset() // the menu is dismissed
        XCTAssertEqual(clicks.leftClick(panelVisible: visible, at: at(3)), .open)
    }

    /// Right-click while the panel is open: the outside monitor closes it, then the menu shows.
    func testRightClickWithThePanelOpenThenLeftOpens() {
        var clicks = StatusItemClicks()
        clicks.closedFromOutside(at: at(1))
        clicks.reset()
        XCTAssertEqual(clicks.leftClick(panelVisible: false, at: at(1.1)), .open)
    }

    func testTheClickThatClosedThePanelFromOutsideDoesNotReopenIt() {
        var clicks = StatusItemClicks()
        clicks.closedFromOutside(at: at(1))
        XCTAssertEqual(clicks.leftClick(panelVisible: false, at: at(1.05)), .ignore)
        XCTAssertEqual(clicks.leftClick(panelVisible: false, at: at(1.1)), .open)
    }

    func testAnOutsideCloseLongAgoDoesNotSwallowAClick() {
        var clicks = StatusItemClicks()
        clicks.closedFromOutside(at: at(1))
        XCTAssertEqual(clicks.leftClick(panelVisible: false, at: at(5)), .open)
    }

    func testEscOrAMenuRowCloseDoesNotSwallowAClick() {
        var clicks = StatusItemClicks()
        clicks.closedFromOutside(at: at(1))
        clicks.reset()
        XCTAssertEqual(clicks.leftClick(panelVisible: false, at: at(1.05)), .open)
    }
}
