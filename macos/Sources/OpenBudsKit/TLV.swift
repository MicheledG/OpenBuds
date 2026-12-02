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

/// One byte that differs between two state bodies, for the probe's dump.
public struct ByteChange: Equatable, Sendable {
    public enum Part: Equatable, Sendable {
        case type
        case length
        case value(Int)
    }

    public let offset: Int
    /// The TLV entry the byte belongs to in the earlier body (the later one
    /// when the earlier body is shorter), nil when neither parses as TLV.
    public let entryType: UInt8?
    public let part: Part?
    /// nil when that body is too short to have the byte.
    public let before: UInt8?
    public let after: UInt8?
}

extension TLV {
    /// Every offset where the two bodies differ, with the TLV entry it falls in.
    public static func byteDiff(_ before: [UInt8], _ after: [UInt8]) -> [ByteChange] {
        let beforeMap = layout(before)
        let afterMap = layout(after)
        return (0..<max(before.count, after.count)).compactMap { i in
            let old = i < before.count ? before[i] : nil
            let new = i < after.count ? after[i] : nil
            guard old != new else { return nil }
            let place = beforeMap?[i] ?? afterMap?[i]
            return ByteChange(offset: i, entryType: place?.0, part: place?.1, before: old, after: new)
        }
    }

    /// Offset → (entry type, part) for a body that parses as TLV.
    private static func layout(_ body: [UInt8]) -> [Int: (UInt8, ByteChange.Part)]? {
        guard parse(body) != nil else { return nil }
        var map: [Int: (UInt8, ByteChange.Part)] = [:]
        var i = 0
        while i + 1 < body.count {
            let type = body[i]
            let length = Int(body[i + 1])
            map[i] = (type, .type)
            map[i + 1] = (type, .length)
            for k in 0..<length { map[i + 2 + k] = (type, .value(k)) }
            i += 2 + length
        }
        return map
    }
}
