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
            .commands {
                CommandGroup(replacing: .appSettings) {
                    Button(L("Settings…")) { menuBar.showSettings() }
                        .keyboardShortcut(",")
                }
            }
    }
}

enum Defaults {
    static let transparencyDuringCalls = "transparencyDuringCalls"
    static let pauseMediaDuringCalls = "pauseMediaDuringCalls"
    static let askedLaunchAtLogin = "askedLaunchAtLogin"
    static let resumeFromCase = "resumeFromCase"
    static let autoInstallUpdates = "autoInstallUpdates"
    static let lastUpdateCheck = "lastUpdateCheck"
    /// The panel was open when the app relaunched into a new version.
    static let reopenPanel = "reopenPanelAfterRelaunch"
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
    private var showPanelAtLaunch = false
    private var settingsWindow: NSWindow?
    private var observers: Set<AnyCancellable> = []
    private var outsideClickMonitor: Any?
    private var itemClickMonitor: Any?
    private let callMonitor = CallMonitor()
    private let bundleWatcher = BundleWatcher()
    /// A new version is on disk; relaunch once the call ends.
    private var relaunchWhenIdle = false
    private var updating = false
    private var calls = CallTransparency()
    private var caseResume = CaseResume()
    private var callActive = false
    /// Looks, a while after a pause for a call, whether the media stopped.
    private var pauseCheck: DispatchWorkItem?
    private var shownPresence: DevicePresence?
    /// The earbuds address the call monitor last saw (nil while not connected).
    private var callMonitorKey: String??

    /// What a click on the item does; see StatusItemClicks.
    private var clicks = StatusItemClicks()
    private let permissions = PermissionState.shared
    /// True only while media is paused by OpenBuds, so only that is resumed.
    private var pausedMedia = false

    func applicationDidFinishLaunching(_ notification: Notification) {
        UserDefaults.standard.register(defaults: [
            Defaults.transparencyDuringCalls: true, Defaults.pauseMediaDuringCalls: true, Defaults.resumeFromCase: true,
        ])

        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
        // The action stays for VoiceOver and keyboard presses. Mouse clicks are
        // taken before the button sees them (`itemClickMonitor`): the button's own
        // click tracking resets its highlight when the mouse goes up, which left
        // the item unhighlighted with the panel open. Now only the panel's
        // state sets the highlight, as with the system's menu extras.
        statusItem.button?.action = #selector(statusItemClicked(_:))
        statusItem.button?.target = self
        itemClickMonitor = NSEvent.addLocalMonitorForEvents(matching: [.leftMouseDown, .rightMouseDown]) { [weak self] event in
            let window = event.window
            let right = event.type == .rightMouseDown || event.modifierFlags.contains(.control)
            let handled = MainActor.assumeIsolated { () -> Bool in
                guard let self, let button = self.statusItem.button, window === button.window else { return false }
                // Like the system's menu extras: act on mouse down; right-click gets the menu.
                self.itemClicked(right: right)
                return true
            }
            return handled ? nil : event
        }

        var actions = PanelActions()
        actions.setMode = { [weak self] in self?.controller.userSetMode($0) }
        actions.setLevel = { [weak self] in self?.controller.setNoiseCancelingLevel($0) }
        actions.setWearingDetection = { [weak self] in self?.controller.setWearingDetection($0) }
        actions.connect = { [weak self] in self?.controller.connect() }
        actions.takeControl = { [weak self] in self?.controller.takeControl() }
        actions.reconnectEarbuds = { [weak self] in self?.controller.reconnectEarbuds() }
        actions.refresh = { [weak self] in self?.controller.refresh() }
        actions.openBluetoothSettings = {
            NSWorkspace.shared.open(URL(string: "x-apple.systempreferences:com.apple.BluetoothSettings")!)
        }
        actions.openSettings = { [weak self] in self?.showSettings() }
        actions.openPermissionSettings = { [weak self] in
            self?.closePanel()
            MediaKeys.openPermissionSettings()
        }
        actions.switchAudio = { [weak self] in
            guard let self, let target = self.controller.switchTarget else { return }
            self.closePanel()
            self.controller.switchAudio(to: target)
        }
        actions.disconnect = { [weak self] in
            guard let self else { return }
            self.closePanel()
            self.confirmDisconnect()
        }
        actions.quit = { NSApp.terminate(nil) }
        actions.close = { [weak self] in self?.closePanel() }

        panel = MenuPanel()
        panel.delegate = self
        let host = NSHostingView(rootView: PanelHost(controller: controller, actions: actions) { [weak self] size in
            self?.resizePanel(to: size)
        })
        host.sizingOptions = []
        panel.contentView = host

        // The main queue, not RunLoop.main: the run loop's default mode waits
        // while a menu is open or the mouse is tracking, which held the icon back.
        controller.objectWillChange
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.updateStatusItem() }
            .store(in: &observers)
        updateStatusItem()

