// SPDX-License-Identifier: GPL-3.0-or-later
// Decoded state of a Liberty Buds 2. Field meanings are documented, with how
// sure we are of each, in docs/protocol/soundcore-d1206.md and pinned by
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
    public var wearingDetection: Bool?
    /// False while an earbud is out of the ear (entry 47, push 01 bc).
    public var inEar: Bool?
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
        static let inEar: UInt8 = 47
        static let wearingDetection: UInt8 = 58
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
            case Field.inEar: inEar = v.first.map { $0 != 0 }
            case Field.wearingDetection:
                if let flag = v.first { wearingDetection = flag != 0 }
            default: break
            }
        }
        if let mode = listeningMode, let level = noiseCancelingLevel {
            soundModes = SoundModes.template(mode: mode, noiseCancelingLevel: level, transparencyMode: transparencyMode)
        }
    }

    /// Applies a packet the earbuds sent. Returns the new state, or nil when
    /// the packet does not change what is shown.
    public func applying(_ packet: Packet) -> BudsState? {
        switch packet.command {
        case .requestState:
            guard var next = BudsState(stateBody: packet.body) else { return nil }
            // Keep the bytes of the last push that are not in the state entries.
            if let pushed = soundModes, let mode = next.listeningMode, let level = next.noiseCancelingLevel {
                next.soundModes = pushed.with(mode: mode).with(noiseCancelingLevel: level)
            }
            return next
        case .soundModesUpdate:
            guard let modes = SoundModes(body: packet.body) else { return nil }
            var next = self
            next.soundModes = modes
            next.listeningMode = modes.mode
            if let level = modes.noiseCancelingLevel { next.noiseCancelingLevel = level }
            return next
        case .batteryUpdate:
            // [left, right, case], each 0-10 like the state entries; ff while
            // a bud sits in the case.
            guard packet.body.count == 3 else { return nil }
            func level(_ byte: UInt8, _ old: Battery?) -> Battery? {
                byte <= 10 ? Battery(percent: Int(byte) * 10, isCharging: old?.isCharging ?? false) : nil
            }
            var next = self
            next.left = level(packet.body[0], left)
            next.right = level(packet.body[1], right)
            next.caseBattery = level(packet.body[2], caseBattery)
            return next
        case .wearUpdate:
            // [01, in ear]. Byte 0 was 01 for the right bud; its meaning is unknown.
            guard packet.body.count == 2 else { return nil }
            var next = self
            next.inEar = packet.body[1] != 0
            return next
        default:
            return nil
        }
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
