// SPDX-License-Identifier: GPL-3.0-or-later
// What the menu panel shows, as plain values, so the panel renders the same
// in the app and in the snapshot tests. See docs/design/macos-menu.md.

import Foundation
import OpenBudsKit

public struct PanelModel: Equatable {
    public enum Connection: Equatable {
        case noEarbuds
        case disconnected
        case connecting
        case connected
        case failed(String)
        /// Audio plays here and another device holds the controls (the earbuds
        /// serve one at a time). `holder` is that device's name when known,
        /// `taking` while "Take control here" runs, `stillThere` when the
        /// earbuds refused it again.
        case audioOnly(holder: String?, taking: Bool = false, stillThere: Bool = false)
    }

    public var deviceName: String
    public var connection: Connection
    public var state: BudsState?
    public var lastUpdate: Date?
    public var isRefreshing: Bool
    public var availability: MenuAvailability
    /// The media key permission's name when it is needed but off, else nil.
    public var permissionNeeded: String?
    /// The other connected device's name when the audio can be switched to it.
    public var switchTarget: String?
    /// The Mac's audio link to the earbuds is up (offers Reconnect earbuds after an error).
    public var linkUp = false
    /// The user gave the controls away: the name of the device that may take them.
    public var handedOffTo: String??

    public init(
        deviceName: String = "soundcore Liberty Buds 2",
        connection: Connection,
        state: BudsState?,
        lastUpdate: Date? = nil,
        isRefreshing: Bool = false,
        availability: MenuAvailability
    ) {
        self.deviceName = deviceName
        self.connection = connection
        self.state = state
        self.lastUpdate = lastUpdate
        self.isRefreshing = isRefreshing
        self.availability = availability
    }

    public var presence: DevicePresence {
        if case .audioOnly = connection { return .audioOnly }
        return DevicePresence(connected: connection == .connected, state: state)
    }

    /// The state, only while connected: a stale state is never shown as live.
    public var liveState: BudsState? { connection == .connected ? state : nil }

    /// The buttons under the status: "Take control here", or after an error
    /// "Try again" and "Reconnect earbuds".
    public var showsRecoveryActions: Bool {
        switch connection {
        case .failed, .audioOnly: return true
        case .connected: return handedOffTo != nil
        default: return false
        }
    }

    public var statusText: String {
        switch connection {
        case .noEarbuds: return "Not paired with this Mac"
        case .disconnected: return "Not connected"
        case .connecting: return "Connecting…"
        case .failed: return "Could not connect"
        case .audioOnly(let holder, _, _): return "Connected · controls on \(holder ?? "another device")"
        case .connected: return presence.summary
        }
    }
}

/// What the panel's controls do. Every action has a no-op default so a
/// snapshot can render the panel without a device.
public struct PanelActions {
    public var setMode: (ListeningMode) -> Void = { _ in }
    public var setLevel: (Int) -> Void = { _ in }
    public var setWearingDetection: (Bool) -> Void = { _ in }
    public var connect: () -> Void = {}
    /// Takes the control channel from another device that has let it go.
    public var takeControl: () -> Void = {}
    /// Resets the Bluetooth link (audio drops briefly); the user's choice only.
    public var reconnectEarbuds: () -> Void = {}
    public var refresh: () -> Void = {}
    public var openBluetoothSettings: () -> Void = {}
    public var openSettings: () -> Void = {}
    public var openPermissionSettings: () -> Void = {}
    public var switchAudio: () -> Void = {}
    public var disconnect: () -> Void = {}
    public var quit: () -> Void = {}
    public var close: () -> Void = {}

    public init() {}
}

extension ListeningMode {
    public var title: String {
        switch self {
        case .noiseCanceling: return "Noise Cancellation"
        case .transparency: return "Transparency"
        case .normal: return "Off"
        }
    }

    /// Generic person symbols in the spirit of the system's noise control icons.
    public var symbolName: String {
        switch self {
        case .noiseCanceling: return "person.and.background.striped.horizontal"
        case .transparency: return "person.wave.2.fill"
        case .normal: return "person.fill"
        }
    }

    /// Order of the buttons: the order the earbuds cycle through on a long press.
    public static let panelOrder: [ListeningMode] = [.noiseCanceling, .transparency, .normal]
}
