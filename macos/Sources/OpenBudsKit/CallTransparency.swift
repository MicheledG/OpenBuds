// SPDX-License-Identifier: GPL-3.0-or-later
// Switches to transparency while a call runs and restores the previous mode
// afterwards. Call detection and its debounce live in the app; this type only
// decides which mode to ask for. See docs/design/macos-menu.md.

public struct CallTransparency: Equatable, Sendable {
    /// The mode to restore when the call ends; nil when nothing to restore.
    public private(set) var modeBeforeCall: ListeningMode?
    public private(set) var inCall = false

    public init() {}

    /// A call started (after the debounce). Returns the mode to switch to, if any.
    public mutating func callStarted(currentMode: ListeningMode?) -> ListeningMode? {
        guard !inCall else { return nil }
        inCall = true
        guard let currentMode, currentMode != .transparency else {
            modeBeforeCall = nil
            return nil
        }
        modeBeforeCall = currentMode
        return .transparency
    }

    /// The call ended (after the debounce). Returns the mode to restore, if
    /// any: nothing when the user changed the mode during the call.
    public mutating func callEnded(currentMode: ListeningMode?) -> ListeningMode? {
        guard inCall else { return nil }
        inCall = false
        defer { modeBeforeCall = nil }
        guard let previous = modeBeforeCall, currentMode == .transparency else { return nil }
        return previous
    }

    /// The user picked a mode during the call: do not restore anything later.
    public mutating func userChangedMode() {
        if inCall { modeBeforeCall = nil }
    }
}
