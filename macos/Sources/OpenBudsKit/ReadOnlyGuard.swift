// SPDX-License-Identifier: GPL-3.0-or-later

/// Every send goes through this check. The state request is always allowed.
/// The only write is the sound modes command (06 81) with a well-formed body.
/// Each kind of change is enabled by default only after a field test on a
/// real device has proven it (docs/research/probe-plan.md).
public enum WritePolicy {
    /// Noise-cancelling level in noise cancelling mode: proven by the field
    /// test of 2026-12-02 (levels 5 → 5, 5 → 3, 3 → 5 acknowledged and applied).
    public static let levelWritesEnabledByDefault = true
    /// Listening-mode switches: proven by the field test of 2026-12-02
    /// (noise cancelling → transparency → normal → noise cancelling).
    public static let modeWritesEnabledByDefault = true

    /// Set by the probe's `set --allow-write` and by the app's hidden
    /// field-test setting. Never set by default.
    nonisolated(unsafe) public static var fieldTestOverride = false

    public static var levelWritesEnabled: Bool { levelWritesEnabledByDefault || fieldTestOverride }
    public static var modeWritesEnabled: Bool { modeWritesEnabledByDefault || fieldTestOverride }

    /// The transport check: the state request, or a well-formed sound modes
    /// body while any write is enabled. Callers check `allowsChange` first.
    public static func allows(_ packet: Packet) -> Bool {
        if packet.command == .requestState && packet.body.isEmpty { return true }
        guard levelWritesEnabled || modeWritesEnabled, packet.command == .setSoundModes else { return false }
        return SoundModes(body: packet.body)?.isWritable == true
    }

    /// Whether the apps may send `target` while the earbuds report `current`.
    public static func allowsChange(from current: SoundModes, to target: SoundModes) -> Bool {
        guard target.isWritable, target != current else { return false }
        guard target.mode == current.mode else { return modeWritesEnabled }
        if let level = target.noiseCancelingLevel, current.mode == .noiseCanceling,
           current.with(noiseCancelingLevel: level) == target {
            return levelWritesEnabled
        }
        // Any other change within one mode has not been field-tested.
        return fieldTestOverride
    }
}
