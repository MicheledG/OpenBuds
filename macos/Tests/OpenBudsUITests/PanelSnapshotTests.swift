// SPDX-License-Identifier: GPL-3.0-or-later
// Renders the menu panel and the Settings form in light and dark mode for the
// main states. Set OPENBUDS_SNAPSHOT_DIR to keep the PNGs (they are attached
// to pull requests and docs/design/screenshots); otherwise they go to a
// temporary directory. The checks are structural: the render must have the
// panel's size and real content.

import AppKit
import SwiftUI
import XCTest
@testable import OpenBudsKit
@testable import OpenBudsUI

@MainActor
final class PanelSnapshotTests: XCTestCase {
    static func state(left: Int?, right: Int?, mode: ListeningMode, charging: Bool = false) -> BudsState {
        var s = BudsState(stateBody: [])!
        s.left = left.map { Battery(percent: $0, isCharging: false) }
        s.right = right.map { Battery(percent: $0, isCharging: false) }
        s.caseBattery = Battery(percent: 70, isCharging: charging)
        s.listeningMode = mode
        s.noiseCancelingLevel = 4
        s.wearingDetection = true
        s.soundModes = SoundModes.template(mode: mode, noiseCancelingLevel: 4, transparencyMode: 0)
        s.leftFirmware = "03.61"
        s.rightFirmware = "03.61"
        return s
    }

    static func model(_ connection: PanelModel.Connection, _ state: BudsState?) -> PanelModel {
        let connected = connection == .connected ? state?.soundModes : nil
        var model = PanelModel(connection: connection, state: state,
                               lastUpdate: Date(timeIntervalSince1970: 1_796_220_900),
                               availability: MenuAvailability(connectedModes: connected))
        model.controlsHere = connection == .connected
        return model
    }

    static let fixtures: [(String, PanelModel)] = [
        ("connected-nc", model(.connected, state(left: 90, right: 80, mode: .noiseCanceling))),
        ("connected-transparency-right-in-case", model(.connected, state(left: 90, right: nil, mode: .transparency, charging: true))),
        ("permission-needed", {
            var m = model(.connected, state(left: 90, right: 80, mode: .noiseCanceling))
            m.permissionNeeded = "Device Control and Data Access"
            return m
        }()),
        ("disconnected", model(.disconnected, nil)),
        ("audio-only", model(.audioOnly(holder: "Pixel 11 Pro"), nil)),
        ("audio-only-unknown-holder", model(.audioOnly(holder: nil), nil)),
        ("audio-only-still-there", model(.audioOnly(holder: "Pixel 11 Pro", stillThere: true), nil)),
        ("failed", model(.failed("The earbuds do not offer a control channel. Open System Settings > Bluetooth, click the info button next to the earbuds once, then retry."), nil)),
        ("not-paired", model(.noEarbuds, nil)),
        ("handed-off", {
            var m = model(.connected, state(left: 90, right: 80, mode: .noiseCanceling))
            m.controlsHere = false
            m.handedOffTo = .some("Pixel 11 Pro")
            return m
        }()),
        ("last-known", {
            var m = model(.connected, state(left: 90, right: 80, mode: .transparency))
            m.controlsHere = false
            return m
        }()),
        ("stuck-link", {
            var m = model(.audioOnly(holder: nil, stillThere: true), nil)
            m.looksStuck = true
            return m
        }()),
        ("failed-link-up", {
            var m = model(.failed("The earbuds do not offer a control channel. Open System Settings > Bluetooth, click the info button next to the earbuds once, then retry."), nil)
            m.linkUp = true
            return m
        }()),
    ]

    /// The Italian table, read from the package as the build script ships it.
    private func italian() throws -> [String: String] {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("Resources/it.lproj/Localizable.strings")
        let list = try PropertyListSerialization.propertyList(from: Data(contentsOf: url), format: nil)
        return try XCTUnwrap(list as? [String: String])
    }

    private var outputDirectory: URL {
        if let dir = ProcessInfo.processInfo.environment["OPENBUDS_SNAPSHOT_DIR"] {
            return URL(fileURLWithPath: dir)
        }
        return FileManager.default.temporaryDirectory.appendingPathComponent("openbuds-snapshots")
    }

    func testPanelRendersInLightAndDark() throws {
        for (name, model) in Self.fixtures {
            for dark in [false, true] {
                let image = try render(PanelView(model: model, actions: PanelActions()), dark: dark, backdrop: true)
                XCTAssertEqual(image.size.width, 300 + 2 * Self.margin, accuracy: 1, name)
                XCTAssertGreaterThan(image.size.height, 120, name)
                XCTAssertGreaterThan(distinctColors(image), 20, "\(name) looks blank")
                try write(image, "panel-\(name)-\(dark ? "dark" : "light")")
            }
        }
    }

