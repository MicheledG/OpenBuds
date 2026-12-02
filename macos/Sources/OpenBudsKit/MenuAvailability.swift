// SPDX-License-Identifier: GPL-3.0-or-later
// Which menu controls take clicks, kept apart from SwiftUI so it can be
// tested. See adr/0004-macos-menu-bar-app.md (criterion 3: write actions stay
// disabled until the write command is confirmed).

public struct MenuAvailability: Equatable, Sendable {
    /// The sound modes the connected earbuds last reported, nil when not connected.
    public let connectedModes: SoundModes?

    public init(connectedModes: SoundModes?) {
        self.connectedModes = connectedModes
    }

    /// Listening-mode buttons: only once mode switching passed its field test.
    public var canSetMode: Bool { WritePolicy.modeWritesEnabled && connectedModes != nil }

    /// Noise-cancelling level: the earbuds only apply it in noise cancelling mode.
    public var canSetLevel: Bool { WritePolicy.levelWritesEnabled && connectedModes?.mode == .noiseCanceling }

    /// Refresh, Settings and Quit never depend on the earbuds.
    public var canRefresh: Bool { true }
    public var canOpenSettings: Bool { true }
    public var canQuit: Bool { true }

    /// Why the listening-mode buttons are disabled, nil when they are enabled.
    public var modeHint: String? {
        guard !canSetMode else { return nil }
        if !WritePolicy.modeWritesEnabled {
            return "Changing the mode from the Mac is not available yet. Long-press an earbud to switch."
        }
        return nil
    }

    /// Why the level control is disabled, nil when it is enabled.
    public var levelHint: String? {
        guard !canSetLevel, connectedModes != nil else { return nil }
        if connectedModes?.mode != .noiseCanceling { return "The level applies in noise cancelling mode." }
        return nil
    }
}
