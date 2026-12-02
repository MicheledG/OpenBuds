// SPDX-License-Identifier: GPL-3.0-or-later

/// Nothing is written to the earbuds until a capture of the vendor app has
/// shown the exact bytes (docs/research/probe-plan.md). Every send goes
/// through this check.
public enum WritePolicy {
    /// Flip only together with test vectors for the confirmed write commands.
    public static let writesEnabled = false

    public static func allows(_ packet: Packet) -> Bool {
        if packet.command == .requestState && packet.body.isEmpty { return true }
        return writesEnabled
    }
}
