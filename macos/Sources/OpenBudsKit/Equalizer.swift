// SPDX-License-Identifier: GPL-3.0-or-later
// Equalizer presets of the Liberty Buds 2: the `03 8a` parametric write. The
// layout (position u16 LE, HearID switch, state and time u32 LE, filter count,
// then per filter its type byte and gain dB, frequency Hz and Q as
// little-endian floats) and the preset table are from PairFree
// (https://github.com/Omega-Destroyer/PairFree, GPL-3.0, Copyright
// Omega-Destroyer and contributors): SoundcoreNormalizedEq.kt and
// data/soundcore/eq_filters.json table "d1206", which it read from the vendor
// app's own tables. Not yet tried on our earbuds: the write stays behind the
// field-test switch until probe plan step 5 passes.
// See adr/0013-equalizer-presets-touch-sensitivity-and-in-ear-sound.md.

public struct EqualizerPreset: Equatable, Sendable, Identifiable {
    public struct Filter: Equatable, Sendable {
        public let type: UInt8
        public let gainDb: Float
        public let hz: Float
        public let q: Float

        public init(_ type: UInt8, _ gainDb: Float, _ hz: Float, _ q: Float) {
            self.type = type
            self.gainDb = gainDb
            self.hz = hz
            self.q = q
        }
    }

    /// The position the earbuds report in state entry 11 and take in the write.
    public let id: UInt16
    public let title: String
    public let filters: [Filter]
}

public enum Equalizer {
    public static let command = Command(0x03, 0x8A)

    /// Entry 11's value for a custom curve; OpenBuds does not write one.
    public static let customPosition: UInt16 = 0xFEFE

    /// The vendor app's list for the D1206, in its order.
    public static let presets: [EqualizerPreset] = [
        EqualizerPreset(id: 0, title: "Soundcore Signature", filters: [.init(2, 1.5, 7500, 0.7), .init(1, 3.0, 30, 0.3), .init(1, 1.0, 50, 1.0)]),
        EqualizerPreset(id: 1, title: "Clear Vocals", filters: [.init(0, -0.9, 374, 0.7), .init(1, 2.4, 607, 0.3), .init(2, 3.0, 7024, 0.7), .init(1, 5.0, 3200, 0.7)]),
        EqualizerPreset(id: 2, title: "Powerful Bass", filters: [.init(1, 6.0, 80, 0.5), .init(1, 2.0, 200, 2.5), .init(1, -1.5, 522, 1.3), .init(1, 1.5, 3900, 0.5)]),
        EqualizerPreset(id: 3, title: "Soothing Calm", filters: [.init(1, 3.0, 75, 0.7), .init(1, 4.0, 197, 2.5), .init(1, -5.0, 3040, 1.3), .init(2, 1.0, 5600, 0.7)]),
        EqualizerPreset(id: 4, title: "Balanced", filters: [.init(2, 1.0, 7800, 1.5), .init(1, 2.0, 60, 0.5), .init(1, 3.5, 372, 1.0), .init(1, 3.0, 4497, 1.5)]),
    ]

    public static func preset(id: UInt16) -> EqualizerPreset? { presets.first { $0.id == id } }

    /// The HearID part of the write, from state entry 51 (switch, state, time
    /// u32 LE): the vendor app sends the switch off and echoes state and time.
    public struct HearID: Equatable, Sendable {
        public var state: UInt8
        public var time: UInt32

        public init(state: UInt8 = 0, time: UInt32 = 0) {
            self.state = state
            self.time = time
        }

        public init(entry51 v: [UInt8]?) {
            guard let v, v.count >= 6 else { self.init(); return }
            self.init(state: v[1], time: UInt32(v[2]) | UInt32(v[3]) << 8 | UInt32(v[4]) << 16 | UInt32(v[5]) << 24)
        }
    }

    public static func body(_ preset: EqualizerPreset, hearID: HearID) -> [UInt8] {
        var out: [UInt8] = [UInt8(preset.id & 0xFF), UInt8(preset.id >> 8), 0, hearID.state]
        for i in 0..<4 { out.append(UInt8((hearID.time >> (8 * UInt32(i))) & 0xFF)) }
        out.append(UInt8(preset.filters.count))
        for f in preset.filters {
            out.append(f.type)
            for v in [f.gainDb, f.hz, f.q] {
                let bits = v.bitPattern
                for i in 0..<4 { out.append(UInt8((bits >> (8 * UInt32(i))) & 0xFF)) }
            }
        }
        return out
    }

    /// The preset position entry 11 reports.
    public static func position(entry11 v: [UInt8]?) -> UInt16? {
        guard let v, v.count >= 2 else { return nil }
        return UInt16(v[0]) | UInt16(v[1]) << 8
    }
}

extension WritePolicy {
    /// Not yet tried on the earbuds: off until the field test (probe plan
    /// step 5) shows a preset applied and read back.
    public static let equalizerWritesEnabledByDefault = false

    public static var equalizerWritesEnabled: Bool { equalizerWritesEnabledByDefault || fieldTestOverride }
}