        controller.onUserModeChange = { [weak self] in self?.calls.userChangedMode() }
        callMonitor.budsAddress = { [weak self] in
            guard let self, self.controller.audioLinkUp else { return nil }
            return self.controller.deviceAddress
        }
        callMonitor.onCallChange = { [weak self] active in self?.callChanged(active) }
        callMonitor.wantsMediaSamples = { UserDefaults.standard.bool(forKey: Defaults.resumeFromCase) }
        callMonitor.onMediaSample = { [weak self] playing in
            guard let self else { return }
            if let playing {
                if playing != self.caseResume.playing {
                    let apps = CallMonitor.mediaApps().joined(separator: ", ")
                    Log.resume.notice("audio output \(playing ? "running" : "stopped", privacy: .public): \(apps.isEmpty ? "no app" : apps, privacy: .public)")
                }
                self.followResume { $0.playback(playing, at: Date()) }
                self.controller.playbackChanged(playing: playing)
            } else if self.caseResume.playing != nil {
                self.caseResume.reset("the earbuds are not the audio output")
                self.controller.playbackChanged(playing: nil)
            }
        }
        callMonitor.onCallEdge = { [weak self] in
            if UserDefaults.standard.bool(forKey: Defaults.transparencyDuringCalls) { self?.controller.callEdge() }
        }
        caseResume.onNote = { line in Log.resume.notice("\(line, privacy: .public)") }
        controller.onBudSignal = { [weak self] detail in
            self?.followResume { $0.budSignal(at: Date(), detail: detail) }
        }
        callMonitor.start()
        NotificationCenter.default.addObserver(forName: UserDefaults.didChangeNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.callMonitor.refresh() }
        }

        NSWorkspace.shared.notificationCenter.addObserver(forName: NSWorkspace.willSleepNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.controller.letGo() }
        }
        NSWorkspace.shared.notificationCenter.addObserver(forName: NSWorkspace.didWakeNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated {
                guard let self, self.uiShown else { return }
                self.controller.uiOpened(takesBack: false)
            }
        }

        controller.start()
        askLaunchAtLoginOnce()

        // Homebrew or a manual copy replaced the bundle: relaunch into it.
        bundleWatcher.onNewVersion = { [weak self] version in
            guard let self, !self.updating else { return }
            Log.control.notice("OpenBuds \(version, privacy: .public) is on disk: relaunching")
            self.relaunchSoon()
        }
        bundleWatcher.start()
        if showPanelAtLaunch || UserDefaults.standard.bool(forKey: Defaults.reopenPanel) {
            showPanelAtLaunch = false
            UserDefaults.standard.removeObject(forKey: Defaults.reopenPanel)
            DispatchQueue.main.async { [weak self] in MainActor.assumeIsolated { self?.showPanel() } }
        }
        autoUpdateIfDue()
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
                self.presenceChanged(presence)
                button.image = NSImage(systemSymbolName: presence.symbolName, accessibilityDescription: description)
                self.syncButton()
            }
            if button.toolTip != description {
                button.toolTip = description
                button.setAccessibilityLabel(description)
            }
            // The call monitor only looks at the earbuds' address while they play
            // here, wherever their controls are.
            let audioKey = self.controller.audioLinkUp ? self.controller.deviceAddress : nil
            if audioKey != self.callMonitorKey {
                self.callMonitorKey = audioKey
                self.callMonitor.refresh()
            }
        }
    }

    private func statusDescription(_ presence: DevicePresence) -> String {
        var parts = [controller.deviceName, presence.summary]
        if presence.isConnected, let mode = controller.state?.listeningMode { parts.append(mode.title) }
        return parts.joined(separator: " – ")
    }

    // MARK: Panel

    /// VoiceOver or a keyboard press on the item.
    @objc private func statusItemClicked(_ sender: NSStatusBarButton) {
        itemClicked(right: false)
    }

    private func itemClicked(right: Bool) {
        if right {
            showContextMenu()
            return
        }
        switch clicks.leftClick(panelVisible: panel.isVisible, at: Date()) {
        case .open: showPanel()
        case .close: closePanel()
        case .ignore: break
        }
    }

    @objc private func togglePanelFromMenu() {
        if panel.isVisible { closePanel() } else { showPanel() }
    }

    private func showPanel() {
        resizePanel(to: panel.contentView?.fittingSize ?? NSSize(width: 300, height: 200))
        NSApp.activate()
        panel.makeKeyAndOrderFront(nil)
        syncButton()
        outsideClickMonitor = NSEvent.addGlobalMonitorForEvents(matching: [.leftMouseDown, .rightMouseDown]) { [weak self] _ in
            MainActor.assumeIsolated { self?.closePanel(fromOutside: true) }
        }
        permissions.refresh()
        updateUIShown(panelOpened: true)
        autoUpdateIfDue()
    }

    /// The panel is open or the Settings window is in use: the controls stay
    /// on this Mac meanwhile, and go a moment after. A Settings window left
    /// open behind other apps does not keep them from another device.
    private var uiShown = false
    private func updateUIShown(settingsClosing: Bool = false, panelOpened: Bool = false) {
        let shown = panel.isVisible || (!settingsClosing && NSApp.isActive && settingsWindow?.isVisible == true)
        guard shown != uiShown || panelOpened else { return }
        uiShown = shown
        if shown { controller.uiOpened(takesBack: panelOpened) } else { controller.uiClosed() }
    }

    func applicationDidBecomeActive(_ notification: Notification) { updateUIShown() }
    func applicationDidResignActive(_ notification: Notification) { updateUIShown() }

    /// `fromOutside`: a click elsewhere or the loss of focus closed it, which
    /// may be the same click as the one on the item that comes next.
    private func closePanel(fromOutside: Bool = false) {
        guard panel.isVisible else { return }
        if fromOutside { clicks.closedFromOutside(at: Date()) } else { clicks.reset() }
        panel.orderOut(nil)
        syncButton()
        if let outsideClickMonitor { NSEvent.removeMonitor(outsideClickMonitor) }
        outsideClickMonitor = nil
        updateUIShown()
    }

    /// Like the system's menu bar extras: the item stays highlighted exactly
    /// while the panel is open, and a state without controls is drawn
    /// dimmed but stays clickable (no `appearsDisabled`). Mouse clicks never
    /// reach the button's own tracking (see `itemClickMonitor`), so nothing
    /// else changes the highlight.
    private func syncButton() {
        applyButtonLook()
    }

    private func applyButtonLook() {
        guard let button = statusItem.button else { return }
        let look = StatusItemLook(presence: controller.presence, panelOpen: panel.isVisible)
        if button.isHighlighted != look.highlighted { button.highlight(look.highlighted) }
        if button.appearsDisabled { button.appearsDisabled = false }
        button.alphaValue = look.alpha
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

    func windowWillClose(_ notification: Notification) {
        if (notification.object as? NSWindow) === settingsWindow { updateUIShown(settingsClosing: true) }
    }

    func windowDidResignKey(_ notification: Notification) {
        if (notification.object as? NSWindow) === panel { closePanel(fromOutside: true) }
    }

    // MARK: Links

    /// openbuds:// links, from Shortcuts, Raycast or a script.
    func application(_ application: NSApplication, open urls: [URL]) {
        for link in urls.compactMap(AppLink.init) {
            switch link {
            case .mode(let mode): controller.userSetMode(mode)
            case .nextMode: controller.userNextMode()
            case .level(let level): controller.userSetNoiseCanceling(level: level)
            case .connect: controller.connect()
            case .panel:
                // A link that launches the app arrives before the menu bar item exists.
                if panel == nil {
                    showPanelAtLaunch = true
                } else if !panel.isVisible {
                    showPanel()
                }
            }
        }
    }

    // MARK: Right-click menu

    private func showContextMenu() {
        guard let button = statusItem.button else { return }
        let menu = NSMenu()
        menu.addItem(item(L("Toggle Panel"), #selector(togglePanelFromMenu)))
        menu.addItem(.separator())
        if controller.presence.isConnected, controller.availability.canSetMode {
            for mode in controller.availability.listeningModes {
                let entry = item(mode.title, #selector(setModeFromMenu(_:)))
                entry.tag = Int(mode.rawValue)
                entry.state = controller.state?.listeningMode == mode ? .on : .off
                menu.addItem(entry)
            }
            menu.addItem(.separator())
        }
        menu.addItem(item(L("About OpenBuds"), #selector(showAbout)))
        menu.addItem(item(L("Check for Updates…"), #selector(checkForUpdates)))
        menu.addItem(item(L("Settings…"), #selector(showSettingsFromMenu), key: ","))
        menu.addItem(.separator())
        menu.addItem(item(L("Quit OpenBuds"), #selector(quitFromMenu), key: "q"))
        // Shown right after the click, under the item; the item is highlighted
        // while the menu is open and the next left click opens the panel.
        clicks.reset()
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                guard let self else { return }
                if self.panel.isVisible { self.closePanel() }
                button.highlight(true)
                menu.popUp(positioning: nil, at: NSPoint(x: 0, y: button.bounds.height + 5), in: button)
                button.highlight(false)
                self.clicks.reset()
            }
        }
    }

    private func item(_ title: String, _ action: Selector, key: String = "") -> NSMenuItem {
        let item = NSMenuItem(title: title, action: action, keyEquivalent: key)
        item.target = self
        return item
    }

    @objc private func setModeFromMenu(_ sender: NSMenuItem) {
        if let mode = ListeningMode(rawValue: UInt8(sender.tag)) { controller.userSetMode(mode) }
    }

    @objc private func showSettingsFromMenu() { showSettings() }
    @objc private func quitFromMenu() { NSApp.terminate(nil) }

    @objc private func showAbout() {
        closePanel()
        let credits = NSMutableAttributedString(
            string: L("Free software under the GPL-3.0-or-later. Not affiliated with the earbuds' manufacturer.") + "\n",
            attributes: [.font: NSFont.systemFont(ofSize: NSFont.smallSystemFontSize), .foregroundColor: NSColor.secondaryLabelColor])
        credits.append(NSAttributedString(
            string: "github.com/MicheledG/OpenBuds",
            attributes: [.font: NSFont.systemFont(ofSize: NSFont.smallSystemFontSize),
                         .link: URL(string: "https://github.com/MicheledG/OpenBuds")!]))
        let centered = NSMutableParagraphStyle()
        centered.alignment = .center
        credits.addAttribute(.paragraphStyle, value: centered, range: NSRange(location: 0, length: credits.length))
        NSApp.activate()
        NSApp.orderFrontStandardAboutPanel(options: [.credits: credits])
    }

    /// Reads the project's releases: the newest version and, when attached,
    /// the zip and its checksum the app can install itself.
    private func fetchReleases() async -> (latest: String?, update: UpdateCheck.Update?) {
        let current = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "development"
        var request = URLRequest(url: UpdateCheck.releasesAPI, timeoutInterval: 15)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("OpenBuds/\(current)", forHTTPHeaderField: "User-Agent")
        guard let (data, _) = try? await URLSession.shared.data(for: request),
              let releases = try? UpdateCheck.decode(data) else { return (nil, nil) }
        return (UpdateCheck.latestVersion(in: releases), UpdateCheck.latestUpdate(in: releases))
    }

    private var currentVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "development"
    }

    /// "Check for Updates…": says what it found and offers Update Now.
    @objc private func checkForUpdates() {
        closePanel()
        Task { @MainActor in
            let (latest, update) = await self.fetchReleases()
            UserDefaults.standard.set(Date(), forKey: Defaults.lastUpdateCheck)
            Self.outsideMainQueue { self.showUpdateResult(current: self.currentVersion, latest: latest, update: update) }
        }
    }

    /// With "Install updates automatically" on: when the app starts or the
    /// panel opens, at most every six hours. No timer, no background work.
    private func autoUpdateIfDue() {
        let defaults = UserDefaults.standard
        guard defaults.bool(forKey: Defaults.autoInstallUpdates), !updating,
              UpdateCheck.isDue(now: Date(), lastCheck: defaults.object(forKey: Defaults.lastUpdateCheck) as? Date) else { return }
        defaults.set(Date(), forKey: Defaults.lastUpdateCheck)
        Task { @MainActor in
            let (_, update) = await self.fetchReleases()
            guard let update, UpdateCheck.isNewer(update.version, than: self.currentVersion) else { return }
            await self.install(update, quietly: true)
        }
    }

    private func install(_ update: UpdateCheck.Update, quietly: Bool) async {
        guard !updating else { return }
        updating = true
        do {
            try await SelfUpdater.install(update)
            Log.control.notice("updated to \(update.version, privacy: .public)")
            relaunchSoon()
        } catch {
            updating = false
            Log.control.notice("update to \(update.version, privacy: .public) failed: \(String(describing: error), privacy: .public)")
            guard !quietly else { return }
            let reason = (error as? SelfUpdateError)?.message ?? error.localizedDescription
            Self.outsideMainQueue {
                let alert = NSAlert()
                alert.messageText = L("OpenBuds could not update")
                alert.informativeText = reason
                alert.addButton(withTitle: L("Open Releases Page"))
                alert.addButton(withTitle: L("Cancel"))
                NSApp.activate()
                if alert.runModal() == .alertFirstButtonReturn { NSWorkspace.shared.open(UpdateCheck.releasesPage) }
            }
        }
    }

    /// Runs `work`, which shows an alert, from the run loop itself. From a task or
    /// a dispatched block the open alert would hold the main queue: call
    /// detection, the hand-over of the controls and the menu bar item would all stop.
    private static func outsideMainQueue(_ work: @escaping @MainActor () -> Void) {
        RunLoop.main.perform(inModes: [.common]) { MainActor.assumeIsolated { work() } }
    }

    /// Relaunch into the bundle now on disk, keeping the panel open if it was;
    /// during a call, once the call has ended.
    private func relaunchSoon() {
        if callActive {
            relaunchWhenIdle = true
            return
        }
        relaunchWhenIdle = false
        UserDefaults.standard.set(panel.isVisible, forKey: Defaults.reopenPanel)
        SelfUpdater.relaunch()
    }

    private func showUpdateResult(current: String, latest: String?, update: UpdateCheck.Update?) {
        let alert = NSAlert()
        let installable = update.map { UpdateCheck.isNewer($0.version, than: current) } ?? false
        if let latest, UpdateCheck.isNewer(latest, than: current) {
            alert.messageText = L("OpenBuds %@ is available", latest)
            alert.informativeText = installable
                ? L("You have %@. OpenBuds downloads the update, checks it, and reopens.", current)
                : L("You have %@. Update it with Homebrew: brew upgrade --cask openbuds", current)
            alert.addButton(withTitle: installable ? L("Update Now") : L("Open Releases Page"))
            alert.addButton(withTitle: L("Later"))
        } else if latest != nil {
            alert.messageText = L("OpenBuds is up to date")
            alert.informativeText = L("You have the latest version, %@.", current)
            alert.addButton(withTitle: L("OK"))
        } else {
            alert.messageText = L("Could not check for updates")
            alert.informativeText = L("The releases list could not be read. You have %@; the releases page lists the newest version.", current)
            alert.addButton(withTitle: L("Open Releases Page"))
            alert.addButton(withTitle: L("Cancel"))
        }
        NSApp.activate()
        let response = alert.runModal()
        guard response == .alertFirstButtonReturn else { return }
        if installable, let update, latest != nil {
            Task { @MainActor in await self.install(update, quietly: false) }
        } else if latest == nil || (latest.map { UpdateCheck.isNewer($0, than: current) } ?? false) {
            NSWorkspace.shared.open(UpdateCheck.releasesPage)
        }
    }

    // MARK: Settings

    func showSettings() {
        closePanel()
        if settingsWindow == nil {
            let check: () -> Void = { [weak self] in self?.checkForUpdates() }
            let controller = controller
            let tabs = SettingsTabsController()
            tabs.add(L("General"), symbol: "gearshape", SettingsHost(controller: controller, checkForUpdates: check) {
                GeneralSettingsPane(values: $0)
            })
            tabs.add(L("Earbuds"), symbol: "earbuds", SettingsHost(controller: controller, checkForUpdates: check) {
                EarbudsSettingsPane(values: $0) {
                    EarbudControlsHost(controller: controller) { EarbudSettingsSection(controls: $0) }
                    UntestedControlsSetting(controller: controller)
                }
            })
            tabs.add(L("Controls"), symbol: "hand.tap", EarbudControlsHost(controller: controller) {
                TouchControlsSettingsPane(controls: $0)
            })
            tabs.add(L("Devices"), symbol: "laptopcomputer.and.iphone", EarbudControlsHost(controller: controller) {
                DevicesSettingsPane(controls: $0)
            })
            tabs.add(L("About"), symbol: "info.circle", SettingsHost(controller: controller, checkForUpdates: check) {
                AboutSettingsPane(values: $0)
            })
            let window = NSWindow(contentViewController: tabs)
            window.styleMask = [.titled, .closable]
            window.toolbarStyle = .preference
            window.isReleasedWhenClosed = false
            window.center()
            window.delegate = self
            settingsWindow = window
        }
        NSApp.activate()
        settingsWindow?.makeKeyAndOrderFront(nil)
        updateUIShown()
    }

    /// Asks once, on the first run, whether to open at login.
    private func askLaunchAtLoginOnce() {
        let defaults = UserDefaults.standard
        guard !defaults.bool(forKey: Defaults.askedLaunchAtLogin) else { return }
        defaults.set(true, forKey: Defaults.askedLaunchAtLogin)
        guard SMAppService.mainApp.status != .enabled else { return }
        let alert = NSAlert()
        alert.messageText = L("Open OpenBuds at login?")
        alert.informativeText = L("OpenBuds lives in the menu bar. You can change this later in OpenBuds Settings.")
        alert.addButton(withTitle: L("Open at Login"))
        alert.addButton(withTitle: L("Not Now"))
        NSApp.activate()
        if alert.runModal() == .alertFirstButtonReturn {
            try? SMAppService.mainApp.register()
        }
    }

    // MARK: Resume from the case

    /// Feeds the resume rules; once they wait for a bud to reach the case, the controls stay.
    private func followResume(_ change: (inout CaseResume) -> Void) {
        let wasArmed = caseResume.isArmed
        change(&caseResume)
        if caseResume.isArmed, !wasArmed { controller.holdForRemovedBud() }
    }

    /// Resumes playback once when the bud whose removal paused it goes into
    /// the case while the other stays out. See docs/design/resume-from-case.md.
    private func presenceChanged(_ presence: DevicePresence) {
        // The controls are elsewhere for now: the buds are still where they were.
        guard presence != .audioOnly else { return }
        guard caseResume.presence(presence, at: Date()) else { return }
        guard UserDefaults.standard.bool(forKey: Defaults.resumeFromCase) else {
            Log.resume.notice("not resumed: Resume Playback is off in Settings")
            return
        }
        guard !callActive else {
            Log.resume.notice("not resumed: a call or recording is in progress")
            return
        }
        guard MediaKeys.canPost else {
            Log.resume.error("not resumed: \(MediaKeys.permissionLogName, privacy: .public) is off for OpenBuds")
            permissions.refresh()
            return
        }
        guard CallMonitor.mediaIsPlaying() != true else {
            Log.resume.notice("not resumed: media is playing")
            return
        }
        Log.resume.notice("resumed: play/pause key sent")
        MediaKeys.playPause()
    }

    // MARK: Calls

    /// The microphone opened (a call, dictation, a voice memo) or closed
    /// while the earbuds are in use, after the debounce.
    private func callChanged(_ active: Bool) {
        callActive = active
        if !active, relaunchWhenIdle {
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
                MainActor.assumeIsolated { self?.relaunchSoon() }
            }
        }
        let defaults = UserDefaults.standard
        if active {
            if defaults.bool(forKey: Defaults.pauseMediaDuringCalls), MediaKeys.canPost,
               CallMonitor.mediaIsPlaying() == true {
                MediaKeys.playPause()
                pausedMedia = true
                // If the media did not stop, the key went elsewhere: do not resume later. Some
                // apps keep their audio output open for a few seconds after a pause.
                let check = DispatchWorkItem { [weak self] in
                    MainActor.assumeIsolated {
                        if CallMonitor.mediaIsPlaying() == true { self?.pausedMedia = false }
                    }
                }
                pauseCheck?.cancel()
                pauseCheck = check
                DispatchQueue.main.asyncAfter(deadline: .now() + 10, execute: check)
            }
            guard defaults.bool(forKey: Defaults.transparencyDuringCalls) else { return }
            controller.forCall { [weak self] in
                guard let self, self.callActive else { return }
                let mode = self.controller.state?.listeningMode
                // The end of the last call never got the controls: its mode is
                // still to be put back only while transparency lasts.
                if self.calls.inCall, mode != .transparency { _ = self.calls.callEnded(currentMode: nil) }
                if let target = self.calls.callStarted(currentMode: mode) { self.controller.setMode(target) }
            }
        } else {
            pauseCheck?.cancel()
            pauseCheck = nil
            if calls.inCall {
                controller.forCall { [weak self] in
                    guard let self, !self.callActive else { return }
                    if let previous = self.calls.callEnded(currentMode: self.controller.state?.listeningMode) { self.controller.setMode(previous) }
                }
            }
            if pausedMedia {
                pausedMedia = false
                // The earbuds left but the call goes on: the music would play over it.
                if CallMonitor.mediaIsPlaying() != true, !CallMonitor.someProcessRecords() { MediaKeys.playPause() }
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
extension MenuBarController {
    /// Disconnects this Mac; asks first when another device would take over the audio.
    func confirmDisconnect() {
        if let other = controller.otherConnectedDevice {
            let alert = NSAlert()
            alert.messageText = L("Disconnect %@ from this Mac?", controller.deviceName)
            alert.informativeText = other.name.isEmpty
                ? L("The other connected device keeps the earbuds and takes over the audio.")
                : L("%@ keeps the earbuds and takes over the audio.", other.name)
            alert.addButton(withTitle: L("Disconnect"))
            alert.addButton(withTitle: L("Cancel"))
            NSApp.activate(ignoringOtherApps: true)
            guard alert.runModal() == .alertFirstButtonReturn else { return }
        }
        controller.disconnectThisMac()
    }
}

struct PanelHost: View {
    @ObservedObject var controller: BudsController
    let actions: PanelActions
    let onSize: (NSSize) -> Void
    @ObservedObject private var permissions = PermissionState.shared
    @AppStorage(Defaults.pauseMediaDuringCalls) private var pauseMediaDuringCalls = true
    @AppStorage(Defaults.resumeFromCase) private var resumeFromCase = true

    private var model: PanelModel {
        var model = controller.panelModel
        model.switchTarget = controller.switchTarget?.name
        if (pauseMediaDuringCalls || resumeFromCase) && !permissions.mediaKeysAllowed {
            model.permissionNeeded = MediaKeys.permissionName
        }
        return model
    }

    var body: some View {
        PanelView(model: model, actions: actions)
            .fixedSize()
            .onGeometryChange(for: CGSize.self) { $0.size } action: { onSize($0) }
    }
}

/// The Settings window: one toolbar tab per pane, as System Settings-style
/// app settings do. The window takes each pane's height.
final class SettingsTabsController: NSTabViewController {
    override init(nibName: NSNib.Name?, bundle: Bundle?) {
        super.init(nibName: nibName, bundle: bundle)
        tabStyle = .toolbar
    }

    required init?(coder: NSCoder) { fatalError("not used") }

    func add<V: View>(_ title: String, symbol: String, _ view: V) {
        let host = NSHostingController(rootView: view)
        host.sizingOptions = .preferredContentSize
        host.title = title
        let item = NSTabViewItem(viewController: host)
        item.label = title
        item.image = NSImage(systemSymbolName: symbol, accessibilityDescription: title)
        addTabViewItem(item)
    }

    override func tabView(_ tabView: NSTabView, didSelect item: NSTabViewItem?) {
        super.tabView(tabView, didSelect: item)
        guard let window = view.window, let size = item?.viewController?.preferredContentSize,
              size.width > 0, size.height > 0 else { return }
        var frame = window.frameRect(forContentRect: NSRect(origin: .zero, size: size))
        frame.origin = NSPoint(x: window.frame.minX, y: window.frame.maxY - frame.height)
        window.setFrame(frame, display: true, animate: window.isVisible)
    }
}

/// Feeds one Settings pane the stored preferences and the controller's state.
struct SettingsHost<Pane: View>: View {
    @ObservedObject var controller: BudsController
    let checkForUpdates: () -> Void
    @ViewBuilder let pane: (SettingsValues) -> Pane
    @AppStorage(Defaults.transparencyDuringCalls) private var transparencyDuringCalls = true
    @AppStorage(Defaults.pauseMediaDuringCalls) private var pauseMediaDuringCalls = true
    @AppStorage(Defaults.resumeFromCase) private var resumeFromCase = true
    @AppStorage(Defaults.autoInstallUpdates) private var autoInstallUpdates = false
    @ObservedObject private var permissions = PermissionState.shared
    @State private var launchAtLogin = SMAppService.mainApp.status == .enabled
    @State private var error: String?

    var body: some View {
        pane(settingsValues)
            .onReceive(NotificationCenter.default.publisher(for: NSApplication.didBecomeActiveNotification)) { _ in
                permissions.refresh()
                launchAtLogin = SMAppService.mainApp.status == .enabled
            }
            .onChange(of: launchAtLogin) { _, enabled in
                guard enabled != (SMAppService.mainApp.status == .enabled) else { return }
                do {
                    if enabled { try SMAppService.mainApp.register() } else { try SMAppService.mainApp.unregister() }
                    error = nil
                } catch let failure {
                    error = failure.localizedDescription
                }
            }
    }

    private var settingsValues: SettingsValues {
        var values = SettingsValues(
            launchAtLogin: $launchAtLogin,
            launchAtLoginError: error,
            transparencyDuringCalls: $transparencyDuringCalls,
            pauseMediaDuringCalls: $pauseMediaDuringCalls,
            resumeFromCase: $resumeFromCase,
            canPressMediaKeys: permissions.mediaKeysAllowed,
            permissionName: MediaKeys.permissionName,
            allowMediaKeys: { MediaKeys.openPermissionSettings() },
            checkForUpdates: checkForUpdates,
            deviceName: controller.deviceName,
            state: controller.state,
            version: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "development"
        )
        values.autoInstallUpdates = $autoInstallUpdates
        if controller.status == .audioOnly { values.elsewhere = controller.panelModel.statusText }
        return values
    }
}

/// Feeds the earbud panes the controller's settings, devices and actions.
struct EarbudControlsHost<Pane: View>: View {
    @ObservedObject var controller: BudsController
    @ViewBuilder let pane: (EarbudControls) -> Pane

    var body: some View {
        let connected = controller.status == .connected
        pane(controls(connected: connected))
        .onAppear { controller.startWatchingDevices() }
        .onDisappear { controller.stopWatchingDevices() }
    }

    private func controls(connected: Bool) -> EarbudControls {
        let live = controller.canChangeSettings && controller.controlsHere && !controller.session.handedOff
        var controls = EarbudControls(
            settings: connected ? controller.state?.settings : nil,
            devices: connected ? controller.multipoint.devices : [],
            hostKnown: controller.multipoint.hostKnown,
            finding: controller.finding,
            // Only while the controls are on this Mac; otherwise the last values read, disabled.
            canChange: live,
            canSetEqualizer: live && WritePolicy.equalizerWritesEnabled,
            canSetCustomEqualizer: live && WritePolicy.customEqualizerWritesEnabled,
            apply: { controller.apply($0) },
            setDevice: { controller.setDevice($0, connected: $1) },
            startFinding: { controller.startFinding($0) },
            stopFinding: { controller.stopFinding() }
        )
        controls.controlsHere = controller.controlsHere
        if controller.status == .audioOnly { controls.elsewhere = controller.panelModel.statusText }
        controls.handedOff = controller.session.handedOff
        controls.takeControl = { controller.takeControl() }
        controls.giveControl = { controller.giveControl() }
        return controls
    }
}
