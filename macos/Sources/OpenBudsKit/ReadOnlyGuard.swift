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

// Per-model gate. See adr/0007-device-profiles-for-soundcore-models.md.
extension WritePolicy {
    /// Model codes for which the user turned on "Enable untested controls
    /// for this model". Set by the apps from their settings; empty by default.
    nonisolated(unsafe) public static var untestedControlsEnabled: Set<String> = []

    /// Whether any write may reach this model: verified models always,
    /// unverified models only with untested controls enabled for them,
    /// unknown models never.
    public static func profileAllowsWrites(_ profile: DeviceProfile) -> Bool {
        switch profile.support {
        case .verified: return true
        case .unverified: return untestedControlsEnabled.contains(profile.modelCode)
        case .unknown: return false
        }
    }

    /// The transport check for a given model. The state request is always
    /// allowed; a sound modes body only in the model's layout, and only
    /// while the model allows writes.
    public static func allows(_ packet: Packet, profile: DeviceProfile) -> Bool {
        if packet.command == .requestState && packet.body.isEmpty { return true }
        if packet.command == .setWearingDetection { return allowsWearing(packet, profile: profile) }
        guard profileAllowsWrites(profile), packet.command == .setSoundModes,
              let modes = SoundModes(body: packet.body, layout: profile.soundModes), modes.isWritable,
              profile.listeningModes.contains(modes.mode)
        else { return false }
        return profile.support == .verified ? allows(packet) : true
    }

    /// Whether the apps may send `target` to this model while it reports
    /// `current`. Only the mode and the level of a body the earbuds sent may
    /// change; verified models also follow the field-tested switches above.
    public static func allowsChange(from current: SoundModes, to target: SoundModes, profile: DeviceProfile) -> Bool {
        guard profileAllowsWrites(profile), target.isWritable, target != current,
              profile.listeningModes.contains(target.mode), current.differsOnlyInModeOrLevel(target)
        else { return false }
        if profile.support == .verified { return allowsChange(from: current, to: target) }
        // The earbuds only apply a level in noise cancelling mode.
        if target.noiseCancelingLevel != current.noiseCancelingLevel { return current.mode == .noiseCanceling && target.mode == current.mode }
        return true
    }

    /// Whether the mode controls may be offered for this model.
    public static func canSetMode(_ modes: SoundModes?, profile: DeviceProfile) -> Bool {
        guard let modes, profileAllowsWrites(profile), modes.isWritable, profile.listeningModes.count > 1 else { return false }
        return profile.support == .verified ? modeWritesEnabled : true
    }

    /// Whether the level control may be offered for this model.
    public static func canSetLevel(_ modes: SoundModes?, profile: DeviceProfile) -> Bool {
        guard let modes, profileAllowsWrites(profile), modes.levelRange != nil, modes.mode == .noiseCanceling else { return false }
        return profile.support == .verified ? levelWritesEnabled : true
    }
}

// Wearing detection ("Pause when removed"). See docs/research/probe-plan.md, step 2c.
extension WritePolicy {
    /// Not field-tested yet: the apps keep the toggle disabled until it is.
    public static let wearingWritesEnabledByDefault = false

    public static var wearingWritesEnabled: Bool { wearingWritesEnabledByDefault || fieldTestOverride }

    /// The set packet: 01 81 with one byte, 01 on and 00 off unless the
    /// field test shows the D1206 wants another value.
    public static func wearingDetectionPacket(enabled: Bool) -> Packet {
        wearingDetectionPacket(byte: enabled ? 0x01 : 0x00)
    }

    /// The probe's raw form, to restore the exact byte entry 58 read before.
    public static func wearingDetectionPacket(byte: UInt8) -> Packet {
        Packet(direction: .outbound, command: .setWearingDetection, body: [byte])
    }

    /// Whether the transport may send this wearing-detection packet: one
    /// byte of 0-2, to a verified model, while the write is enabled.
    public static func allowsWearing(_ packet: Packet, profile: DeviceProfile) -> Bool {
        guard packet.command == .setWearingDetection, packet.body.count == 1, packet.body[0] <= 2 else { return false }
        return profile.support == .verified && wearingWritesEnabled
    }

    /// The capability the UI binds a "Pause when removed" toggle to: the
    /// model is verified, the earbuds reported the setting, and the write
    /// passed its field test (or the field-test override is on).
    public static func canSetWearingDetection(_ state: BudsState?, profile: DeviceProfile) -> Bool {
        profile.support == .verified && wearingWritesEnabled && state?.wearingDetection != nil
    }
}
