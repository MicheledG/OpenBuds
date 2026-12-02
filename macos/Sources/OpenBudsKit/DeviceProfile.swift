// SPDX-License-Identifier: GPL-3.0-or-later
// Device profiles for soundcore earbuds: what each model sends and which
// controls it offers. Only the Liberty Buds 2 (D1206) is verified on
// hardware; every other profile comes from public reverse engineering,
// mainly OpenSCQ30 (https://github.com/Oppzippy/OpenSCQ30, GPL-3.0-or-later,
// Copyright Oppzippy and contributors). See
// adr/0007-device-profiles-for-soundcore-models.md and
// docs/protocol/soundcore-models.md.

/// How sure the project is that a profile matches the earbuds.
public enum SupportStatus: String, Sendable {
    /// Tested on real hardware by the project.
    case verified
    /// From public sources, never tested here. Read-only unless the user
    /// enables untested controls for the model.
    case unverified
    /// A soundcore device that matches no profile. Never written to.
    case unknown
}

/// Where the state packet (01 01) keeps the fields OpenBuds reads.
public enum StateLayout: Equatable, Sendable {
    /// Type-length-value list (D1206).
    case tlv
    /// Fixed per-model layout. Only the dual battery block at body offset 2
    /// is read: [left, right] and, with `chargingFlags`, [left charging,
    /// right charging].
    case fixed(chargingFlags: Bool)
    /// Unknown model: accepted only when it parses as a TLV list with both
    /// earbud battery entries.
    case tlvIfPlausible
}

/// Raw battery level to percent: (raw + offset) * 100 / max.
public struct BatteryScale: Equatable, Sendable {
    public let max: Int
    public let offset: Int

    public init(max: Int, offset: Int = 0) {
        self.max = max
        self.offset = offset
    }

    /// Nil for a value out of range (ff while a bud sits in the case).
    public func percent(_ raw: UInt8) -> Int? {
        let level = Int(raw) + offset
        guard max > 0, Int(raw) <= max - offset, level >= 0 else { return nil }
        return level * 100 / max
    }

    public static let zeroToFive = BatteryScale(max: 5)
    public static let zeroToTen = BatteryScale(max: 10)
    /// Raw 0-9 meaning 10-100 %.
    public static let oneToTen = BatteryScale(max: 10, offset: 1)
}

/// The sound modes body the earbuds push with 06 01 and take with 06 81.
public enum SoundModesLayout: Equatable, Sendable {
    /// [mode, manual level << 4 | adaptive level, transparency, noise
    /// cancelling mode, wind noise, model-specific…]. `levels` nil when the
    /// level range is not known. `modeAtByte2`: the model repeats the mode
    /// in byte 2.
    case nibble(length: Int, levels: ClosedRange<Int>?, modeAtByte2: Bool)
    /// [mode, noise cancelling mode, transparency mode, custom level].
    case classic
    /// Only byte 0 (the mode) is understood; never written.
    case modeOnly
    /// The model has no listening modes.
    case none

    public var length: Int? {
        switch self {
        case .nibble(let length, _, _): return length
        case .classic: return 4
        case .modeOnly, .none: return nil
        }
    }

    public static let d1206 = SoundModesLayout.nibble(length: 8, levels: 1...5, modeAtByte2: false)
}

public struct DeviceProfile: Equatable, Sendable, Identifiable {
    /// Model number as printed by the vendor, e.g. "D1206".
    public let modelCode: String
    /// Product names, the first one shown in the apps.
    public let names: [String]
    public let support: SupportStatus
    public let stateLayout: StateLayout
    public let battery: BatteryScale
    /// The 01 03 push carries the case level as a third byte.
    public let batteryPushHasCase: Bool
    public let soundModes: SoundModesLayout
    /// The listening modes the model offers.
    public let listeningModes: [ListeningMode]

    public var id: String { modelCode }
    public var displayName: String { names.first ?? modelCode }
    public var hasListeningModes: Bool { !listeningModes.isEmpty && soundModes != .none }

    public init(
        modelCode: String, names: [String], support: SupportStatus, stateLayout: StateLayout,
        battery: BatteryScale, batteryPushHasCase: Bool = false, soundModes: SoundModesLayout,
        listeningModes: [ListeningMode] = ListeningMode.allCases
    ) {
        self.modelCode = modelCode
        self.names = names
        self.support = support
        self.stateLayout = stateLayout
        self.battery = battery
        self.batteryPushHasCase = batteryPushHasCase
        self.soundModes = soundModes
        self.listeningModes = soundModes == .none ? [] : listeningModes
    }

    /// The profile verified on hardware.
    public static let libertyBuds2 = DeviceProfile(
        modelCode: "D1206", names: ["Liberty Buds 2"], support: .verified, stateLayout: .tlv,
        battery: .zeroToTen, batteryPushHasCase: true, soundModes: .d1206
    )

    /// A soundcore device that matches no profile. `modelCode` is what the
    /// control service UUID says, when it says anything.
    public static func unknown(modelCode: String? = nil) -> DeviceProfile {
        DeviceProfile(
            modelCode: modelCode ?? "unknown", names: ["soundcore earbuds"], support: .unknown,
            stateLayout: .tlvIfPlausible, battery: .zeroToTen, soundModes: .modeOnly
        )
    }
}

public enum DeviceCatalog {
    private static func unverified(
        _ code: String, _ names: [String], _ soundModes: SoundModesLayout,
        layout: StateLayout = .fixed(chargingFlags: true), battery: BatteryScale = .zeroToFive,
        modes: [ListeningMode] = ListeningMode.allCases
    ) -> DeviceProfile {
        DeviceProfile(
            modelCode: code, names: names, support: .unverified, stateLayout: layout,
            battery: battery, soundModes: soundModes, listeningModes: modes
        )
    }

