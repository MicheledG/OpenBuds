// SPDX-License-Identifier: GPL-3.0-or-later

/// Every send goes through this check. The state request is always allowed.
/// The only write is the sound modes command with a well-formed body, and
/// only once writes are turned on: by default after a field test has proven
/// the command (docs/research/probe-plan.md), or for that field test.
public enum WritePolicy {
    /// Flip only together with test vectors for the confirmed write commands.
    public static let writesEnabledByDefault = false

    /// Set by the probe's `set --allow-write` and by the app's hidden
    /// field-test setting. Never set by default.
    nonisolated(unsafe) public static var fieldTestOverride = false

    public static var writesEnabled: Bool { writesEnabledByDefault || fieldTestOverride }

    public static func allows(_ packet: Packet) -> Bool {
        if packet.command == .requestState && packet.body.isEmpty { return true }
        guard writesEnabled, packet.command == .setSoundModes else { return false }
        return SoundModes(body: packet.body)?.isWritable == true
    }
}
