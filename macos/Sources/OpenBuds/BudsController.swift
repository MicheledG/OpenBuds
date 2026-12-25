// SPDX-License-Identifier: GPL-3.0-or-later
// Keeps the control channel to soundcore earbuds while they are connected
// to this Mac and publishes their state to the menu. See
// adr/0004-macos-menu-bar-app.md and adr/0007-device-profiles-for-soundcore-models.md.

import Foundation
import IOBluetooth
import OpenBudsBluetooth
import OpenBudsKit
import OpenBudsUI

@MainActor
final class BudsController: NSObject, ObservableObject {
    enum Status: Equatable {
        case noEarbuds
        case disconnected
        case connecting
        case connected
        case failed(String)
        /// The audio link is up and another device holds the controls: the
        /// earbuds serve one control channel at a time. A good state, not an
        /// error. See adr/0025-controls-follow-the-device-in-use.md.
        case audioOnly
    }

    /// Who holds the control channel and when this Mac takes it or lets it go.
    @Published private(set) var session = ControlSession()
    /// The other connected device from the last device list read here, when
    /// exactly one: "controls on <name>". In memory only, never logged.
    @Published private(set) var otherDeviceName: String?

    @Published private(set) var status: Status = .noEarbuds
    @Published private(set) var state: BudsState?
    /// The connected model, detected when the channel opens.
    @Published private(set) var profile: DeviceProfile?
    /// Model codes with untested controls enabled, mirrored from UserDefaults.
    @Published private(set) var untestedControls: Set<String> = []
    @Published private(set) var lastUpdate: Date?
    /// True from a Refresh click until the earbuds answer, so the click shows.
    @Published private(set) var isRefreshing = false
    /// The earbuds' remembered devices, identified by address (kept in
    /// memory only; never shown or logged).
    @Published private(set) var multipoint = MultipointState()
    /// The buds playing the find sound, while it plays.
    @Published private(set) var finding: FindEarbuds?

    private var connection: RFCOMMConnection?
    private var connectNotification: IOBluetoothUserNotification?
    private var disconnectNotification: IOBluetoothUserNotification?
    private var pollTimer: Timer?
    private var retryWork: DispatchWorkItem?
    private var tickWork: DispatchWorkItem?
    /// Actions that need the channel, run once it is open and the state is
    /// read, or dropped when too old.
    private var pendingActions: [(until: Double, run: () -> Void)] = []
    /// The earbuds the channel is open or opening to.
    private var channelDevice: IOBluetoothDevice?
    /// The modes last asked for, until the earbuds report them: a quick second
    /// change starts from here.
    private var aimed: (modes: SoundModes, until: Double)?
    /// When playback stopped with the channel not here: the state read next
    /// tells whether a bud was taken out.
    private var pausedAt: Double?
    private var playingSince: Double?
    /// The last state read while the earbuds are connected, also when the menu
    /// no longer shows it.
    private var lastRead: BudsState?
    /// When `lastRead` was last known to be true: read, or the channel let go
    /// right after.
    private var lastReadAt: Double = 0
    private var playingReadWork: DispatchWorkItem?
    /// The state has been read since the channel last opened.
    private var freshState = false
    /// Every send must be answered; silence means the controls are lost.
    private var liveness = ControlLiveness()
    private var livenessWork: DispatchWorkItem?
    private static var now: Double { Date().timeIntervalSinceReferenceDate }

    /// The earbuds may not push changes on their own; read the state this often.
    private let pollInterval: TimeInterval = 60

    private var refreshWork: DispatchWorkItem?
    private var devicesWork: [DispatchWorkItem] = []
    private var findTimer: Timer?
    private var findStarted: Date?
    private var refreshTimeout: DispatchWorkItem?

    /// What the earbuds last reported; `state` is what the menu shows.
    private var reported: BudsState?
    private var reportedAt: Date?
    /// Pushes often come in bursts (06 01, 01 03, then the state answer):
    /// the menu updates once per burst.
    private var publishWork: DispatchWorkItem?
    private let coalesceDelay: TimeInterval = 0.25
    // The menu shows only state read back from the earbuds, never a value
    // the app wrote: a write shows once the earbuds report it.

    private var connectedModes: SoundModes? { status == .connected ? state?.soundModes : nil }
    /// Where the next change starts from: the modes just asked for, or the ones read back.
    private var currentModes: SoundModes? {
        if let aimed, status == .connected, Self.now < aimed.until { return aimed.modes }
        return connectedModes
    }
    var availability: MenuAvailability {
        MenuAvailability(connectedModes: connectedModes, profile: profile ?? .libertyBuds2, state: status == .connected ? state : nil)
    }

    var presence: DevicePresence {
        if case .audioOnly = status { return .audioOnly }
        return DevicePresence(connected: status == .connected, state: state)
    }

    /// Called after the user picks a mode in the menu (not for automatic changes).
    var onUserModeChange: (() -> Void)?

