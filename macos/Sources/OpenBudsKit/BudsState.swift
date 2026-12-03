// SPDX-License-Identifier: GPL-3.0-or-later
// Decoded state of soundcore earbuds. The Liberty Buds 2 fields are
// documented, with how sure we are of each, in docs/protocol/soundcore-d1206.md;
// other models in docs/protocol/soundcore-models.md. Both are pinned by
// protocol/test-vectors.

public struct Battery: Equatable, Sendable {
    public var percent: Int
    public var isCharging: Bool

    public init(percent: Int, isCharging: Bool) {
        self.percent = percent
        self.isCharging = isCharging
    }
}

/// Byte 0 of the sound modes (state entry 36, push 06 01). Confirmed on a
/// real device: a long press cycles 0 → 1 → 2 → 0.
public enum ListeningMode: UInt8, CaseIterable, Sendable {
    case noiseCanceling = 0
    case transparency = 1
    case normal = 2
}

public struct BudsState: Equatable, Sendable {
    public var left: Battery?
    public var right: Battery?
    public var caseBattery: Battery?
    public var leftFirmware: String?
    public var rightFirmware: String?
    public var listeningMode: ListeningMode?
    public var noiseCancelingLevel: Int?
    /// "Pause when removed" as the earbuds report it: state entry 27 (0x1b)
    /// byte 1 on the Liberty Buds 2, 01 on and 00 off (readback field test
    /// 2026-12-03), or the answer to 41 08 08 when the state lacks entry 27.
    /// Nil when not reported, and always nil for models other than the
    /// Liberty Buds 2.
    public var wearingDetection: Bool?
    /// What a set command starts from: the last 06 01 push, or a body
    /// rebuilt from the state entries when no push has arrived yet.
    public var soundModes: SoundModes?
    /// Every entry of the last full state, for the probe and for debugging.
    public var entries: [TLVEntry]

    public enum Field {
        static let leftBattery: UInt8 = 3
        static let rightBattery: UInt8 = 4
        static let leftFirmware: UInt8 = 5
        static let rightFirmware: UInt8 = 6
        static let serialNumber: UInt8 = 7
        static let caseBattery: UInt8 = 8
        static let soundMode: UInt8 = 36
        static let noiseCancelingLevel: UInt8 = 37
        static let transparencyMode: UInt8 = 38
        /// Byte 1 is wearing detection; the other bytes are not decoded.
        static let wearingDetection: UInt8 = 27
    }

    /// Nothing known yet: the state before the first packet.
    public init() {
        entries = []
    }

    /// Decodes a state packet body (command 01 01). Nil if it is not a TLV list.
    public init?(stateBody body: [UInt8]) {
        guard let entries = TLV.parse(body) else { return nil }
        self.entries = entries
        var transparencyMode: UInt8 = 0
        for entry in entries {
            let v = entry.value
            switch entry.type {
            case Field.leftBattery: left = BudsState.battery(v)
            case Field.rightBattery: right = BudsState.battery(v)
            case Field.caseBattery: caseBattery = BudsState.battery(v)
            case Field.leftFirmware: leftFirmware = BudsState.ascii(v)
            case Field.rightFirmware: rightFirmware = BudsState.ascii(v)
            case Field.soundMode: listeningMode = v.first.flatMap(ListeningMode.init(rawValue:))
            case Field.noiseCancelingLevel:
                if let level = v.first, (1...5).contains(level) { noiseCancelingLevel = Int(level) }
            case Field.transparencyMode: transparencyMode = v.first ?? 0
            case Field.wearingDetection where v.count >= 2:
                wearingDetection = BudsState.flag(v[1])
            default: break
            }
        }
        if let mode = listeningMode, let level = noiseCancelingLevel {
            soundModes = SoundModes.template(mode: mode, noiseCancelingLevel: level, transparencyMode: transparencyMode)
        }
    }

    /// Decodes a state packet body (command 01 01) with a model's profile.
    /// Fixed-layout models give only the battery; the listening mode comes
    /// from the 06 01 push. Nil when the body does not match the layout.
    public init?(stateBody body: [UInt8], profile: DeviceProfile) {
        switch profile.stateLayout {
        case .tlv:
            guard let state = BudsState(stateBody: body) else { return nil }
            self = state
        case .tlvIfPlausible:
            guard let state = BudsState(stateBody: body), state.left != nil || state.right != nil,
                  state.entries.contains(where: { $0.type == Field.leftBattery && $0.value.count == 2 }),
                  state.entries.contains(where: { $0.type == Field.rightBattery && $0.value.count == 2 })
            else { return nil }
            self = state
            // The sound modes layout of an unknown model is not known: no template to write from.
            soundModes = nil
            // Nor what its entry 27 means.
            wearingDetection = nil
        case .fixed(let chargingFlags):
            // [tws status (2), left level, right level, left charging, right charging].
            guard body.count >= (chargingFlags ? 6 : 4) else { return nil }
            entries = []
            func battery(_ level: UInt8, _ charging: UInt8?) -> Battery? {
                profile.battery.percent(level).map { Battery(percent: $0, isCharging: (charging ?? 0) != 0) }
            }
            left = battery(body[2], chargingFlags ? body[4] : nil)
            right = battery(body[3], chargingFlags ? body[5] : nil)
        }
    }

