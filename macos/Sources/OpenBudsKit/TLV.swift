// SPDX-License-Identifier: GPL-3.0-or-later
// The Liberty Buds 2 state body is a list of type, length, value entries.
// See docs/protocol/soundcore-d1206.md.

public struct TLVEntry: Equatable, Sendable {
    public let type: UInt8
    public let value: [UInt8]
}

public enum TLV {
    /// Parses the whole body. Returns nil if an entry runs past the end.
    public static func parse(_ body: [UInt8]) -> [TLVEntry]? {
        var entries: [TLVEntry] = []
        var i = 0
        while i < body.count {
            guard i + 2 <= body.count else { return nil }
            let type = body[i]
            let length = Int(body[i + 1])
            guard i + 2 + length <= body.count else { return nil }
            entries.append(TLVEntry(type: type, value: Array(body[(i + 2)..<(i + 2 + length)])))
            i += 2 + length
        }
        return entries
    }
}