    /// Called on a bud signal: the in/out-of-ear push (01 bc) or the case push
    /// (01 02), with the command and body bytes for the log (no identifiers).
    var onBudSignal: ((String) -> Void)?

    /// The Bluetooth address of the earbuds in use, for matching audio devices.
    private(set) var deviceAddress: String?

    var panelModel: PanelModel {
        let connection: PanelModel.Connection
        switch status {
        case .noEarbuds: connection = .noEarbuds
        case .disconnected: connection = .disconnected
        case .connecting: connection = .connecting
        case .connected: connection = .connected
        case .failed(let message): connection = .failed(message)
        case .audioOnly:
            connection = .audioOnly(holder: otherDeviceName, taking: session.takingControl,
                                    stillThere: session.refusedAfterUserAsked)
        }
        var model = PanelModel(deviceName: deviceName, connection: connection, state: state, lastUpdate: lastUpdate,
                               isRefreshing: isRefreshing, availability: availability)
        model.linkUp = linkedDevice() != nil
        if session.handedOff, status == .connected { model.handedOffTo = .some(otherDeviceName) }
        model.controlsHere = controlsHere
        model.looksStuck = session.looksStuck
        model.otherDeviceConnected = multipoint.devices.contains { $0.isConnected && !$0.isHost }
        return model
    }

    /// The product name of the connected model, or a generic name.
    var deviceName: String {
        guard let profile else { return L("soundcore earbuds") }
        return profile.support == .unknown ? L("soundcore earbuds") : "soundcore \(profile.displayName)"
    }

    /// Per-model setting "Enable untested controls for this model":
    /// an array of model codes under this key.
    static let untestedControlsKey = "untestedControls"

    func untestedControlsEnabled(for profile: DeviceProfile) -> Bool {
        untestedControls.contains(profile.modelCode)
    }

    /// Unverified models only; the unknown profile never writes whatever is stored here.
    func setUntestedControls(_ enabled: Bool, for profile: DeviceProfile) {
        guard profile.support == .unverified else { return }
        if enabled { untestedControls.insert(profile.modelCode) } else { untestedControls.remove(profile.modelCode) }
        UserDefaults.standard.set(untestedControls.sorted(), forKey: Self.untestedControlsKey)
        WritePolicy.untestedControlsEnabled = untestedControls
    }

    /// Hidden setting for field tests of the mode and level commands:
    /// `defaults write io.github.micheledg.openbuds fieldTestWrites -bool true`.
    static let fieldTestWritesKey = "fieldTestWrites"

    func start() {
        WritePolicy.fieldTestOverride = UserDefaults.standard.bool(forKey: Self.fieldTestWritesKey)
        untestedControls = Set(UserDefaults.standard.stringArray(forKey: Self.untestedControlsKey) ?? [])
        WritePolicy.untestedControlsEnabled = untestedControls
        BluetoothAccess.requestIfNeeded()
        connectNotification = IOBluetoothDevice.register(forConnectNotifications: self, selector: #selector(deviceConnected(_:device:)))
        attachToConnectedEarbuds()
    }

    func refresh() {
        guard connection?.isOpen == true else {
            takeControl()
            return
        }
        isRefreshing = true
            let timeout = DispatchWorkItem { [weak self] in
                MainActor.assumeIsolated { self?.isRefreshing = false }
            }
            refreshTimeout?.cancel()
            refreshTimeout = timeout
            DispatchQueue.main.asyncAfter(deadline: .now() + 5, execute: timeout)
            requestState()
    }

    // MARK: Control hand-over (adr/0025-controls-follow-the-device-in-use.md)

    /// The menu panel or the Settings window opened: take the controls, and
    /// keep asking while another device has them. `takesBack`: opening the
    /// panel is a use that ends "Give controls".
    func uiOpened(takesBack: Bool) { apply(session.uiOpened(takesBack: takesBack)) }

    /// It closed: the controls go after a short linger.
    func uiClosed() {
        session.uiClosed(at: Self.now)
        scheduleTick()
    }

    /// The Mac sleeps: another device may want the controls meanwhile.
    func letGo() {
        updateSession { $0.letGo() }
        tickWork?.cancel()
        tickWork = nil
        pendingActions = []
        release()
    }

    /// The channel is open here and the state has been read since.
    private var hasControls: Bool { connection?.isOpen == true && freshState }

    /// The earbuds play here, wherever their controls are.
    var audioLinkUp: Bool { status == .connected || status == .audioOnly }

    /// The control channel is held on this Mac.
    var controlsHere: Bool { session.control == .held }

    /// "Give controls to <device>": lets the channel go at once and keeps it
    /// away until the user acts here. The other device takes it when OpenBuds
    /// is opened or used there; the earbuds cannot hand it over themselves.
    func giveControl() {
        Log.control.notice("controls given to the other device")
        apply(session.handOff())
    }

    /// "Take control here", Refresh, or any control used while the channel is not here.
    func takeControl() {
        guard linkedDevice() != nil else {
            connect()
            return
        }
        apply(session.userAction(at: Self.now))
    }

    /// A call seems to start or end here; the mode changes after a debounce.
    /// Have the controls and the present mode by then.
    func callEdge() { apply(session.callEdge(at: Self.now)) }

    /// Runs `action` with the present mode read, for a call that started or
    /// ended. Not the user's doing: it leaves controls given away where they are.
    func forCall(_ action: @escaping () -> Void) {
        if hasControls {
            action()
            return
        }
        pendingActions.append((Self.now + ControlSession.callWindow, action))
        apply(session.callEdge(at: Self.now))
    }

    /// Whether audio plays here through the earbuds (with Resume Playback on),
    /// or nil when that ends for another reason. Playback does not keep the
    /// controls: another device may want them for hours of music. When it
    /// stops they are taken for a moment, because the earbuds pause when a bud
    /// leaves the ear and Resume Playback needs to see where that bud goes.
    func playbackChanged(playing: Bool?) {
        if playing == true {
            if playingSince == nil { readOncePlaying(since: Self.now) }
            return
        }
        guard let since = playingSince else { return }
        playingSince = nil
        playingReadWork?.cancel()
        // A system sound is not music. A bud in the case at the last read may
        // be worn again by now.
        guard playing == false, Self.now - since >= Self.shortSound else { return }
        // A read from before this playback cannot tell a bud that left the ear
        // now from one cased long ago.
        if !freshState, lastReadAt >= since { pausedAt = Self.now }
        apply(session.playbackStopped(at: Self.now))
    }

    private static let shortSound: Double = 5

    /// Reads the state once when music has started, for `stateAfterPause` to
    /// compare with.
    private func readOncePlaying(since: Double) {
        playingSince = since
        playingReadWork?.cancel()
        let work = DispatchWorkItem { [weak self] in
            MainActor.assumeIsolated {
                guard let self, self.playingSince == since, self.lastReadAt < since, !self.freshState else { return }
                self.apply(self.session.linkUp(at: Self.now))
            }
        }
        playingReadWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.shortSound, execute: work)
    }

