// SPDX-License-Identifier: GPL-3.0-or-later
// Whether the control channel still answers. The earbuds answer every request
// and acknowledge every write; a channel can stay open while nothing comes
// back (another device took the controls, or the channel dropped without
// closing). So every send starts a wait, any packet from the earbuds ends it,
// and a wait longer than `timeout` means the controls are lost. Checked only
// after the app sends something: no polling. The Android app has the same
// type. See adr/0018-controls-lost-shows-audio-only.md.

public struct ControlLiveness: Equatable, Sendable {
    public static let defaultTimeout: Double = 5

    public let timeout: Double
    /// When the oldest unanswered send went out, or nil when all were answered.
    public private(set) var waitingSince: Double?

    public init(timeout: Double = defaultTimeout) {
        self.timeout = timeout
    }

    public mutating func sent(at now: Double) {
        if waitingSince == nil { waitingSince = now }
    }

    public mutating func received() { waitingSince = nil }

    public func isLost(at now: Double) -> Bool {
        guard let waitingSince else { return false }
        return now - waitingSince >= timeout
    }
}
