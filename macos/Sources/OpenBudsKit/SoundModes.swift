// SPDX-License-Identifier: GPL-3.0-or-later
// The sound modes body soundcore earbuds push with 06 01 whenever the
// listening mode changes and take back with 06 81. The layouts follow
// OpenSCQ30's sound modes structures (GPL-3.0-or-later, Copyright Oppzippy
// and contributors); the D1206 layout is confirmed on hardware. See
// docs/protocol/soundcore-d1206.md and docs/protocol/soundcore-models.md.

public struct SoundModes: Equatable, Sendable {
    /// The D1206 body length.
    public static let length = 8

    public let bytes: [UInt8]
    public let layout: SoundModesLayout

    /// A D1206 body: 8 bytes whose first byte is a known listening mode.
    public init?(body: [UInt8]) {
        self.init(body: body, layout: .d1206)
    }

    /// Accepts a body of the layout's length (any length for `.modeOnly`)
    /// whose first byte is a known listening mode.
    public init?(body: [UInt8], layout: SoundModesLayout) {
        guard layout != .none, let first = body.first, ListeningMode(rawValue: first) != nil else { return nil }
        if let length = layout.length, body.count != length { return nil }
        bytes = body
        self.layout = layout
    }

    /// Byte 0.
    public var mode: ListeningMode { ListeningMode(rawValue: bytes[0])! }

    /// The manual noise-cancelling level, nil when the layout has none or
    /// the value is out of range. Nibble layouts: high nibble of byte 1.
    public var noiseCancelingLevel: Int? {
        guard case .nibble(_, let levels?, _) = layout else { return nil }
        let level = Int(bytes[1] >> 4)
        return levels.contains(level) ? level : nil
    }

    /// The levels this layout can set, nil when it cannot set a level.
    public var levelRange: ClosedRange<Int>? {
        if case .nibble(_, let levels, _) = layout { return levels }
        return nil
    }

    /// A body a set command may carry: a writable layout and, where the
    /// layout has levels, a level in range.
    public var isWritable: Bool {
        switch layout {
        case .nibble(_, let levels, _): return levels == nil || noiseCancelingLevel != nil
        case .classic: return true
        case .modeOnly, .none: return false
        }
    }

    public func with(mode: ListeningMode) -> SoundModes {
        var b = bytes
        b[0] = mode.rawValue
        if case .nibble(_, _, true) = layout { b[2] = mode.rawValue }
        return SoundModes(body: b, layout: layout)!
    }

    /// Keeps the low nibble of byte 1 as the earbuds sent it. Unchanged when
    /// the layout has no levels.
    public func with(noiseCancelingLevel level: Int) -> SoundModes {
        guard let levels = levelRange else { return self }
        var b = bytes
        b[1] = UInt8(min(max(level, levels.lowerBound), levels.upperBound)) << 4 | (b[1] & 0x0F)
        return SoundModes(body: b, layout: layout)!
    }

    /// Whether `target` differs from this body only in the mode (byte 0, and
    /// byte 2 where the model repeats it) and the level nibble. The apps
    /// never send any other change.
    public func differsOnlyInModeOrLevel(_ target: SoundModes) -> Bool {
        guard target.layout == layout, target.bytes.count == bytes.count else { return false }
        var modeAtByte2 = false
        if case .nibble(_, _, true) = layout { modeAtByte2 = true }
        for i in bytes.indices where bytes[i] != target.bytes[i] {
            switch i {
            case 0: continue
            case 1 where levelRange != nil && bytes[1] & 0x0F == target.bytes[1] & 0x0F: continue
            case 2 where modeAtByte2 && target.bytes[2] == target.bytes[0]: continue
            default: return false
            }
        }
        return true
    }

    /// The body seen from firmware 03.61, for when no push has arrived yet:
    /// [mode, level << 4, transparency mode, 0, 0, ff, 0, ff]. D1206 only.
    public static func template(mode: ListeningMode, noiseCancelingLevel level: Int, transparencyMode: UInt8) -> SoundModes {
        SoundModes(body: [mode.rawValue, UInt8(min(max(level, 1), 5)) << 4, transparencyMode, 0, 0, 0xFF, 0, 0xFF])!
    }

    public func setPacket() -> Packet {
        Packet(direction: .outbound, command: .setSoundModes, body: bytes)
    }
}
