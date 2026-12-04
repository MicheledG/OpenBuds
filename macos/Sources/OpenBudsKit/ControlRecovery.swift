// SPDX-License-Identifier: GPL-3.0-or-later
// What the app does on its own after the control channel fails to open or
// closes: it only reopens the control channel, a few times with a growing
// wait, then stops and waits for the user. It never closes the Bluetooth link
// to the earbuds by itself (that drops audio; done on every timeout it made
// the earbuds connect and disconnect over and over). Resetting the link is a
// separate action only the user starts. The Android app has the same type.
// See adr/0016-bounded-control-channel-recovery.md.

public struct ControlRecovery: Equatable, Sendable {
    /// Waits, in seconds, before each automatic reopen; then none.
    public static let retryDelays: [Double] = [2, 5, 15]

    /// Automatic reopens since the last success or user request.
    public private(set) var retries = 0

    public init() {}

    /// The user asked to reconnect: automatic reopens start over.
    public mutating func userRequested() { retries = 0 }

    /// The control channel opened.
    public mutating func opened() { retries = 0 }

    /// An open failed. Returns the wait before the next automatic reopen of
    /// the control channel, or nil to stop and wait for the user.
    public mutating func failed() -> Double? {
        guard retries < Self.retryDelays.count else { return nil }
        defer { retries += 1 }
        return Self.retryDelays[retries]
    }
}