    /// A bud is out of the ear after a pause: the controls stay until it can
    /// have reached the case.
    func holdForRemovedBud() {
        updateSession { $0.hold(at: Self.now, for: ControlSession.removedBudHold) }
        scheduleTick()
    }

    /// Changes the session without republishing when nothing changed: every
    /// publish redraws the panel, the Settings window and the menu bar item.
    private func updateSession(_ change: (inout ControlSession) -> Void) {
        var next = session
        change(&next)
        if next != session { session = next }
    }

    /// Runs `action` with the channel open and the state read; takes the
    /// channel first when it is not here.
    private func whenControlled(_ action: @escaping () -> Void) {
        if connection?.isOpen == true, freshState {
            action()
            apply(session.userAction(at: Self.now))
            return
        }
        pendingActions.append((Self.now + ControlSession.userWindow, action))
        apply(session.userAction(at: Self.now))
    }

    private func runPendingActions() {
        guard connection?.isOpen == true, freshState, !pendingActions.isEmpty else { return }
        // They act on what the menu shows: bring it up to date first.
        publish()
        let actions = pendingActions.filter { Self.now <= $0.until }
        pendingActions = []
        actions.forEach { $0.run() }
    }

    private func apply(_ effect: ControlSession.Effect?) {
        switch effect {
        case .open?:
            guard let device = linkedDevice() else {
                linkEnded()
                status = Earbuds.pairedCandidates().isEmpty ? .noEarbuds : .disconnected
                return
            }
            open(device)
        case .close?:
            release()
        case nil:
            break
        }
        scheduleTick()
    }

