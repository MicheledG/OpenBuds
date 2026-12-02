// SPDX-License-Identifier: GPL-3.0-or-later
// Where the earbuds are, as far as the protocol tells us, and the symbol the
// menu bar shows for it. The mapping and how sure we are of each state are in
// docs/design/macos-menu.md.

public enum DevicePresence: Equatable, Sendable {
    /// No control channel: the case is closed, the buds are away, or the Mac
    /// is not connected. Case closed and out of range look the same to us.
    case disconnected
    /// Connected, but neither bud reports a battery level: both sit in the
    /// (open) case. The open lid itself is not observable.
    case inCase
    case leftOnly
    case rightOnly
    case both

    /// A bud reports its battery only while it is out of the case; in the
    /// case the battery push and the state entries carry `ff`.
    public init(connected: Bool, state: BudsState?) {
        guard connected, let state else {
            self = .disconnected
            return
        }
        switch (state.left != nil, state.right != nil) {
        case (true, true): self = .both
        case (true, false): self = .leftOnly
        case (false, true): self = .rightOnly
        case (false, false): self = .inCase
        }
    }

    /// Generic SF Symbols only: the AirPods-shaped symbols may only depict
    /// Apple products.
    public var symbolName: String {
        switch self {
        case .disconnected: return "earbuds.case"
        case .inCase: return "earbuds.case.fill"
        case .leftOnly: return "earbud.left"
        case .rightOnly: return "earbud.right"
        case .both: return "earbuds"
        }
    }

    public var isConnected: Bool { self != .disconnected }

    public var summary: String {
        switch self {
        case .disconnected: return "Not connected"
        case .inCase: return "In the case"
        case .leftOnly: return "Left earbud in use"
        case .rightOnly: return "Right earbud in use"
        case .both: return "Connected"
        }
    }
}
