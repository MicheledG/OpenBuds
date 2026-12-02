// SPDX-License-Identifier: GPL-3.0-or-later

import OpenBudsKit
import ServiceManagement
import SwiftUI

@main
struct OpenBudsApp: App {
    @StateObject private var controller = BudsController()

    var body: some Scene {
        MenuBarExtra {
            MenuContent(controller: controller)
                .task { controller.start() }
        } label: {
            Image(systemName: controller.status == .connected ? "earbuds" : "earbuds.case")
        }
        .menuBarExtraStyle(.window)

        Settings {
            SettingsView()
        }
    }
}

struct MenuContent: View {
    @ObservedObject var controller: BudsController
    @Environment(\.openSettings) private var openSettings

    var body: some View {
        let availability = controller.availability
        VStack(alignment: .leading, spacing: 12) {
            Text("Liberty Buds 2").font(.headline)
            statusLine
            if let state = controller.state, controller.status == .connected {
                HStack(spacing: 16) {
                    BatteryView(label: "Left", battery: state.left, symbol: "earbud.left")
                    BatteryView(label: "Right", battery: state.right, symbol: "earbud.right")
                    BatteryView(label: "Case", battery: state.caseBattery, symbol: "earbuds.case")
                }
                Divider()
                Text("Listening mode").font(.subheadline).foregroundStyle(.secondary)
                HStack {
                    ForEach(ListeningMode.allCases, id: \.self) { mode in
                        Button(mode.title) { controller.setMode(mode) }
                            .buttonStyle(.bordered)
                            .tint(state.listeningMode == mode ? .accentColor : nil)
                            .disabled(!availability.canSetMode)
                    }
                }
                .opacity(availability.canSetMode ? 1 : 0.6)
                .help(availability.modeHint ?? "")
                if let hint = availability.modeHint {
                    Label(hint, systemImage: "lock")
                        .font(.caption).foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                if let level = state.noiseCancelingLevel {
                    Text("Noise cancelling level").font(.subheadline).foregroundStyle(.secondary)
                    Picker("Noise cancelling level", selection: Binding(
                        get: { level },
                        set: { controller.setNoiseCancelingLevel($0) }
                    )) {
                        ForEach(1...5, id: \.self) { Text("\($0)").tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .disabled(!availability.canSetLevel)
                    if let hint = availability.levelHint {
                        Text(hint).font(.caption).foregroundStyle(.secondary)
                    }
                }
                if let wearing = state.wearingDetection {
                    LabeledContent("Pause when removed", value: wearing ? "On" : "Off")
                }
            }
            Divider()
            HStack {
                Button(controller.isRefreshing ? "Refreshing…" : "Refresh") { controller.refresh() }
                    .disabled(!availability.canRefresh || controller.isRefreshing)
                Button("Settings…") {
                    // A menu bar app is never the active app on its own; without
                    // this the Settings window opens behind the frontmost app.
                    NSApp.activate()
                    openSettings()
                }
                .disabled(!availability.canOpenSettings)
                Spacer()
                Button("Quit") { NSApp.terminate(nil) }
                    .keyboardShortcut("q")
                    .disabled(!availability.canQuit)
            }
        }
        .padding(14)
        .frame(width: 320)
        .background(KeyWindowActivator())
    }

    @ViewBuilder private var statusLine: some View {
        switch controller.status {
        case .noEarbuds:
            Text("No Liberty Buds 2 paired with this Mac.").foregroundStyle(.secondary)
        case .disconnected:
            Text("Not connected.").foregroundStyle(.secondary)
        case .connecting:
            Text("Connecting…").foregroundStyle(.secondary)
        case .connected:
            if let date = controller.lastUpdate {
                Text("Updated \(date.formatted(date: .omitted, time: .shortened))").font(.caption).foregroundStyle(.secondary)
            } else {
                Text("Reading…").foregroundStyle(.secondary)
            }
        case .failed(let message):
            Text(message).foregroundStyle(.red).fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// Makes the menu window the key window of the active app each time it shows.
/// The app has no Dock icon, so opening the menu does not activate it: the
/// window then draws as inactive (everything greyed) and its buttons swallow
/// clicks instead of acting on them.
struct KeyWindowActivator: NSViewRepresentable {
    func makeNSView(context: Context) -> NSView { ActivatingView() }
    func updateNSView(_ nsView: NSView, context: Context) {}

    final class ActivatingView: NSView {
        private var observer: NSObjectProtocol?

        override func viewDidMoveToWindow() {
            super.viewDidMoveToWindow()
            if let observer { NotificationCenter.default.removeObserver(observer) }
            observer = nil
            guard let window else { return }
            observer = NotificationCenter.default.addObserver(
                forName: NSWindow.didChangeOcclusionStateNotification, object: window, queue: .main
            ) { [weak window] _ in
                MainActor.assumeIsolated {
                    guard let window, window.occlusionState.contains(.visible) else { return }
                    Self.activate(window)
                }
            }
            if window.isVisible { Self.activate(window) }
        }

        static func activate(_ window: NSWindow) {
            NSApp.activate()
            window.makeKeyAndOrderFront(nil)
        }

        deinit {
            if let observer { NotificationCenter.default.removeObserver(observer) }
        }
    }
}

struct BatteryView: View {
    let label: String
    let battery: Battery?
    let symbol: String

    var body: some View {
        VStack(spacing: 4) {
            Image(systemName: symbol).font(.title2)
            if let battery {
                HStack(spacing: 2) {
                    if battery.isCharging { Image(systemName: "bolt.fill").font(.caption2) }
                    Text("\(battery.percent)%").monospacedDigit()
                }
            } else {
                Text("—")
            }
            Text(label).font(.caption).foregroundStyle(.secondary)
        }
        .frame(minWidth: 60)
    }
}

extension ListeningMode {
    var title: String {
        switch self {
        case .noiseCanceling: return "Noise Cancelling"
        case .transparency: return "Transparency"
        case .normal: return "Off"
        }
    }
}

struct SettingsView: View {
    @State private var launchAtLogin = SMAppService.mainApp.status == .enabled
    @State private var error: String?

    var body: some View {
        Form {
            Toggle("Open at login", isOn: $launchAtLogin)
                .onChange(of: launchAtLogin) { _, enabled in
                    do {
                        if enabled { try SMAppService.mainApp.register() } else { try SMAppService.mainApp.unregister() }
                        error = nil
                    } catch let failure {
                        self.error = failure.localizedDescription
                    }
                }
            if let error { Text(error).foregroundStyle(.red) }
        }
        .padding(20)
        .frame(width: 360)
    }
}