    func testConnectedPanelIsTallerThanDisconnected() throws {
        let connected = try render(PanelView(model: Self.fixtures[0].1, actions: PanelActions()), dark: false, backdrop: false)
        let disconnected = try render(PanelView(model: Self.fixtures[3].1, actions: PanelActions()), dark: false, backdrop: false)
        XCTAssertGreaterThan(connected.size.height, disconnected.size.height + 150)
    }

    /// "Pause When Removed" stays on one line next to its switch.
    func testWearingRowKeepsItsTitleOnOneLine() throws {
        for isOn in [true, false] {
            for dark in [false, true] {
                let image = try render(WearingRow(isOn: isOn, set: { _ in }), dark: dark, backdrop: false)
                XCTAssertEqual(image.size.width, PanelMetrics.width, accuracy: 1)
                XCTAssertLessThanOrEqual(image.size.height, 40, "the title wrapped")
                try write(image, "wearing-\(isOn ? "on" : "off")-\(dark ? "dark" : "light")")
            }
        }
    }

    func testSettingsPanesRenderInLightAndDark() throws {
        let values = SettingsValues(
            launchAtLogin: .constant(true), transparencyDuringCalls: .constant(true),
            pauseMediaDuringCalls: .constant(true), resumeFromCase: .constant(true), canPressMediaKeys: false,
            deviceName: "soundcore Liberty Buds 2", state: Self.state(left: 90, right: 80, mode: .noiseCanceling),
            version: "0.2.2")
        let panes: [(String, AnyView)] = [
            ("general", AnyView(GeneralSettingsPane(values: values))),
            ("earbuds", AnyView(EarbudsSettingsPane(values: values))),
            ("about", AnyView(AboutSettingsPane(values: values))),
        ]
        for (name, pane) in panes {
            for dark in [false, true] {
                let image = try render(pane, dark: dark, backdrop: false)
                XCTAssertEqual(image.size.width, SettingsMetrics.width, accuracy: 1, name)
                XCTAssertGreaterThan(image.size.height, 80, name)
                try write(image, "settings-\(name)-\(dark ? "dark" : "light")")
            }
        }
    }

    func testItalianPanelStates() throws {
        Localization.table = try italian()
        defer { Localization.table = nil }
        for (name, fixture) in Self.fixtures {
            var model = fixture
            // The fixtures' texts that the app passes in are worded here.
            if case .failed = model.connection {
                model.connection = .failed(L("The earbuds do not offer a control channel.") + " "
                    + L("Open System Settings > Bluetooth, click the info button next to the earbuds once, then retry."))
            }
            if model.permissionNeeded != nil { model.permissionNeeded = L("Device Control and Data Access") }
            for dark in [false, true] {
                let image = try render(PanelView(model: model, actions: PanelActions()), dark: dark, backdrop: true)
                XCTAssertEqual(image.size.width, 300 + 2 * Self.margin, accuracy: 1, name)
                try write(image, "it-panel-\(name)-\(dark ? "dark" : "light")")
            }
        }
        let row = try render(WearingRow(isOn: true, set: { _ in }), dark: false, backdrop: false)
        XCTAssertEqual(row.size.width, PanelMetrics.width, accuracy: 1)
        XCTAssertLessThanOrEqual(row.size.height, 40, "the title wrapped")
        try write(row, "it-wearing-on-light")
    }

