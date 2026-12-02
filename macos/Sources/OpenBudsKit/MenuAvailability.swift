// SPDX-License-Identifier: GPL-3.0-or-later
// Which menu controls take clicks, kept apart from SwiftUI so it can be
// tested. See adr/0004-macos-menu-bar-app.md (criterion 3: write actions stay
// disabled until the write command is confirmed) and
// adr/0007-device-profiles-for-soundcore-models.md (unverified models stay
// read-only unless the user enables untested controls).

public struct MenuAvailability: Equatable, Sendable {
    /// The sound modes the connected earbuds last reported, nil when not connected.
    public let connectedModes: SoundModes?
    /// The connected model's profile.
    public let profile: DeviceProfile

    public init(connectedModes: SoundModes?, profile: DeviceProfile = .libertyBuds2, state: BudsState? = nil) {
        self.connectedModes = connectedModes
        self.profile = profile
        self.state = state
    }

    /// Listening-mode buttons: mode switching passed its field test on the
    /// Liberty Buds 2; other models need untested controls enabled.
    public var canSetMode: Bool { WritePolicy.canSetMode(connectedModes, profile: profile) }

    /// Noise-cancelling level: the earbuds only apply it in noise cancelling mode.
    public var canSetLevel: Bool { WritePolicy.canSetLevel(connectedModes, profile: profile) }

    /// The earbuds' state, for controls that depend on more than the sound modes.
    public let state: BudsState?

    /// "Pause when removed" toggle: off in the apps until its field test passes.
    public var canSetWearingDetection: Bool {
        connectedModes != nil && WritePolicy.canSetWearingDetection(state, profile: profile)
    }

    /// The listening modes to show for this model.
    public var listeningModes: [ListeningMode] { profile.listeningModes }

    /// The noise-cancelling levels to show, nil when the model has none OpenBuds can set.
    public var levelRange: ClosedRange<Int>? {
        if case .nibble(_, let levels?, _) = profile.soundModes { return levels }
        return nil
    }

    /// Refresh, Settings and Quit never depend on the earbuds.
    public var canRefresh: Bool { true }
    public var canOpenSettings: Bool { true }
    public var canQuit: Bool { true }

    /// Why the listening-mode buttons are disabled, nil when they are enabled
    /// or there is nothing to explain.
    public var modeHint: String? {
        guard connectedModes != nil, !canSetMode else { return nil }
        switch profile.support {
        case .verified: return nil
        case .unverified: return "Controls for this model are untested. You can turn them on in Settings."
        case .unknown: return "This model is not supported yet: OpenBuds only shows what it reads."
        }
    }

    /// Why the level control is disabled, nil when it is enabled.
    public var levelHint: String? {
        guard !canSetLevel, connectedModes != nil else { return nil }
        if !WritePolicy.profileAllowsWrites(profile) { return nil }
        if connectedModes?.mode != .noiseCanceling { return "The level applies in noise cancelling mode." }
        return nil
    }
}
