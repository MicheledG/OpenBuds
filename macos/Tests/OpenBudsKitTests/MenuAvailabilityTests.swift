// SPDX-License-Identifier: GPL-3.0-or-later
// Which menu controls take clicks (adr/0004-macos-menu-bar-app.md, criterion 3).

import XCTest
@testable import OpenBudsKit

final class MenuAvailabilityTests: XCTestCase {
    private func modes(_ mode: ListeningMode, level: UInt8 = 5) -> SoundModes {
        SoundModes(body: [mode.rawValue, level << 4, 0, 0, 0, 0xff, 0, 0xff])!
    }

    override func tearDown() {
        WritePolicy.fieldTestOverride = false
    }

    func testFooterButtonsAreAlwaysEnabled() {
        let cases: [SoundModes?] = [nil, modes(.noiseCanceling), modes(.transparency), modes(.normal)]
        for connected in cases {
            let menu = MenuAvailability(connectedModes: connected)
            XCTAssertTrue(menu.canRefresh)
            XCTAssertTrue(menu.canOpenSettings)
            XCTAssertTrue(menu.canQuit)
        }
    }

    func testLevelIsEnabledInNoiseCancellingByDefault() {
        let menu = MenuAvailability(connectedModes: modes(.noiseCanceling))
        XCTAssertTrue(menu.canSetLevel)
        XCTAssertNil(menu.levelHint)
    }

    func testLevelIsDisabledOutsideNoiseCancellingWithAReason() {
        let menu = MenuAvailability(connectedModes: modes(.transparency))
        XCTAssertFalse(menu.canSetLevel)
        XCTAssertEqual(menu.levelHint, "The level applies in noise cancelling mode.")
    }

    func testNothingWritesWhileDisconnected() {
        let menu = MenuAvailability(connectedModes: nil)
        XCTAssertFalse(menu.canSetLevel)
        XCTAssertFalse(menu.canSetMode)
    }

    func testModeButtonsStayGatedUntilTheFieldTest() {
        XCTAssertFalse(WritePolicy.modeWritesEnabledByDefault)
        let menu = MenuAvailability(connectedModes: modes(.noiseCanceling))
        XCTAssertFalse(menu.canSetMode)
        XCTAssertNotNil(menu.modeHint)
    }

    func testFieldTestSettingEnablesModeButtons() {
        WritePolicy.fieldTestOverride = true
        let menu = MenuAvailability(connectedModes: modes(.transparency))
        XCTAssertTrue(menu.canSetMode)
        XCTAssertNil(menu.modeHint)
    }
}
