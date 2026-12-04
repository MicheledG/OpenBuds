// SPDX-License-Identifier: GPL-3.0-or-later
// The menu bar item: highlighted exactly while the panel is open, dimmed
// without controls. See adr/0004-macos-menu-bar-app.md.

import OpenBudsKit
import OpenBudsUI
import XCTest

final class StatusItemLookTests: XCTestCase {
    func testTheHighlightFollowsThePanelInEveryState() {
        for presence in [DevicePresence.disconnected, .audioOnly, .inCase, .leftOnly, .rightOnly, .both] {
            XCTAssertTrue(StatusItemLook(presence: presence, panelOpen: true).highlighted)
            XCTAssertFalse(StatusItemLook(presence: presence, panelOpen: false).highlighted)
        }
    }

    func testStatesWithoutControlsAreDimmedButNotWhileOpen() {
        XCTAssertEqual(StatusItemLook(presence: .disconnected, panelOpen: false).alpha, StatusItemLook.dimmedAlpha)
        XCTAssertEqual(StatusItemLook(presence: .audioOnly, panelOpen: false).alpha, StatusItemLook.dimmedAlpha)
        XCTAssertEqual(StatusItemLook(presence: .both, panelOpen: false).alpha, 1)
        XCTAssertEqual(StatusItemLook(presence: .disconnected, panelOpen: true).alpha, 1)
    }
}

/// Every panel state offers only actions that do something there.
final class PanelActionsTests: XCTestCase {
    private func model(_ c: PanelModel.Connection) -> PanelModel {
        PanelModel(connection: c, state: nil, availability: MenuAvailability(connectedModes: nil, profile: .libertyBuds2, state: nil))
    }

    func testRecoveryButtonsShowOnlyWhereTheyAct() {
        XCTAssertFalse(model(.disconnected).showsRecoveryActions, "Connect sits in the device row")
        XCTAssertFalse(model(.connected).showsRecoveryActions)
        XCTAssertTrue(model(.audioOnly(holder: nil)).showsRecoveryActions, "Take control here")
        XCTAssertTrue(model(.failed("x")).showsRecoveryActions, "Try again")
        var handedOff = model(.connected)
        handedOff.handedOffTo = .some(nil)
        XCTAssertTrue(handedOff.showsRecoveryActions, "Move controls here")
    }
}