    private static func nibble(_ length: Int, _ levels: ClosedRange<Int>?, modeAtByte2: Bool = false) -> SoundModesLayout {
        .nibble(length: length, levels: levels, modeAtByte2: modeAtByte2)
    }

    /// Every earbud model OpenBuds knows. Headphones and speakers are left out.
    public static let all: [DeviceProfile] = [
        DeviceProfile.libertyBuds2,
        unverified("A3909", ["Liberty 2 Pro"], .none),
        unverified("A3926", ["Life Dot 2S"], .classic),
        unverified("A3930", ["Liberty 2 Pro+"], .classic, modes: [.transparency, .normal]),
        unverified("A3931", ["Life Dot 2 NC"], .classic),
        unverified("A3933", ["Life Note 3"], .classic),
        unverified("A3935", ["Life A2 NC"], .classic),
        unverified("A3936", ["Space A40"], nibble(6, 1...3)),
        unverified("A3939", ["Life P3"], .classic),
        unverified("A3944", ["Life P2 Mini"], .none),
        unverified("A3945", ["Life Note 3S"], .none),
        unverified("A3947", ["Liberty 4 NC"], nibble(7, 1...5)),
        unverified("A3948", ["A20i"], .none),
        unverified("A3949", ["P20i", "P25i", "R50i"], .none),
        unverified("A3951", ["Liberty Air 2 Pro"], .classic),
        unverified("A3952", ["Liberty 3 Pro"], nibble(6, 1...3)),
        unverified("A3953", ["Liberty 4"], nibble(6, nil)),
        unverified("A3954", ["Liberty 4 Pro"], .modeOnly, battery: BatteryScale(max: 100)),
        unverified("A3955", ["P40i"], nibble(7, 1...5)),
        unverified("A3957", ["Liberty 5"], nibble(7, 1...5), battery: .oneToTen),
        unverified("A3959", ["P30i", "R50i NC"], nibble(7, 1...5, modeAtByte2: true), battery: .zeroToTen),
        unverified("A3968", ["Sport X20"], nibble(6, 1...3)),
        unverified("A3388", ["AeroClip"], .none, layout: .fixed(chargingFlags: false), battery: .oneToTen),
        unverified("D1101", ["C50i"], .none, layout: .fixed(chargingFlags: false), battery: .oneToTen),
        unverified("D1202", ["P31i", "R60i NC"], nibble(8, 1...5), battery: .oneToTen),
    ]

    public static func profile(modelCode: String) -> DeviceProfile? {
        all.first { $0.modelCode.caseInsensitiveCompare(modelCode) == .orderedSame }
    }

    /// The model code in the last 20 bits of the vendor control service UUID
    /// (`0cf12d31-fac3-4553-bd80-d6832e7d1206` → "D1206"). Nil for any other UUID.
    public static func modelCode(serviceUUID uuid: String) -> String? {
        let hex = uuid.lowercased().filter { $0 != "-" }
        guard hex.count == 32, hex.hasPrefix(vendorUUIDPrefix) else { return nil }
        return String(hex.suffix(5)).uppercased()
    }

    /// The first 27 hex digits of the vendor control service UUID.
    public static let vendorUUIDPrefix = "0cf12d31fac34553bd80d6832e7"

    /// The profile whose product name the Bluetooth name contains; the
    /// longest matching name wins ("Liberty 4 NC" over "Liberty 4").
    public static func profile(bluetoothName name: String) -> DeviceProfile? {
        let words = normalized(name)
        var best: (profile: DeviceProfile, length: Int)?
        for profile in all {
            for candidate in profile.names {
                let n = normalized(candidate)
                guard n.count > (best?.length ?? 0), containsWords(words, n) else { continue }
                best = (profile, n.count)
            }
        }
        return best?.profile
    }

    /// The profile whose model number the serial number starts with, when
    /// exactly one does ("1206…" → D1206).
    public static func profile(serialNumber serial: String) -> DeviceProfile? {
        let digits = String(serial.prefix(4))
        guard digits.count == 4, digits.allSatisfy(\.isNumber) else { return nil }
        let matches = all.filter { $0.modelCode.hasSuffix(digits) }
        return matches.count == 1 ? matches[0] : nil
    }

    /// Detection order: control service UUID, Bluetooth name, serial number.
    /// Falls back to the unknown profile, which never writes.
    public static func detect(serviceUUID: String? = nil, bluetoothName: String? = nil, serialNumber: String? = nil) -> DeviceProfile {
        let uuidCode = serviceUUID.flatMap(modelCode(serviceUUID:))
        if let code = uuidCode, let profile = profile(modelCode: code) { return profile }
        if let name = bluetoothName, let profile = profile(bluetoothName: name) { return profile }
        if let serial = serialNumber, let profile = profile(serialNumber: serial) { return profile }
        return .unknown(modelCode: uuidCode)
    }

    /// Whether a Bluetooth name looks like soundcore earbuds worth trying.
    public static func looksLikeSoundcore(bluetoothName name: String) -> Bool {
        let lower = name.lowercased()
        return lower.contains("soundcore") || profile(bluetoothName: name) != nil
    }

    static func normalized(_ s: String) -> [Substring] {
        s.lowercased().split { !$0.isLetter && !$0.isNumber && $0 != "+" }
    }

    static func containsWords(_ haystack: [Substring], _ needle: [Substring]) -> Bool {
        guard !needle.isEmpty, haystack.count >= needle.count else { return false }
        for start in 0...(haystack.count - needle.count) where Array(haystack[start..<(start + needle.count)]) == needle {
            return true
        }
        return false
    }
}