    func testItalianSettingsPanes() throws {
        Localization.table = try italian()
        defer { Localization.table = nil }
        let values = SettingsValues(
            launchAtLogin: .constant(true), transparencyDuringCalls: .constant(true),
            pauseMediaDuringCalls: .constant(true), resumeFromCase: .constant(true), canPressMediaKeys: false,
            permissionName: L("Accessibility"),
            deviceName: "soundcore Liberty Buds 2", state: Self.state(left: 90, right: 80, mode: .noiseCanceling),
            version: "0.2.2")
        // Made-up devices: the addresses are placeholders.
        let controls = EarbudControls(settings: nil, devices: [
            .init(address: [0, 0, 0, 0, 0, 1], name: "Mac", isConnected: true, isHost: true),
            .init(address: [0, 0, 0, 0, 0, 2], name: "Pixel 11 Pro", isConnected: true, isPlaying: true),
            .init(address: [0, 0, 0, 0, 0, 3], name: "", isConnected: false),
        ], hostKnown: true, canChange: true)
        var held = controls
        held.controlsHere = true
        var elsewhere = EarbudControls(settings: nil, canChange: false)
        elsewhere.elsewhere = L("Connected · controls on %@", "Pixel 11 Pro")
        let panes: [(String, AnyView)] = [
            ("general", AnyView(GeneralSettingsPane(values: values))),
            ("earbuds", AnyView(EarbudsSettingsPane(values: values))),
            ("controls-disconnected", AnyView(TouchControlsSettingsPane(controls: controls))),
            ("devices", AnyView(DevicesSettingsPane(controls: held))),
            ("controls-elsewhere", AnyView(TouchControlsSettingsPane(controls: elsewhere))),
            ("devices-elsewhere", AnyView(DevicesSettingsPane(controls: elsewhere))),
            ("about", AnyView(AboutSettingsPane(values: values))),
        ]
        for (name, pane) in panes {
            for dark in [false, true] {
                let image = try render(pane, dark: dark, backdrop: false)
                XCTAssertEqual(image.size.width, SettingsMetrics.width, accuracy: 1, name)
                try write(image, "it-settings-\(name)-\(dark ? "dark" : "light")")
            }
        }
    }

    // MARK: Rendering

    static let margin: CGFloat = 24

    /// Draws the view through AppKit (unlike ImageRenderer this includes
    /// native controls such as the slider and switches), over a soft backdrop
    /// standing in for the desktop behind the translucent panel.
    private func render<V: View>(_ view: V, dark: Bool, backdrop: Bool) throws -> NSBitmapImageRep {
        let appearance = NSAppearance(named: dark ? .darkAqua : .aqua)!
        let content = view
            .fixedSize()
            .padding(backdrop ? Self.margin : 0)
            .background {
                if backdrop {
                    LinearGradient(colors: dark ? [Color(white: 0.16), Color(red: 0.12, green: 0.16, blue: 0.28)]
                                                : [Color(white: 0.93), Color(red: 0.80, green: 0.86, blue: 0.96)],
                                   startPoint: .topLeading, endPoint: .bottomTrailing)
                } else {
                    Color(nsColor: .windowBackgroundColor)
                }
            }
            .environment(\.colorScheme, dark ? .dark : .light)
            .environment(\.panelSnapshot, true)
        let host = NSHostingView(rootView: content)
        host.appearance = appearance
        let size = host.fittingSize
        let window = KeyWindow(contentRect: NSRect(origin: NSPoint(x: -20_000, y: -20_000), size: size),
                               styleMask: [.borderless], backing: .buffered, defer: false)
        window.appearance = appearance
        window.contentView = host
        // Controls draw their active (accent) look only in the key window of the active app.
        NSApplication.shared.setActivationPolicy(.accessory)
        NSApp.activate()
        window.makeKeyAndOrderFront(nil)
        defer { window.orderOut(nil) }
        host.frame = NSRect(origin: .zero, size: size)
        host.layoutSubtreeIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.2))
        let rep = try XCTUnwrap(host.bitmapImageRepForCachingDisplay(in: host.bounds))
        appearance.performAsCurrentDrawingAppearance {
            host.cacheDisplay(in: host.bounds, to: rep)
        }
        rep.size = size
        return rep
    }

    private final class KeyWindow: NSWindow {
        override var canBecomeKey: Bool { true }
        override var isKeyWindow: Bool { true }
    }

    private func distinctColors(_ rep: NSBitmapImageRep) -> Int {
        var seen = Set<UInt32>()
        let step = max(1, rep.pixelsWide / 60)
        for x in stride(from: 0, to: rep.pixelsWide, by: step) {
            for y in stride(from: 0, to: rep.pixelsHigh, by: step) {
                guard let c = rep.colorAt(x: x, y: y)?.usingColorSpace(.sRGB) else { continue }
                seen.insert(UInt32(c.redComponent * 31) << 10 | UInt32(c.greenComponent * 31) << 5 | UInt32(c.blueComponent * 31))
            }
        }
        return seen.count
    }

    private func write(_ rep: NSBitmapImageRep, _ name: String) throws {
        try FileManager.default.createDirectory(at: outputDirectory, withIntermediateDirectories: true)
        let data = try XCTUnwrap(rep.representation(using: .png, properties: [:]))
        try data.write(to: outputDirectory.appendingPathComponent("\(name).png"))
    }
}
