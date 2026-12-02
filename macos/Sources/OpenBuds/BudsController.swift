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

    private var connection: RFCOMMConnection?
    private var connectNotification: IOBluetoothUserNotification?
    private var disconnectNotification: IOBluetoothUserNotification?
    private var pollTimer: Timer?

    /// The earbuds may not push changes on their own; read the state this often.
    private let pollInterval: TimeInterval = 60

    var canWrite: Bool { WritePolicy.writesEnabled && status == .connected }

    func start() {
        connectNotification = IOBluetoothDevice.register(forConnectNotifications: self, selector: #selector(deviceConnected(_:device:)))
        attachToConnectedEarbuds()
    }

    func refresh() {
        if connection?.isOpen == true {
            requestState()
        } else {
            attachToConnectedEarbuds()
        }
    }

    func setMode(_ mode: ListeningMode) {
        // Writes stay off until the command is confirmed on a real device.
        guard canWrite else { return }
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
        status = .connecting
        let connection = RFCOMMConnection(device: device)
        connection.onPacket = { [weak self] packet in
            MainActor.assumeIsolated { self?.handle(packet) }
        }
        connection.onClose = { [weak self] in
            MainActor.assumeIsolated { self?.channelClosed() }
        }
        do {
            try connection.open()
            self.connection = connection
            status = .connected
            disconnectNotification = device.register(forDisconnectNotification: self, selector: #selector(deviceDisconnected(_:device:)))
            requestState()
            pollTimer?.invalidate()
            pollTimer = Timer.scheduledTimer(withTimeInterval: pollInterval, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated { self?.requestState() }
            }
        } catch {
            status = .failed("\(error)")
        }
    }

    private func requestState() {
        do {
            try connection?.send(Packet(direction: .outbound, command: .requestState))
        } catch {
            status = .failed("\(error)")
        }
    }

    private func handle(_ packet: Packet) {
        guard packet.command == .requestState, let decoded = BudsState(stateBody: packet.body) else { return }
        state = decoded
        lastUpdate = Date()
    }

    private func channelClosed() {
        pollTimer?.invalidate()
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
