// SPDX-License-Identifier: GPL-3.0-or-later
// The sound modes body the Liberty Buds 2 push with 06 01 whenever the
// listening mode changes. Newer soundcore models write the same layout back
// with 06 81 (OpenSCQ30's D1202 and D1402 sound modes, GPL-3.0-or-later,
// Copyright Oppzippy and contributors); for the D1206 that write is a
// hypothesis until a field test confirms it. See docs/protocol/soundcore-d1206.md.

public struct SoundModes: Equatable, Sendable {
    public static let length = 8

    public let bytes: [UInt8]

    /// Accepts an 8-byte body whose first byte is a known listening mode.
    public init?(body: [UInt8]) {
        guard body.count == SoundModes.length, ListeningMode(rawValue: body[0]) != nil else { return nil }
        bytes = body
    }

    /// Byte 0.
    public var mode: ListeningMode { ListeningMode(rawValue: bytes[0])! }

    /// High nibble of byte 1, 1-5. Nil when out of range.
    public var noiseCancelingLevel: Int? {
        let level = Int(bytes[1] >> 4)
        return (1...5).contains(level) ? level : nil
    }

    /// A body a set command may carry: known mode and a level of 1-5.
    public var isWritable: Bool { noiseCancelingLevel != nil }

    public func with(mode: ListeningMode) -> SoundModes {
        var b = bytes
        b[0] = mode.rawValue
        return SoundModes(body: b)!
    }

    /// Keeps the low nibble of byte 1 as the earbuds sent it.
    public func with(noiseCancelingLevel level: Int) -> SoundModes {
        var b = bytes
        b[1] = UInt8(min(max(level, 1), 5)) << 4 | (b[1] & 0x0F)
        return SoundModes(body: b)!
    }

    /// The body seen from firmware 03.61, for when no push has arrived yet:
    /// [mode, level << 4, transparency mode, 0, 0, ff, 0, ff].
    public static func template(mode: ListeningMode, noiseCancelingLevel level: Int, transparencyMode: UInt8) -> SoundModes {
        SoundModes(body: [mode.rawValue, UInt8(min(max(level, 1), 5)) << 4, transparencyMode, 0, 0, 0xFF, 0, 0xFF])!
    }

    public func setPacket() -> Packet {
        Packet(direction: .outbound, command: .setSoundModes, body: bytes)
    }
}
