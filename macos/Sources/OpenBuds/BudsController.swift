// SPDX-License-Identifier: GPL-3.0-or-later
// Keeps the control channel to the Liberty Buds 2 while they are connected
// to this Mac and publishes their state to the menu. See
// adr/0004-macos-menu-bar-app.md.

import Foundation
import IOBluetooth
import OpenBudsBluetooth
import OpenBudsKit

@MainActor
final class BudsController: NSObject, ObservableObject {
    enum Status: Equatable {
        case noEarbuds
        case disconnected
        case connecting
        case connected
        case failed(String)
    }

    @Published private(set) var status: Status = .noEarbuds
    @Published private(set) var state: BudsState?
    @Published private(set) var lastUpdate: Date?
    /// True from a Refresh click until the earbuds answer, so the click shows.
    @Published private(set) var isRefreshing = false

    private var connection: RFCOMMConnection?
    private var connectNotification: IOBluetoothUserNotification?
    private var disconnectNotification: IOBluetoothUserNotification?
    private var pollTimer: Timer?
    private var retryWork: DispatchWorkItem?
    private var failedAttempts = 0
    private var lastOpenTimedOut = false

    /// Waits before reopening after a failed open: 2 s, 5 s, 15 s, then every 60 s.
    private let retryDelays: [TimeInterval] = [2, 5, 15, 60]

    /// The earbuds may not push changes on their own; read the state this often.
    private let pollInterval: TimeInterval = 60

    private var refreshWork: DispatchWorkItem?
    private var refreshTimeout: DispatchWorkItem?

    private var connectedModes: SoundModes? { status == .connected ? state?.soundModes : nil }
    var availability: MenuAvailability { MenuAvailability(connectedModes: connectedModes) }

    /// Hidden setting for field tests of the mode and level commands:
    /// `defaults write io.github.micheledg.openbuds fieldTestWrites -bool true`.
    static let fieldTestWritesKey = "fieldTestWrites"

    func start() {
        WritePolicy.fieldTestOverride = UserDefaults.standard.bool(forKey: Self.fieldTestWritesKey)
        BluetoothAccess.requestIfNeeded()
        connectNotification = IOBluetoothDevice.register(forConnectNotifications: self, selector: #selector(deviceConnected(_:device:)))
        attachToConnectedEarbuds()
    }

    func refresh() {
        if connection?.isOpen == true {
            isRefreshing = true
            let timeout = DispatchWorkItem { [weak self] in
                MainActor.assumeIsolated { self?.isRefreshing = false }
            }
            refreshTimeout?.cancel()
            refreshTimeout = timeout
            DispatchQueue.main.asyncAfter(deadline: .now() + 5, execute: timeout)
            requestState()
        } else if connection == nil {
            failedAttempts = 0
            attachToConnectedEarbuds()
        }
    }

    func setMode(_ mode: ListeningMode) {
        guard let modes = connectedModes else { return }
        send(modes.with(mode: mode), from: modes)
    }

    func setNoiseCancelingLevel(_ level: Int) {
        guard let modes = connectedModes else { return }
        send(modes.with(noiseCancelingLevel: level), from: modes)
    }

    private func send(_ modes: SoundModes, from current: SoundModes) {
        guard WritePolicy.allowsChange(from: current, to: modes) else { return }
        do {
            try connection?.send(modes.setPacket())
        } catch {
            status = .failed("\(error)")
            return
        }
        // The earbuds push 06 01 on a mode change; read the state too, so a
        // level change shows even if they do not push it.
        scheduleRefresh(after: 1)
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
        open(device)
    }

    private func open(_ device: IOBluetoothDevice) {
        guard connection == nil else { return }
        retryWork?.cancel()
        switch BluetoothAccess.current {
        case .denied, .restricted:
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
        status = .connecting
        let connection = RFCOMMConnection(device: device)
        self.connection = connection
        connection.onPacket = { [weak self] packet in
            MainActor.assumeIsolated { self?.handle(packet) }
        }
        connection.onClose = { [weak self] in
            MainActor.assumeIsolated { self?.channelClosed() }
        }
        // A channel that never finishes opening is unstuck by reconnecting the link once.
        let resetLink = lastOpenTimedOut
        lastOpenTimedOut = false
        connection.open(resetLink: resetLink) { [weak self] result in
            MainActor.assumeIsolated { self?.opened(connection, device: device, result: result) }
        }
    }

    private func opened(_ connection: RFCOMMConnection, device: IOBluetoothDevice, result: Result<Void, ConnectionError>) {
        guard connection === self.connection else { return }
        switch result {
        case .success:
            failedAttempts = 0
            status = .connected
            disconnectNotification = device.register(forDisconnectNotification: self, selector: #selector(deviceDisconnected(_:device:)))
            requestState()
            pollTimer?.invalidate()
            pollTimer = Timer.scheduledTimer(withTimeInterval: pollInterval, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated { self?.requestState() }
            }
        case .failure(let error):
            self.connection = nil
            if case .timedOut(.channelOpen) = error { lastOpenTimedOut = true }
            status = .failed(([error.description] + error.hints.prefix(1)).joined(separator: " "))
            guard device.isConnected() else { return }
            let delay = retryDelays[min(failedAttempts, retryDelays.count - 1)]
            failedAttempts += 1
            scheduleRetry(device, after: delay)
        }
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
            status = .failed("\(error)")
        }
    }

    private func handle(_ packet: Packet) {
        if BudsState.refreshTriggers.contains(packet.command) {
            scheduleRefresh(after: 1)
            return
        }
        let next: BudsState?
        if let state {
            next = state.applying(packet)
        } else if packet.command == .requestState {
            next = BudsState(stateBody: packet.body)
        } else {
            // A push before the first full state: read it.
            scheduleRefresh(after: 0.2)
            next = nil
        }
        if packet.command == .requestState {
            refreshTimeout?.cancel()
            isRefreshing = false
        }
        guard let next else { return }
        state = next
        lastUpdate = Date()
    }

    private func channelClosed() {
        pollTimer?.invalidate()
        refreshWork?.cancel()
        refreshTimeout?.cancel()
        isRefreshing = false
        retryWork?.cancel()
        connection = nil
        status = .disconnected
    }

    @objc private func deviceConnected(_ notification: IOBluetoothUserNotification, device: IOBluetoothDevice) {
        guard connection == nil, Earbuds.controlChannelID(device) != nil else { return }
        // Give the audio profiles a moment before opening the control channel.
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
            MainActor.assumeIsolated { self?.open(device) }
        }
    }

    @objc private func deviceDisconnected(_ notification: IOBluetoothUserNotification, device: IOBluetoothDevice) {
        notification.unregister()
        connection?.close()
        channelClosed()
    }
}
