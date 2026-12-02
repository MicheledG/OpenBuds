// SPDX-License-Identifier: GPL-3.0-or-later
// The app: a menu bar item with an anchored panel, and a Settings window.
// See adr/0004-macos-menu-bar-app.md and docs/design/macos-menu.md.

import Combine
import OpenBudsKit
import OpenBudsUI
import ServiceManagement
import SwiftUI

@main
struct OpenBudsApp: App {
    @NSApplicationDelegateAdaptor(MenuBarController.self) private var menuBar

    var body: some Scene {
        // The panel and the Settings window are AppKit-managed (see
        // MenuBarController); an app needs at least one scene.
        Settings { EmptyView() }
    }
}

enum Defaults {
    static let transparencyDuringCalls = "transparencyDuringCalls"
    static let pauseMediaDuringCalls = "pauseMediaDuringCalls"
    static let askedLaunchAtLogin = "askedLaunchAtLogin"
}

/// The menu bar item and its panel. The panel is a borderless window placed
/// right under the item, like the system's menu bar modules; it activates the
/// app so its controls take the first click, and closes on a click outside,
/// on Esc, or when another window takes the focus.
@MainActor
final class MenuBarController: NSObject, NSApplicationDelegate, NSWindowDelegate {
    let controller = BudsController()
    private var statusItem: NSStatusItem!
    private var panel: MenuPanel!
    private var settingsWindow: NSWindow?
    private var observers: Set<AnyCancellable> = []
    private var outsideClickMonitor: Any?
    private let callMonitor = CallMonitor()
    private var calls = CallTransparency()
    private var shownPresence: DevicePresence?
    /// True only while media is paused by OpenBuds, so only that is resumed.
    private var pausedMedia = false

    func applicationDidFinishLaunching(_ notification: Notification) {
        UserDefaults.standard.register(defaults: [Defaults.transparencyDuringCalls: true, Defaults.pauseMediaDuringCalls: true])

        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
        statusItem.button?.action = #selector(togglePanel(_:))
        statusItem.button?.target = self

        var actions = PanelActions()
        actions.setMode = { [weak self] in self?.controller.userSetMode($0) }
        actions.setLevel = { [weak self] in self?.controller.setNoiseCancelingLevel($0) }
        actions.setWearingDetection = { [weak self] in self?.controller.setWearingDetection($0) }
        actions.connect = { [weak self] in self?.controller.connect() }
        actions.refresh = { [weak self] in self?.controller.refresh() }
        actions.openBluetoothSettings = {
            NSWorkspace.shared.open(URL(string: "x-apple.systempreferences:com.apple.BluetoothSettings")!)
        }
        actions.openSettings = { [weak self] in self?.showSettings() }
        actions.quit = { NSApp.terminate(nil) }
        actions.close = { [weak self] in self?.closePanel() }

        panel = MenuPanel()
        panel.delegate = self
        let host = NSHostingView(rootView: PanelHost(controller: controller, actions: actions) { [weak self] size in
            self?.resizePanel(to: size)
        })
        host.sizingOptions = []
        panel.contentView = host

        controller.objectWillChange
            .receive(on: RunLoop.main)
            .sink { [weak self] _ in self?.updateStatusItem() }
            .store(in: &observers)
        updateStatusItem()

        controller.onUserModeChange = { [weak self] in self?.calls.userChangedMode() }
        callMonitor.budsAddress = { [weak self] in
            guard let self, self.controller.status == .connected else { return nil }
            return self.controller.deviceAddress
        }
        callMonitor.onCallChange = { [weak self] active in self?.callChanged(active) }
        callMonitor.start()

        controller.start()
        askLaunchAtLoginOnce()
    }

    // MARK: Status item

    private func updateStatusItem() {
        // objectWillChange fires before the change lands; read it next turn.
        DispatchQueue.main.async { [weak self] in
            guard let self, let button = self.statusItem.button else { return }
            let presence = self.controller.presence
            let description = self.statusDescription(presence)
            // Only touch the button when something changed: resetting the
            // image makes the menu bar item flash.
            if presence != self.shownPresence {
                self.shownPresence = presence
                button.image = NSImage(systemSymbolName: presence.symbolName, accessibilityDescription: description)
                button.appearsDisabled = !presence.isConnected
            }
            if button.toolTip != description { button.toolTip = description }
        }
    }

    private func statusDescription(_ presence: DevicePresence) -> String {
        var parts = [controller.deviceName, presence.summary]
        if presence.isConnected, let mode = controller.state?.listeningMode { parts.append(mode.title) }
        return parts.joined(separator: " – ")
    }

    // MARK: Panel

    @objc private func togglePanel(_ sender: NSStatusBarButton) {
        if panel.isVisible {
            closePanel()
        } else {
            showPanel()
        }
    }

    private func showPanel() {
        resizePanel(to: panel.contentView?.fittingSize ?? NSSize(width: 300, height: 200))
        NSApp.activate()
        panel.makeKeyAndOrderFront(nil)
        statusItem.button?.highlight(true)
        outsideClickMonitor = NSEvent.addGlobalMonitorForEvents(matching: [.leftMouseDown, .rightMouseDown]) { [weak self] _ in
            MainActor.assumeIsolated { self?.closePanel() }
        }
    }

    private func closePanel() {
        guard panel.isVisible else { return }
        panel.orderOut(nil)
        statusItem.button?.highlight(false)
        if let outsideClickMonitor { NSEvent.removeMonitor(outsideClickMonitor) }
        outsideClickMonitor = nil
    }

