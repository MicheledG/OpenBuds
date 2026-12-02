// SPDX-License-Identifier: GPL-3.0-or-later
// Decoded state of a Liberty Buds 2. Field meanings marked "hypothesis" in
// docs/protocol/soundcore-d1206.md are pinned by protocol/test-vectors and
// will move as the probe confirms or corrects them.

public struct Battery: Equatable, Sendable {
    public var percent: Int
    public var isCharging: Bool
}

public enum ListeningMode: String, CaseIterable, Sendable {
    case noiseCanceling
    case transparency
    case normal
}

public struct BudsState: Equatable, Sendable {
    public var left: Battery?
    public var right: Battery?
    public var caseBattery: Battery?
    public var leftFirmware: String?
    public var rightFirmware: String?
    public var noiseCancelingLevel: Int?
    public var wearingDetection: Bool?
    /// Not decoded yet: the probe has to show which entry carries it.
    public var listeningMode: ListeningMode?
    /// Every entry, for the probe and for debugging.
    public var entries: [TLVEntry]

    public enum Field {
        static let leftBattery: UInt8 = 3
        static let rightBattery: UInt8 = 4
        static let leftFirmware: UInt8 = 5
        static let rightFirmware: UInt8 = 6
        static let serialNumber: UInt8 = 7
        static let caseBattery: UInt8 = 8
        static let noiseCancelingLevel: UInt8 = 37
        static let wearingDetection: UInt8 = 58
    }

    /// Decodes a state packet body (command 01 01). Nil if it is not a TLV list.
    public init?(stateBody body: [UInt8]) {
        guard let entries = TLV.parse(body) else { return nil }
        self.entries = entries
        for entry in entries {
            let v = entry.value
            switch entry.type {
            case Field.leftBattery: left = BudsState.battery(v)
            case Field.rightBattery: right = BudsState.battery(v)
            case Field.caseBattery: caseBattery = BudsState.battery(v)
            case Field.leftFirmware: leftFirmware = BudsState.ascii(v)
            case Field.rightFirmware: rightFirmware = BudsState.ascii(v)
            case Field.noiseCancelingLevel:
                if let level = v.first, (1...5).contains(level) { noiseCancelingLevel = Int(level) }
            case Field.wearingDetection:
                if let flag = v.first { wearingDetection = flag != 0 }
            default: break
            }
        }
    }

    /// Hypothesis: [charging flag, level 0-10].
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
