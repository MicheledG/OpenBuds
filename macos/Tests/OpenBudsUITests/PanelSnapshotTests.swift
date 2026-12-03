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
        s.soundModes = SoundModes.template(mode: mode, noiseCancelingLevel: 4, transparencyMode: 0)
        s.leftFirmware = "03.61"
        s.rightFirmware = "03.61"
        return s
    }

    static func model(_ connection: PanelModel.Connection, _ state: BudsState?) -> PanelModel {
        let connected = connection == .connected ? state?.soundModes : nil
        return PanelModel(connection: connection, state: state,
                          lastUpdate: Date(timeIntervalSince1970: 1_796_220_900),
                          availability: MenuAvailability(connectedModes: connected))
    }

    static let fixtures: [(String, PanelModel)] = [
        ("connected-nc", model(.connected, state(left: 90, right: 80, mode: .noiseCanceling))),
        ("connected-transparency-right-in-case", model(.connected, state(left: 90, right: nil, mode: .transparency, charging: true))),
        ("disconnected", model(.disconnected, nil)),
        ("not-paired", model(.noEarbuds, nil)),
    ]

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
        let disconnected = try render(PanelView(model: Self.fixtures[2].1, actions: PanelActions()), dark: false, backdrop: false)
        XCTAssertGreaterThan(connected.size.height, disconnected.size.height + 150)
    }

    /// "Pause When Removed" stays on one line next to its buttons, and each
    /// click outcome fits under it without widening the panel.
    func testWearingRowKeepsItsTitleOnOneLine() throws {
        let plain = try render(WearingRow(feedback: nil, set: { _ in }), dark: false, backdrop: false)
        XCTAssertEqual(plain.size.width, PanelMetrics.width, accuracy: 1)
        XCTAssertLessThanOrEqual(plain.size.height, 40, "the title wrapped")
        let feedbacks: [(String, WearingFeedback)] = [("sending", .sending(true)), ("on", .confirmed(true)),
                                                      ("off", .confirmed(false)), ("not-confirmed", .notConfirmed)]
        for (name, feedback) in feedbacks {
            for dark in [false, true] {
                let image = try render(WearingRow(feedback: feedback, set: { _ in }), dark: dark, backdrop: false)
                XCTAssertEqual(image.size.width, PanelMetrics.width, accuracy: 1, name)
                XCTAssertLessThanOrEqual(image.size.height, 40, name)
                try write(image, "wearing-\(name)-\(dark ? "dark" : "light")")
            }
        }
    }

    func testWearingFeedbackTexts() {
        XCTAssertEqual(WearingFeedback.confirmed(true).text, "Turned on")
        XCTAssertEqual(WearingFeedback.confirmed(false).text, "Turned off")
        XCTAssertEqual(WearingFeedback.notConfirmed.text, "Earbuds did not confirm")
    }

    func testSettingsRendersInLightAndDark() throws {
        for dark in [false, true] {
            let form = SettingsForm(launchAtLogin: .constant(true), transparencyDuringCalls: .constant(true),
                                    pauseMediaDuringCalls: .constant(true), canPauseMedia: false,
                                    launchAtLoginError: nil, deviceName: "Liberty Buds 2",
                                    state: Self.state(left: 90, right: 80, mode: .noiseCanceling), version: "0.2.0")
            let image = try render(form, dark: dark, backdrop: false)
            XCTAssertGreaterThan(image.size.height, 200)
            try write(image, "settings-\(dark ? "dark" : "light")")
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