    /// Keeps the panel's top edge just under the menu bar item and inside the screen.
    private func resizePanel(to size: NSSize) {
        guard size.width > 0, size.height > 0,
              let buttonWindow = statusItem.button?.window,
              let screen = buttonWindow.screen ?? NSScreen.main else { return }
        let item = buttonWindow.frame
        let visible = screen.visibleFrame
        var x = item.midX - 24
        x = min(max(x, visible.minX + 8), visible.maxX - size.width - 8)
        let top = item.minY - 5
        panel.setFrame(NSRect(x: x, y: top - size.height, width: size.width, height: size.height), display: true)
        panel.invalidateShadow()
    }

    func windowDidResignKey(_ notification: Notification) {
        if (notification.object as? NSWindow) === panel { closePanel() }
    }

    // MARK: Settings

    private func showSettings() {
        closePanel()
        if settingsWindow == nil {
            let window = NSWindow(contentViewController: NSHostingController(rootView: SettingsHost(controller: controller)))
            window.title = "OpenBuds Settings"
            window.styleMask = [.titled, .closable]
            window.isReleasedWhenClosed = false
            window.center()
            settingsWindow = window
        }
        NSApp.activate()
        settingsWindow?.makeKeyAndOrderFront(nil)
    }

    /// Asks once, on the first run, whether to open at login.
    private func askLaunchAtLoginOnce() {
        let defaults = UserDefaults.standard
        guard !defaults.bool(forKey: Defaults.askedLaunchAtLogin) else { return }
        defaults.set(true, forKey: Defaults.askedLaunchAtLogin)
        guard SMAppService.mainApp.status != .enabled else { return }
        let alert = NSAlert()
        alert.messageText = "Open OpenBuds at login?"
        alert.informativeText = "OpenBuds lives in the menu bar. You can change this later in OpenBuds Settings."
        alert.addButton(withTitle: "Open at Login")
        alert.addButton(withTitle: "Not Now")
        NSApp.activate()
        if alert.runModal() == .alertFirstButtonReturn {
            try? SMAppService.mainApp.register()
        }
    }

    // MARK: Calls

    /// The microphone opened (a call, dictation, a voice memo) or closed
    /// while the earbuds are in use, after the debounce.
    private func callChanged(_ active: Bool) {
        let defaults = UserDefaults.standard
        let mode = controller.state?.listeningMode
        if active {
            if defaults.bool(forKey: Defaults.pauseMediaDuringCalls), MediaKeys.canPost,
               CallMonitor.mediaIsPlaying() == true {
                MediaKeys.playPause()
                pausedMedia = true
                // If the media did not stop, the key went elsewhere: do not resume later.
                DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in
                    MainActor.assumeIsolated {
                        if CallMonitor.mediaIsPlaying() == true { self?.pausedMedia = false }
                    }
                }
            }
            guard defaults.bool(forKey: Defaults.transparencyDuringCalls) else { return }
            if let target = calls.callStarted(currentMode: mode) { controller.setMode(target) }
        } else {
            if let previous = calls.callEnded(currentMode: mode) { controller.setMode(previous) }
            if pausedMedia {
                pausedMedia = false
                if CallMonitor.mediaIsPlaying() != true { MediaKeys.playPause() }
            }
        }
    }
}

/// A borderless panel that can take the keyboard focus and closes on Esc.
final class MenuPanel: NSPanel {
    init() {
        super.init(contentRect: NSRect(x: 0, y: 0, width: 300, height: 200),
                   styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: true)
        isOpaque = false
        backgroundColor = .clear
        hasShadow = true
        level = .popUpMenu
        collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary, .transient]
        isReleasedWhenClosed = false
        hidesOnDeactivate = false
    }

    override var canBecomeKey: Bool { true }

    override func cancelOperation(_ sender: Any?) {
        (delegate as? MenuBarController)?.perform(#selector(MenuBarController.closeFromPanel))
    }
}

extension MenuBarController {
    @objc func closeFromPanel() { closePanel() }
}

/// Feeds the controller's state to the panel and reports the panel's size.
struct PanelHost: View {
    @ObservedObject var controller: BudsController
    let actions: PanelActions
    let onSize: (NSSize) -> Void

    var body: some View {
        PanelView(model: controller.panelModel, actions: actions)
            .fixedSize()
            .onGeometryChange(for: CGSize.self) { $0.size } action: { onSize($0) }
    }
}

struct SettingsHost: View {
    @ObservedObject var controller: BudsController
    @AppStorage(Defaults.transparencyDuringCalls) private var transparencyDuringCalls = true
    @AppStorage(Defaults.pauseMediaDuringCalls) private var pauseMediaDuringCalls = true
    @State private var canPostMediaKeys = MediaKeys.canPost
    @State private var launchAtLogin = SMAppService.mainApp.status == .enabled
    @State private var error: String?

    var body: some View {
        SettingsForm(
            launchAtLogin: $launchAtLogin,
            transparencyDuringCalls: $transparencyDuringCalls,
            pauseMediaDuringCalls: $pauseMediaDuringCalls,
            canPauseMedia: canPostMediaKeys,
            allowPausingMedia: { MediaKeys.requestPermission() },
            launchAtLoginError: error,
            deviceName: controller.deviceName,
            state: controller.state,
            version: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "development"
        ) {
            UntestedControlsSetting(controller: controller)
        }
        .onReceive(NotificationCenter.default.publisher(for: NSApplication.didBecomeActiveNotification)) { _ in
            canPostMediaKeys = MediaKeys.canPost
        }
        .onChange(of: launchAtLogin) { _, enabled in
            do {
                if enabled { try SMAppService.mainApp.register() } else { try SMAppService.mainApp.unregister() }
                error = nil
            } catch let failure {
                error = failure.localizedDescription
            }
        }
    }
}
