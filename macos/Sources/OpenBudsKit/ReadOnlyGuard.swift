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
        if packet == wearingDetectionQueryPacket { return profile.support == .verified }
        if allowsProbeQuery(packet, profile: profile) { return true }
        if allowsFieldTrial(packet, profile: profile) { return true }
        if allowsSettingsWrite(packet, profile: profile) || allowsMultipointRead(packet, profile: profile) { return true }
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
    /// Field test of 2026-12-02 on the Liberty Buds 2: 01 81 00 stopped the
    /// pause on removal, 01 81 01 restored it, both acknowledged.
    public static let wearingWritesEnabledByDefault = true

    public static var wearingWritesEnabled: Bool { wearingWritesEnabledByDefault || fieldTestOverride }

    /// The set packet: 01 81 with one byte, 01 on and 00 off (confirmed on the D1206).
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

    /// The read request for the setting, for when the state lacks entry 27.
    public static let wearingDetectionQueryPacket = Packet(direction: .outbound, command: .wearingDetectionQuery, body: [0x08])

    /// The capability the UI binds a "Pause when removed" toggle to: a
    /// verified model, the earbuds reported the setting
    /// (`state.wearingDetection`), and the write is enabled.
    public static func canSetWearingDetection(_ state: BudsState?, profile: DeviceProfile) -> Bool {
        profile.support == .verified && wearingWritesEnabled && state?.wearingDetection != nil
    }
}

// Read-only requests the probe's `query` sends while looking for a
// wearing-detection readback on the D1206 (docs/research/probe-plan.md, step 2d).
// From OpenSCQ30 pull request 414 (Liberty 5 Pro, D1203: 41 08 08 reads its
// wear detection) and Gadgetbridge (05 01). None has the write bit set.
public struct ProbeQuery: Equatable, Sendable {
    public let packet: Packet
    public let label: String

    public init(packet: Packet, label: String) {
        self.packet = packet
        self.label = label
    }
}

extension WritePolicy {
    /// Set only by the probe's `query`. The apps never send these.
    nonisolated(unsafe) public static var probeQueriesEnabled = false

    public static let probeQueries: [ProbeQuery] = [
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x08), body: [0x08]), label: "41 08 08: wearing detection (confirmed on the D1206)"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x08), body: [0x00]), label: "41 08 00: touch controls on the D1203"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x08), body: [0x03]), label: "41 08 03: multipoint on the D1203"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x08), body: [0x1D]), label: "41 08 1d: sound field on the D1203"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x07), body: [0x03]), label: "41 07 03: wearing tone on the D1203"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x07), body: [0x00]), label: "41 07 00: tap tone on the D1203"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x05, 0x01)), label: "05 01: extended info (Gadgetbridge; not decoded)"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x01, 0x7F)), label: "01 7f: LDAC on other models"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x01, 0x10)), label: "01 10: voice prompt on other models"),
        // Vendor-app parity, probe-plan step 4a. Answers to 0b 01 / 0b 02 are
        // printed masked (Multipoint.describe).
        ProbeQuery(packet: Packet(direction: .outbound, command: Multipoint.listCommand), label: "0b 01: remembered devices (masked)"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Multipoint.activeSourceCommand), label: "0b 02: active device (masked)"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x08), body: [0x01]), label: "41 08 01: game mode"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x08), body: [0x02]), label: "41 08 02: LDAC"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x07), body: [0x01]), label: "41 07 01: low battery tone"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x07), body: [0x02]), label: "41 07 02: power on/off tone"),
        ProbeQuery(packet: Packet(direction: .outbound, command: Command(0x41, 0x07), body: [0x06]), label: "41 07 06: ambient sound tone"),
    ]

    /// The multipoint reads alone, for the probe's `devices`.
    public static var multipointQueries: [ProbeQuery] {
        probeQueries.filter { $0.packet.command.group == 0x0B }
    }

    /// The transport check for `query`: only the listed packets, only on a
    /// verified model, only while the probe enables them.
    public static func allowsProbeQuery(_ packet: Packet, profile: DeviceProfile) -> Bool {
        probeQueriesEnabled && profile.support == .verified && !packet.command.isWrite
            && probeQueries.contains { $0.packet == packet }
    }
}
