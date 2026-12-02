// SPDX-License-Identifier: GPL-3.0-or-later

import Combine
import OpenBudsKit
import ServiceManagement
import SwiftUI

@main
struct OpenBudsApp: App {
    @NSApplicationDelegateAdaptor(MenuBarController.self) private var menuBar

    var body: some Scene {
        // The menu and the Settings window are AppKit-managed (see
        // MenuBarController); an app needs at least one scene.
        Settings { EmptyView() }
    }
}

/// The menu bar item and its popover. A SwiftUI MenuBarExtra window in an app
/// with no Dock icon never became key: it drew greyed out, its buttons
/// swallowed clicks, and it could end up floating away from the icon. An
/// NSPopover stays anchored under the icon, closes on a click outside or Esc,
/// and the app activates while it shows.
@MainActor
final class MenuBarController: NSObject, NSApplicationDelegate, NSPopoverDelegate {
    private let controller = BudsController()
    private var statusItem: NSStatusItem!
    private let popover = NSPopover()
    private var settingsWindow: NSWindow?
    private var statusObserver: AnyCancellable?

    func applicationDidFinishLaunching(_ notification: Notification) {
        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
        statusItem.button?.action = #selector(togglePopover(_:))
        statusItem.button?.target = self
        statusObserver = controller.$status.sink { [weak self] status in
            let name = status == .connected ? "earbuds" : "earbuds.case"
            self?.statusItem.button?.image = NSImage(systemSymbolName: name, accessibilityDescription: "OpenBuds")
        }

        popover.behavior = .transient
        popover.animates = false
        popover.delegate = self
        popover.contentViewController = NSHostingController(rootView: MenuContent(
            controller: controller,
            openSettings: { [weak self] in self?.showSettings() },
            close: { [weak self] in self?.popover.performClose(nil) }
        ))
        controller.start()
    }

    @objc private func togglePopover(_ sender: NSStatusBarButton) {
        if popover.isShown {
            popover.performClose(sender)
            return
        }
        NSApp.activate()
        popover.show(relativeTo: sender.bounds, of: sender, preferredEdge: .minY)
        popover.contentViewController?.view.window?.makeKey()
    }

    private func showSettings() {
        popover.performClose(nil)
        if settingsWindow == nil {
            let window = NSWindow(contentViewController: NSHostingController(rootView: SettingsView(controller: controller)))
            window.title = "OpenBuds Settings"
            window.styleMask = [.titled, .closable]
            window.isReleasedWhenClosed = false
            window.center()
            settingsWindow = window
        }
        NSApp.activate()
        settingsWindow?.makeKeyAndOrderFront(nil)
    }
}

struct MenuContent: View {
    @ObservedObject var controller: BudsController
    let openSettings: () -> Void
    let close: () -> Void

    var body: some View {
        let availability = controller.availability
        VStack(alignment: .leading, spacing: 12) {
            Text(controller.deviceName).font(.headline)
            statusLine
            if let state = controller.state, controller.status == .connected {
                HStack(spacing: 16) {
                    BatteryView(label: "Left", battery: state.left, symbol: "earbud.left")
                    BatteryView(label: "Right", battery: state.right, symbol: "earbud.right")
                    BatteryView(label: "Case", battery: state.caseBattery, symbol: "earbuds.case")
                }
                Divider()
                if !availability.listeningModes.isEmpty {
                    Text("Listening mode").font(.subheadline).foregroundStyle(.secondary)
                }
                HStack {
                    ForEach(availability.listeningModes, id: \.self) { mode in
                        Button(mode.title) { controller.setMode(mode) }
                            .buttonStyle(.bordered)
                            .tint(state.listeningMode == mode ? .accentColor : nil)
                            .disabled(!availability.canSetMode)
                    }
                }
                if let hint = availability.modeHint {
                    Text(hint).font(.caption).foregroundStyle(.secondary)
                }
                if let level = state.noiseCancelingLevel, let levels = availability.levelRange {
                    Text("Noise cancelling level").font(.subheadline).foregroundStyle(.secondary)
                    Picker("Noise cancelling level", selection: Binding(
                        get: { level },
                        set: { controller.setNoiseCancelingLevel($0) }
                    )) {
                        ForEach(levels, id: \.self) { Text("\($0)").tag($0) }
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
                Button("Settings…") { openSettings() }
                .disabled(!availability.canOpenSettings)
                Spacer()
                Button("Quit") { NSApp.terminate(nil) }
                    .keyboardShortcut("q")
                    .disabled(!availability.canQuit)
            }
        }
        .padding(14)
        .frame(width: 320)
        .onExitCommand { close() }
    }

    @ViewBuilder private var statusLine: some View {
        switch controller.status {
        case .noEarbuds:
            Text("No soundcore earbuds paired with this Mac.").foregroundStyle(.secondary)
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
    @ObservedObject var controller: BudsController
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
            UntestedControlsSetting(controller: controller)
        }
        .padding(20)
        .frame(width: 360)
    }
}