    /// Applies a packet the earbuds sent. Returns the new state, or nil when
    /// the packet does not change what is shown.
    public func applying(_ packet: Packet) -> BudsState? {
        applying(packet, profile: .libertyBuds2)
    }

    /// Applies a packet the earbuds sent, decoded with the model's profile.
    public func applying(_ packet: Packet, profile: DeviceProfile) -> BudsState? {
        switch packet.command {
        case .requestState:
            guard var next = BudsState(stateBody: packet.body, profile: profile) else { return nil }
            if case .fixed = profile.stateLayout {
                // The fixed layouts are read for the battery only: keep what the pushes said.
                next.listeningMode = listeningMode
                next.noiseCancelingLevel = noiseCancelingLevel
                next.soundModes = soundModes
            } else if let pushed = soundModes, let mode = next.listeningMode, let level = next.noiseCancelingLevel {
                // Keep the bytes of the last push that are not in the state entries.
                next.soundModes = pushed.with(mode: mode).with(noiseCancelingLevel: level)
            }
            if profile.support != .verified {
                next.wearingDetection = nil
            } else if next.wearingDetection == nil {
                // No entry 27: keep what the 41 08 08 answer said.
                next.wearingDetection = wearingDetection
            }
            return next
        case .wearingDetectionQuery:
            // [08, flag]: the answer to 41 08 08.
            guard profile.support == .verified, packet.body.count == 2, packet.body[0] == 0x08,
                  let flag = BudsState.flag(packet.body[1]) else { return nil }
            var next = self
            next.wearingDetection = flag
            return next
        case .soundModesUpdate:
            guard profile.hasListeningModes, let modes = SoundModes(body: packet.body, layout: profile.soundModes) else { return nil }
            var next = self
            next.soundModes = modes
            next.listeningMode = modes.mode
            if let level = modes.noiseCancelingLevel { next.noiseCancelingLevel = level }
            return next
        case .batteryUpdate:
            // [left, right] and, on the D1206, [case]; ff while a bud sits
            // in the case. The unknown profile's scale is a guess: ignored.
            guard profile.support != .unknown else { return nil }
            let body = packet.body
            guard profile.batteryPushHasCase ? body.count == 3 : body.count >= 2 else { return nil }
            func level(_ byte: UInt8, _ old: Battery?) -> Battery? {
                profile.battery.percent(byte).map { Battery(percent: $0, isCharging: old?.isCharging ?? false) }
            }
            var next = self
            next.left = level(body[0], left)
            next.right = level(body[1], right)
            if profile.batteryPushHasCase { next.caseBattery = level(body[2], caseBattery) }
            return next
        default:
            return nil
        }
    }

    /// 01 → true, 00 → false, anything else unknown.
    static func flag(_ byte: UInt8) -> Bool? {
        switch byte {
        case 0: return false
        case 1: return true
        default: return nil
        }
    }

    /// The four digits a serial number starts with, which are the model
    /// number on every capture seen ("1206…" on the D1206). Only these
    /// digits leave this function, never the serial number. Reads TLV entry
    /// 7, or the 16 bytes at offset 16 of the common fixed layouts.
    public static func modelDigits(stateBody body: [UInt8]) -> String? {
        var serial: [UInt8]?
        if let entries = TLV.parse(body), let entry = entries.first(where: { $0.type == Field.serialNumber }) {
            serial = entry.value
        } else if body.count >= 32 {
            serial = Array(body[16..<32])
        }
        guard let s = serial, s.count >= 4,
              s.allSatisfy({ (0x30...0x39).contains($0) || (0x41...0x46).contains($0) || (0x61...0x66).contains($0) }) else { return nil }
        let digits = s.prefix(4)
        guard digits.allSatisfy({ (0x30...0x39).contains($0) }) else { return nil }
        return String(decoding: digits, as: UTF8.self)
    }

    /// Pushes whose layout is not decoded; the app reads the full state when one arrives.
    public static let refreshTriggers: Set<Command> = [.twsUpdate, .chargingUpdate]

    /// [charging flag (hypothesis), level 0-10 (confirmed: 08 = 80 %)].
    static func battery(_ v: [UInt8]) -> Battery? {
        guard v.count == 2, v[1] <= 10 else { return nil }
        return Battery(percent: Int(v[1]) * 10, isCharging: v[0] != 0)
    }

    static func ascii(_ v: [UInt8]) -> String? {
        guard v.allSatisfy({ $0 >= 0x20 && $0 < 0x7F }) else { return nil }
        return String(decoding: v, as: UTF8.self)
    }

    /// Entry types that identify the unit; masked in any output.
    public static let identifyingTypes: Set<UInt8> = [Field.serialNumber]
}
