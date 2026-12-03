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
    }

    public var deviceName: String
    public var connection: Connection
    public var state: BudsState?
    public var lastUpdate: Date?
    public var isRefreshing: Bool
    public var availability: MenuAvailability
    /// The outcome of the last "Pause When Removed" click, shown for a few seconds.
    public var wearingFeedback: WearingFeedback?

    public init(
        deviceName: String = "soundcore Liberty Buds 2",
        connection: Connection,
        state: BudsState?,
        lastUpdate: Date? = nil,
        isRefreshing: Bool = false,
        availability: MenuAvailability,
        wearingFeedback: WearingFeedback? = nil
    ) {
        self.deviceName = deviceName
        self.connection = connection
        self.state = state
        self.lastUpdate = lastUpdate
        self.isRefreshing = isRefreshing
        self.availability = availability
        self.wearingFeedback = wearingFeedback
    }

    public var presence: DevicePresence {
        DevicePresence(connected: connection == .connected, state: state)
    }

    /// The state, only while connected: a stale state is never shown as live.
    public var liveState: BudsState? { connection == .connected ? state : nil }

    public var statusText: String {
        switch connection {
        case .noEarbuds: return "Not paired with this Mac"
        case .disconnected: return "Not connected"
        case .connecting: return "Connecting…"
        case .failed: return "Could not connect"
        case .connected: return presence.summary
        }
    }
}

/// What the earbuds said to a "Pause When Removed" write. The setting itself
/// is never stored or shown: the earbuds do not report it.
public enum WearingFeedback: Equatable {
    case sending(Bool)
    case confirmed(Bool)
    case notConfirmed

    public var text: String {
        switch self {
        case .sending: return "Sending…"
        case .confirmed(let on): return on ? "Turned on" : "Turned off"
        case .notConfirmed: return "Earbuds did not confirm"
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
    public var refresh: () -> Void = {}
    public var openBluetoothSettings: () -> Void = {}
    public var openSettings: () -> Void = {}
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
