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

    func testModeButtonsAreEnabledWhileConnected() {
        for mode in ListeningMode.allCases {
            XCTAssertTrue(MenuAvailability(connectedModes: modes(mode)).canSetMode)
        }
    }

    // Unverified models (adr/0007-device-profiles-for-soundcore-models.md).

    private func p40i(_ mode: ListeningMode) -> SoundModes {
        SoundModes(body: [mode.rawValue, 0x30, 0, 0, 0, 0, 0], layout: DeviceCatalog.profile(modelCode: "A3955")!.soundModes)!
    }

    func testUnverifiedModelIsReadOnlyByDefaultWithAHint() {
        WritePolicy.untestedControlsEnabled = []
        let menu = MenuAvailability(connectedModes: p40i(.noiseCanceling), profile: DeviceCatalog.profile(modelCode: "A3955")!)
        XCTAssertFalse(menu.canSetMode)
        XCTAssertFalse(menu.canSetLevel)
        XCTAssertEqual(menu.modeHint, "Controls for this model are untested. You can turn them on in Settings.")
        XCTAssertNil(menu.levelHint)
    }

    func testUntestedControlsEnableOnlyThatModel() {
        WritePolicy.untestedControlsEnabled = ["A3955"]
        defer { WritePolicy.untestedControlsEnabled = [] }
        let p40i = MenuAvailability(connectedModes: p40i(.noiseCanceling), profile: DeviceCatalog.profile(modelCode: "A3955")!)
        XCTAssertTrue(p40i.canSetMode)
        XCTAssertTrue(p40i.canSetLevel)
        XCTAssertEqual(p40i.levelRange, 1...5)
        let spaceA40 = DeviceCatalog.profile(modelCode: "A3936")!
        let other = MenuAvailability(connectedModes: SoundModes(body: [0, 0x20, 0, 0, 0, 0], layout: spaceA40.soundModes), profile: spaceA40)
        XCTAssertFalse(other.canSetMode)
        XCTAssertEqual(other.levelRange, 1...3)
    }

    func testUnknownModelNeverOffersControls() {
        WritePolicy.untestedControlsEnabled = ["unknown"]
        defer { WritePolicy.untestedControlsEnabled = [] }
        let unknown = DeviceProfile.unknown()
        let menu = MenuAvailability(connectedModes: SoundModes(body: [1, 0x50, 0, 0, 0, 0xff, 0, 0xff], layout: unknown.soundModes), profile: unknown)
        XCTAssertFalse(menu.canSetMode)
        XCTAssertFalse(menu.canSetLevel)
        XCTAssertNil(menu.levelRange)
        XCTAssertNotNil(menu.modeHint)
    }

    func testModelWithoutNoiseCancellingShowsOnlyItsModes() {
        let menu = MenuAvailability(connectedModes: nil, profile: DeviceCatalog.profile(modelCode: "A3930")!)
        XCTAssertEqual(menu.listeningModes, [.transparency, .normal])
        XCTAssertTrue(MenuAvailability(connectedModes: nil, profile: DeviceCatalog.profile(modelCode: "A3909")!).listeningModes.isEmpty)
    }
}
