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

    func testReconnectEarbudsOnlyForAStuckLink() {
        // Michele: with the controls on another device it did nothing useful.
        XCTAssertFalse(model(.audioOnly(holder: "MacBook Pro", stillThere: true)).showsTroubleshooting, "it is only in use there")
        XCTAssertFalse(model(.audioOnly(holder: nil)).showsTroubleshooting, "not before Take control here was refused again")
        XCTAssertFalse(model(.failed("x")).showsTroubleshooting)
        var known = model(.audioOnly(holder: nil, stillThere: true))
        known.looksStuck = true
        known.otherDeviceConnected = true
        XCTAssertFalse(known.showsTroubleshooting, "the last list showed another connected device")
        known.otherDeviceConnected = false
        XCTAssertTrue(known.showsTroubleshooting)
    }

    func testControlsWorkOnlyWhereTheyAre() {
        var m = model(.connected)
        XCTAssertFalse(m.controlsLive, "connected, the channel not held here: last known values")
        m.controlsHere = true
        XCTAssertTrue(m.controlsLive)
        m.handedOffTo = .some("MacBook Pro")
        XCTAssertFalse(m.controlsLive)
        XCTAssertEqual(m.statusText, "Connected · controls given to MacBook Pro")
        XCTAssertFalse(model(.audioOnly(holder: nil)).controlsLive)
    }
}

/// The menu bar item through a sequence of clicks, as the app wires it: a
/// click toggles, an outside click closes, and the highlight is the panel's.
final class StatusItemToggleTests: XCTestCase {
    func testClickSequenceLikeTheSystemExtras() {
        var clicks = StatusItemClicks()
        var open = false
        let t0 = Date()
        func click(_ at: TimeInterval) {
            switch clicks.leftClick(panelVisible: open, at: t0.addingTimeInterval(at)) {
            case .open: open = true
            case .close: open = false; clicks.reset()
            case .ignore: break
            }
        }
        click(0)
        XCTAssertTrue(open)
        XCTAssertTrue(StatusItemLook(presence: .disconnected, panelOpen: open).highlighted, "even disconnected")
        click(1)
        XCTAssertFalse(open, "the second click closes")
        XCTAssertFalse(StatusItemLook(presence: .disconnected, panelOpen: open).highlighted)
        click(2)
        // A click outside closes it.
        open = false
        clicks.closedFromOutside(at: t0.addingTimeInterval(5))
        XCTAssertFalse(StatusItemLook(presence: .both, panelOpen: open).highlighted)
        click(10)
        XCTAssertTrue(open, "the next click opens again")
    }
}
