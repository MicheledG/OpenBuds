// SPDX-License-Identifier: GPL-3.0-or-later
// What the menu bar app does on its own after the control channel fails to
// open. Resetting the link (close and reopen it) unsticks a channel that never
// finishes opening, but it drops audio for a few seconds; done on every
// timeout it made the earbuds connect and disconnect over and over. So the app
// resets the link at most once by itself and retries a plain open a few times,
// then waits for the user. See adr/0004-macos-menu-bar-app.md criterion 10.

public struct LinkRecovery: Equatable, Sendable {
    /// Waits before the automatic retries of a plain open, then none.
    public static let retryDelays: [Double] = [2, 5, 15]
    /// Wait before the one automatic open that resets the link.
    public static let resetDelay: Double = 2

    /// The last open timed out waiting for the channel.
    public private(set) var lastOpenTimedOut = false
    /// The one automatic link reset was spent; only the user frees it again.
    public private(set) var automaticResetUsed = false
    /// Automatic retries since the last success or user request.
    public private(set) var retries = 0
    /// The open in flight resets the link.
    public private(set) var openResetsLink = false

    public init() {}

    /// The user asked to connect or refresh: their open may reset the link
    /// once (the menu says it drops audio), and automatic retries start over.
    public mutating func userRequested() {
        automaticResetUsed = false
        retries = 0
    }

    /// Called as an open starts. Returns whether it resets the link first.
    /// `byUser` opens reset a stuck link without spending the automatic one.
    public mutating func beginOpen(byUser: Bool) -> Bool {
        let reset = lastOpenTimedOut && (byUser || !automaticResetUsed)
        if reset { automaticResetUsed = true }
        lastOpenTimedOut = false
        openResetsLink = reset
        return reset
    }

    public mutating func opened() {
        retries = 0
        lastOpenTimedOut = false
        openResetsLink = false
    }

    /// The open failed. Returns the delay before the next automatic open, or
    /// nil to wait for the user.
    public mutating func failed(timedOut: Bool) -> Double? {
        let wasReset = openResetsLink
        openResetsLink = false
        lastOpenTimedOut = timedOut
        // A reset that did not help is not repeated on its own.
        if wasReset { return nil }
        if timedOut {
            return automaticResetUsed ? nil : Self.resetDelay
        }
        guard retries < Self.retryDelays.count else { return nil }
        defer { retries += 1 }
        return Self.retryDelays[retries]
    }
}