    private func scheduleTick() {
        // The other device kept the controls for too long: what was asked for is forgotten.
        if connection == nil, !session.isWaiting(at: Self.now) { pendingActions = [] }
        tickWork?.cancel()
        tickWork = nil
        guard let at = session.nextTick(at: Self.now) else { return }
        let work = DispatchWorkItem { [weak self] in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.tickWork = nil
                self.apply(self.session.tick(at: Self.now))
            }
        }
        tickWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + max(0.05, at - Self.now), execute: work)
    }

    /// Lets the channel go so another device can take it. The menu keeps the
    /// last state read and shows Connected: the controls are free.
    private func release() {
        guard connection != nil else { return }
        if freshState { lastReadAt = Self.now }
        stopFinding()
        connection?.close()
        stopChannelWork()
        connection = nil
        if let device = linkedDevice() {
            status = .connected
            watchDisconnect(device)
        } else {
            linkEnded()
        }
    }

    /// The connected earbuds, if the Mac's link to them is up.
    private func linkedDevice() -> IOBluetoothDevice? {
        Earbuds.pairedCandidates().first { $0.isConnected() && Earbuds.controlChannelID($0) != nil }
    }

    /// The earbuds the app is using, else the ones it would use; nil when none is connected.
    private func connectedDevice() -> IOBluetoothDevice? {
        if let channelDevice, channelDevice.isConnected() { return channelDevice }
        return linkedDevice() ?? Earbuds.pairedCandidates().first { $0.isConnected() }
    }

    /// A mode picked in the menu.
    func userSetMode(_ mode: ListeningMode) {
        onUserModeChange?()
        setMode(mode)
    }

    /// The next mode after the present one, once the present one is known.
    func userNextMode() {
        onUserModeChange?()
        whenControlled { [weak self] in
            guard let self, let modes = self.currentModes, self.availability.canSetMode else { return }
            self.send(modes.with(mode: modes.mode.next(in: self.availability.listeningModes)), from: modes)
        }
    }

    /// Noise cancelling at `level`, from any mode.
    func userSetNoiseCanceling(level: Int) {
        userSetMode(.noiseCanceling)
        setNoiseCancelingLevel(level)
    }

    /// Connects the Mac to the paired earbuds; the control channel opens from
    /// the connect notification.
    func connect() {
        if linkedDevice() != nil {
            takeControl()
            return
        }
        let candidates = Earbuds.pairedCandidates()
        // Connected earbuds whose services the Mac has not read yet come before a pair that is away;
        // a speaker has no known model and does not.
        let here = candidates.first { $0.isConnected() && DeviceCatalog.profile(bluetoothName: $0.name ?? "") != nil }
        guard let device = here ?? candidates.first else {
            status = .noEarbuds
            return
        }
        if device.isConnected() {
            // The Mac has not read this device's services yet: opening the channel reads them.
            _ = session.userAction(at: Self.now)
            open(device)
            return
        }
        status = .connecting
        if device.openConnection(self) != kIOReturnSuccess {
            status = .failed(L("Could not connect to the earbuds. Take them out of the case and try again."))
        }
    }

    /// The user's "Reconnect earbuds": closes and reopens the Bluetooth link,
    /// which drops audio for a few seconds, then opens the control channel.
    /// It unsticks a channel that never finishes opening. Never automatic.
    func reconnectEarbuds() {
        guard let device = connectedDevice() else {
            connect()
            return
        }
        if connection != nil {
            connection?.close()
            stopChannelWork()
            connection = nil
        }
        _ = session.userAction(at: Self.now)
        open(device, resetLink: true)
    }

    @objc func connectionComplete(_ device: IOBluetoothDevice, status result: IOReturn) {
        if result != kIOReturnSuccess {
            status = .failed(L("Could not connect to the earbuds. Take them out of the case and try again."))
        }
    }

    func setMode(_ mode: ListeningMode) {
        whenControlled { [weak self] in
            guard let self, let modes = self.currentModes else { return }
            self.send(modes.with(mode: mode), from: modes)
        }
    }

    func setNoiseCancelingLevel(_ level: Int) {
        whenControlled { [weak self] in
            guard let self, let modes = self.currentModes else { return }
            self.send(modes.with(noiseCancelingLevel: level), from: modes)
        }
    }

    /// "Pause when removed". Does nothing until
    /// `availability.canSetWearingDetection`. The toggle follows the state
    /// read back afterwards, so another device's change shows too.
    func setWearingDetection(_ enabled: Bool) {
        guard hasControls else { whenControlled { [weak self] in self?.setWearingDetection(enabled) }; return }
        guard availability.canSetWearingDetection, state?.wearingDetection != enabled else { return }
        do {
            try connection?.send(WritePolicy.wearingDetectionPacket(enabled: enabled))
        } catch {
            sendFailed(error)
            return
        }
        scheduleRefresh(after: 1)
    }

    // MARK: Earbud settings, devices and find (adr/0012-earbud-settings-beyond-listening-mode.md)

    /// Whether the settings and device controls may be offered: a verified
    /// model, connected, with settings writes enabled.
    var canChangeSettings: Bool {
        status == .connected && profile?.support == .verified && WritePolicy.settingsWritesEnabled
    }

    /// Sends one setting; the controls follow the state read back afterwards.
    func apply(_ write: SettingsWrite) {
        guard hasControls else { whenControlled { [weak self] in self?.apply(write) }; return }
        guard canChangeSettings else { return }
        do {
            try connection?.send(write.packet)
        } catch {
            sendFailed(error)
            return
        }
        // Game mode may restart the link; the reconnect reads the state again.
        scheduleRefresh(after: 1)
    }

    /// Connects or disconnects one remembered device. Never this Mac, and no
    /// disconnect at all while this Mac's own entry cannot be told apart.
    func setDevice(_ entry: MultipointState.Entry, connected: Bool) {
        guard hasControls else { whenControlled { [weak self] in self?.setDevice(entry, connected: connected) }; return }
        guard canChangeSettings, !entry.isHost, entry.isConnected != connected,
              connected || multipoint.hostKnown,
              let current = multipoint.devices.first(where: { $0.address == entry.address }) else { return }
        let write: SettingsWrite = connected ? .connect(address: current.address) : .disconnect(address: current.address)
        do {
            try connection?.send(write.packet)
        } catch {
            sendFailed(error)
            return
        }
        // No acknowledgement comes for a disconnect: read the list again.
        scheduleDevicesRefresh(after: [3, 8])
    }

    // MARK: Switch audio and disconnect this Mac (adr/0014-switch-audio-and-disconnect-this-device.md)

    /// The other connected device the audio can move to: offered when this
    /// Mac's entry is known, exactly one other device is connected, and that
    /// one is not already playing. Nil while no switch method is enabled.
    var switchTarget: MultipointState.Entry? {
        guard canChangeSettings, AudioSwitch.effectiveMethod != nil, multipoint.hostKnown else { return nil }
        let others = multipoint.devices.filter { $0.isConnected && !$0.isHost }
        guard others.count == 1, !others[0].isPlaying else { return nil }
        return others[0]
    }

    /// The other connected device that keeps the earbuds when this Mac disconnects.
    var otherConnectedDevice: MultipointState.Entry? {
        multipoint.devices.first { $0.isConnected && !$0.isHost }
    }

    private var switchSteps: [AudioSwitch.Step] = []

    /// Pauses here, then runs the switch sequence towards `target`.
    func switchAudio(to target: MultipointState.Entry) {
        guard let method = AudioSwitch.effectiveMethod, let current = switchTarget, current.address == target.address,
              let host = multipoint.devices.first(where: \.isHost) else { return }
        if host.isPlaying { MediaKeys.playPause() }
        switchSteps = AudioSwitch.steps(method, host: host.address, other: target.address)
        runSwitchStep()
    }

    private func runSwitchStep() {
        guard !switchSteps.isEmpty else {
            scheduleDevicesRefresh(after: [2, 6])
            return
        }
        let step = switchSteps.removeFirst()
        var delay: TimeInterval = 0.3
        switch step {
        case .send(let write):
            do { try connection?.send(write.packet) } catch { switchSteps = []; return }
        case .wait(let seconds):
            delay = seconds
        case .closeHostLink:
            disconnectThisMac()
        case .reopenHostLink:
            connect()
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
            MainActor.assumeIsolated { self?.runSwitchStep() }
        }
    }

    /// Closes this Mac's link to the earbuds, as the Bluetooth menu's
    /// Disconnect does. Another connected device keeps them.
    func disconnectThisMac() {
        guard let device = connectedDevice() else { return }
        stopFinding()
        connection?.close()
        stopChannelWork()
        connection = nil
        _ = device.closeConnection()
    }

    private var devicesTimer: Timer?

    /// The Devices pane is open: read the list now and every 60 s until it
    /// closes. No device-list polling otherwise.
    func startWatchingDevices() {
        requestDevices()
        devicesTimer?.invalidate()
        devicesTimer = Timer.scheduledTimer(withTimeInterval: pollInterval, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.requestDevices() }
        }
    }

    func stopWatchingDevices() {
        devicesTimer?.invalidate()
        devicesTimer = nil
    }

    func requestDevices() {
        guard status == .connected, profile?.support == .verified else { return }
        try? connection?.send(Packet(direction: .outbound, command: Multipoint.activeSourceCommand))
        try? connection?.send(Packet(direction: .outbound, command: Multipoint.listCommand))
    }

    private func scheduleDevicesRefresh(after delays: [TimeInterval]) {
        devicesWork.forEach { $0.cancel() }
        devicesWork = delays.map { delay in
            let work = DispatchWorkItem { [weak self] in
                MainActor.assumeIsolated { self?.requestDevices() }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
            return work
        }
    }

    /// Whether `address` is this Mac, in either byte order.
    private func isHost(_ address: [UInt8], name: String) -> Bool {
        guard let host = IOBluetoothHostController.default()?.addressAsString() else { return false }
        return multipointAddressMatches(address, host: host)
    }

    /// Plays the find sound on the chosen buds until `stopFinding`, a bud
    /// goes in an ear, or a minute passes.
    func startFinding(_ target: FindEarbuds) {
        guard hasControls else { whenControlled { [weak self] in self?.startFinding(target) }; return }
        guard canChangeSettings, target.left || target.right else { return }
        finding = target
        findStarted = Date()
        sendFind()
        findTimer?.invalidate()
        findTimer = Timer.scheduledTimer(withTimeInterval: FindEarbuds.repeatInterval, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.sendFind() }
        }
    }

    func stopFinding() {
        guard finding != nil else { return }
        findTimer?.invalidate()
        findTimer = nil
        finding = nil
        findStarted = nil
        try? connection?.send(FindEarbuds.stop.packet)
    }

    private func sendFind() {
        guard let finding, let findStarted, Date().timeIntervalSince(findStarted) < FindEarbuds.maxDuration else {
            stopFinding()
            return
        }
        do {
            try connection?.send(finding.write.packet)
        } catch {
            stopFinding()
        }
    }

    private func send(_ modes: SoundModes, from current: SoundModes) {
        guard let profile, WritePolicy.allowsChange(from: current, to: modes, profile: profile) else { return }
        do {
            try connection?.send(modes.setPacket())
        } catch {
            sendFailed(error)
            return
        }
        // The earbuds push 06 01 on a mode change; read the state too, so a
        // level change shows even if they do not push it.
        aimed = (modes, Self.now + 2.5)
        scheduleRefresh(after: 1)
    }

    /// The channel does not take what is sent: it is gone, whatever the system says.
    private func sendFailed(_ error: Error) {
        Log.control.notice("could not send: \(String(describing: error), privacy: .public)")
        if case ConnectionError.blockedByWritePolicy = error { return }
        guard let connection, let device = channelDevice else { return }
        connection.close()
        channelEnded(device)
    }

    private func scheduleRefresh(after delay: TimeInterval) {
        let work = DispatchWorkItem { [weak self] in
            MainActor.assumeIsolated { self?.requestState() }
        }
        refreshWork?.cancel()
        refreshWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
    }

    private func attachToConnectedEarbuds() {
        let candidates = Earbuds.pairedCandidates().filter { Earbuds.controlChannelID($0) != nil || $0.isConnected() }
        guard let device = candidates.first else {
            status = .noEarbuds
            return
        }
        guard device.isConnected() else {
            status = .disconnected
            return
        }
        watchDisconnect(device)
        apply(session.linkUp(at: Self.now))
    }

    /// Opens the control channel. `resetLink` first closes and reopens the
    /// Bluetooth link: only `reconnectEarbuds()` passes it.
    private func open(_ device: IOBluetoothDevice, resetLink: Bool = false) {
        guard connection == nil else { return }
        deviceAddress = device.addressString
        channelDevice = device
        retryWork?.cancel()
        switch BluetoothAccess.current {
        case .denied, .restricted:
            session.notStarted()
            status = .failed(BluetoothAccess.deniedMessage)
            return
        case .notDetermined:
            // The permission prompt is showing; try again once it is answered.
            status = .connecting
            scheduleRetry(device, after: 2)
            return
        case .allowed:
            break
        }
        // Keep the screen steady while the open runs: Connecting only when
        // there is nothing else to show.
        if status != .audioOnly, reported == nil { status = .connecting }
        let connection = RFCOMMConnection(device: device)
        let detected = Earbuds.profile(for: device)
        connection.profile = detected
        profile = detected
        self.connection = connection
        connection.onPacket = { [weak self, weak connection] packet in
            MainActor.assumeIsolated {
                guard let self, connection === self.connection else { return }
                self.liveness.received()
                self.handle(packet)
            }
        }
        connection.onClose = { [weak self, weak connection] in
            MainActor.assumeIsolated {
                guard let self, connection === self.connection else { return }
                self.channelEnded(device)
            }
        }
        connection.onLog = { Log.control.debug("\($0, privacy: .public)") }
        connection.onSent = { [weak self] in
            MainActor.assumeIsolated { self?.watchAnswer(device) }
        }
        connection.open(resetLink: resetLink) { [weak self] result in
            MainActor.assumeIsolated { self?.opened(connection, device: device, result: result) }
        }
    }

    private func opened(_ connection: RFCOMMConnection, device: IOBluetoothDevice, result: Result<Void, ConnectionError>) {
        guard connection === self.connection else { return }
        switch result {
        case .success:
            Log.control.notice("control channel open")
            if let effect = session.opened(at: Self.now) {
                // Given away while the open ran.
                apply(effect)
                return
            }
            freshState = false
            // From "controls on another device" the menu changes with the first
            // answer, so a channel that opens but never answers does not flicker.
            if status != .audioOnly { status = .connected }
            watchDisconnect(device)
            requestState()
            scheduleDevicesRefresh(after: [1])
            pollTimer?.invalidate()
            pollTimer = Timer.scheduledTimer(withTimeInterval: pollInterval, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated { self?.requestState() }
            }
        case .failure(let error):
            Log.control.notice("control channel not opened: \(error.description, privacy: .public)")
            self.connection = nil
            if device.isConnected(), Self.isRefusal(error) {
                // Another device holds the one control channel. While someone
                // wants it here the session asks again; the menu stays as it
                // is meanwhile.
                // A short job nobody watches (a pause, a call) leaves the last
                // values in the menu bar: the other device lets go in a moment.
                let watched = session.isWatched || reported == nil || status != .connected
                updateSession { $0.refused(at: Self.now) }
                if watched, status != .audioOnly { status = .audioOnly }
                watchDisconnect(device)
            } else if device.isConnected() {
                session.notStarted()
                status = .failed(Self.failureMessage(error))
                watchDisconnect(device)
            } else {
                // Only a connection the user asked for reads as an error.
                let asked = session.userClaim
                linkEnded()
                if asked { status = .failed(Self.failureMessage(error)) }
            }
        }
        scheduleTick()
    }

    /// The earbuds turn the channel away while another device holds it; on
    /// this Mac that arrives as a failed or unfinished open of the channel.
    static func isRefusal(_ error: ConnectionError) -> Bool {
        switch error {
        case .openFailed(.channelStart, _), .openFailed(.channelOpen, _), .timedOut(.channelOpen): return true
        default: return false
        }
    }

    /// The error under the device name; the menu shows the two reconnect
    /// buttons below it.
    private static func failureMessage(_ error: ConnectionError) -> String {
        ([error.message] + error.hints.prefix(1)).joined(separator: " ")
    }

    private func scheduleRetry(_ device: IOBluetoothDevice, after delay: TimeInterval) {
        let work = DispatchWorkItem { [weak self] in
            MainActor.assumeIsolated {
                guard let self, self.connection == nil, device.isConnected() else { return }
                self.open(device)
            }
        }
        retryWork?.cancel()
        retryWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
    }

    private func requestState() {
        do {
            try connection?.send(Packet(direction: .outbound, command: .requestState))
        } catch {
            sendFailed(error)
        }
    }

    private func handle(_ packet: Packet) {
        if packet.command == .wearUpdate || packet.command == .twsUpdate {
            onBudSignal?("\(packet.command) [\(packet.body.map { String(format: "%02x", $0) }.joined(separator: " "))]")
        }
        // A bud went in or out of an ear: stop the find sound.
        if packet.command == .wearUpdate { stopFinding() }
        if packet.command.group == 0x0B {
            if packet.body.isEmpty || packet.command.isWrite {
                // An acknowledgement, or a device connected or left: read the list.
                scheduleDevicesRefresh(after: [1])
            } else {
                var next = multipoint
                _ = next.apply(packet, isHost: { [weak self] in self?.isHost($0, name: $1) ?? false })
                // Kept even when unchanged on screen: a first page waits for the rest.
                if next != multipoint {
                    multipoint = next
                    noteOtherDevice()
                }
            }
            return
        }
        if SettingsWrite.acknowledgedCommands.contains(packet.command), packet.body.isEmpty {
            return
        }
        if packet.command == .setWearingDetection {
            // The empty acknowledgement of a "Pause When Removed" write; the
            // state read back after the write is what the switch shows.
            return
        }
        if BudsState.refreshTriggers.contains(packet.command) {
            scheduleRefresh(after: 1)
            return
        }
        if packet.command == .requestState, profile?.support == .unknown {
            refineUnknownProfile(stateBody: packet.body)
        }
        let model = profile ?? .unknown()
        if packet.command == .requestState, !freshState { stateAfterPause(packet, model) }
        let next: BudsState?
        if let reported {
            next = reported.applying(packet, profile: model)
        } else if packet.command == .requestState {
            next = BudsState().applying(packet, profile: model)
        } else {
            // A push before the first full state: read it.
            scheduleRefresh(after: 0.2)
            next = nil
        }
        if packet.command == .requestState {
            refreshTimeout?.cancel()
            if isRefreshing { isRefreshing = false }
            freshState = true
            updateSession { $0.answered() }
            if status != .connected { status = .connected }
        }
        guard let next else { return }
        if packet.command == .requestState, next.wearingDetection == nil, model.support == .verified {
            // A state without entry 27: ask for the setting on its own.
            try? connection?.send(WritePolicy.wearingDetectionQueryPacket)
        }
        reported = next
        lastRead = next
        lastReadAt = Self.now
        if next.soundModes == aimed?.modes { aimed = nil }
        reportedAt = Date()
        schedulePublish()
        runPendingActions()
    }

    /// The first state read after a pause, before it is applied: a bud that
    /// left the ear counts as its missed signal.
    private func stateAfterPause(_ packet: Packet, _ model: DeviceProfile) {
        guard let at = pausedAt else { return }
        pausedAt = nil
        guard Self.now - at <= ControlSession.pauseHold, let before = lastRead,
              let after = BudsState().applying(packet, profile: model),
              CaseResume.budLeftEar(before: before, after: after) else { return }
        onBudSignal?("seen in the state after the pause")
    }

    /// Remembers the one other connected device, for "controls on <name>". The
    /// connected flag is not reliable (docs/protocol/soundcore-d1206.md): with
    /// one other remembered device, it is the one that can have the controls.
    private func noteOtherDevice() {
        guard multipoint.hostKnown else { return }
        let others = multipoint.devices.filter { !$0.isHost }
        let connected = others.filter(\.isConnected)
        let other = connected.count == 1 ? connected[0] : others.count == 1 ? others[0] : nil
        let name = other.flatMap { $0.name.isEmpty ? nil : $0.name }
        if name != otherDeviceName { otherDeviceName = name }
    }

    private func schedulePublish() {
        guard publishWork == nil else { return }
        let work = DispatchWorkItem { [weak self] in
            MainActor.assumeIsolated {
                self?.publishWork = nil
                self?.publish()
            }
        }
        publishWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + coalesceDelay, execute: work)
    }

    /// Shows the reported state. Publishes only real changes, so the menu
    /// does not redraw on every poll.
    private func publish() {
        guard let shown = reported else { return }
        if shown != state { state = shown }
        if let reportedAt, lastUpdate.map({ !Calendar.current.isDate($0, equalTo: reportedAt, toGranularity: .minute) }) ?? true {
            lastUpdate = reportedAt
        }
    }

    /// Last detection step: the model digits a serial number starts with.
    /// Only the digits are read; the serial number is never kept.
    private func refineUnknownProfile(stateBody: [UInt8]) {
        guard let digits = BudsState.modelDigits(stateBody: stateBody),
              let found = DeviceCatalog.profile(serialNumber: digits) else { return }
        profile = found
        connection?.profile = found
    }

    /// The channel closed: audio only while the Mac still has the earbuds'
    /// audio link, disconnected otherwise.
    private func channelEnded(_ device: IOBluetoothDevice) {
        Log.control.notice("control channel lost")
        stopChannelWork()
        connection = nil
        guard device.isConnected() else {
            linkEnded()
            return
        }
        // Another device has the controls now, or the channel dropped: asked
        // for again only while someone looks here.
        session.lost(at: Self.now)
        multipoint = MultipointState()
        reported = nil
        state = nil
        status = .audioOnly
        watchDisconnect(device)
        scheduleTick()
    }

    /// Follows the link, so the menu shows Not connected once audio ends.
    private func watchDisconnect(_ device: IOBluetoothDevice) {
        disconnectNotification?.unregister()
        disconnectNotification = device.register(forDisconnectNotification: self, selector: #selector(deviceDisconnected(_:device:)))
    }

    /// A packet went out: if nothing comes back in time, the controls are lost.
    private func watchAnswer(_ device: IOBluetoothDevice) {
        liveness.sent(at: Date().timeIntervalSinceReferenceDate)
        guard livenessWork == nil else { return }
        scheduleLivenessCheck(device)
    }

    private func scheduleLivenessCheck(_ device: IOBluetoothDevice) {
        guard let since = liveness.waitingSince else { livenessWork = nil; return }
        let work = DispatchWorkItem { [weak self] in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.livenessWork = nil
                if self.liveness.isLost(at: Date().timeIntervalSinceReferenceDate) {
                    self.connection?.close()
                    self.channelEnded(device)
                } else {
                    self.scheduleLivenessCheck(device)
                }
            }
        }
        livenessWork = work
        let delay = max(0.05, since + liveness.timeout - Date().timeIntervalSinceReferenceDate)
        DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
    }

    /// The audio link is down: no channel, nothing held, Not connected.
    private func linkEnded() {
        multipoint = MultipointState()
        connection?.close()
        stopChannelWork()
        connection = nil
        pendingActions = []
        session.linkDown()
        tickWork?.cancel()
        tickWork = nil
        reported = nil
        pausedAt = nil
        playingSince = nil
        playingReadWork?.cancel()
        lastRead = nil
        status = .disconnected
    }

    /// Stops everything that runs only while the channel is open. The last
    /// state read stays on screen while the earbuds are connected.
    private func stopChannelWork() {
        freshState = false
        aimed = nil
        livenessWork?.cancel()
        livenessWork = nil
        liveness.received()
        pollTimer?.invalidate()
        refreshWork?.cancel()
        refreshTimeout?.cancel()
        isRefreshing = false
        retryWork?.cancel()
        publishWork?.cancel()
        publishWork = nil
        devicesWork.forEach { $0.cancel() }
        devicesWork = []
        findTimer?.invalidate()
        findTimer = nil
        finding = nil
        findStarted = nil
    }

    @objc private func deviceConnected(_ notification: IOBluetoothUserNotification, device: IOBluetoothDevice) {
        guard connection == nil, Earbuds.controlChannelID(device) != nil else { return }
        // Give the audio profiles a moment before opening the control channel.
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
            MainActor.assumeIsolated {
                guard let self, device.isConnected() else { return }
                self.watchDisconnect(device)
                // Whatever showed before (an error from a failed attempt too), the link is up now.
                if case .failed = self.status { self.status = .connected }
                if self.status == .disconnected || self.status == .noEarbuds || self.status == .connecting {
                    self.status = .connected
                }
                self.apply(self.session.linkUp(at: Self.now))
            }
        }
    }

    @objc private func deviceDisconnected(_ notification: IOBluetoothUserNotification, device: IOBluetoothDevice) {
        notification.unregister()
        // Another soundcore device left; the earbuds in use are still here.
        if let channelDevice, channelDevice.addressString != device.addressString, channelDevice.isConnected() {
            watchDisconnect(channelDevice)
            return
        }
        linkEnded()
        // Another supported pair may still be connected here.
        if let other = linkedDevice(), other.addressString != device.addressString {
            status = .connected
            watchDisconnect(other)
            apply(session.linkUp(at: Self.now))
        }
    }
}
