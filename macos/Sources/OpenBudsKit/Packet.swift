// SPDX-License-Identifier: GPL-3.0-or-later
// Packet framing of soundcore earbuds. The layout and checksum follow
// OpenSCQ30 (https://github.com/Oppzippy/OpenSCQ30, GPL-3.0-or-later,
// Copyright Oppzippy and contributors). See adr/0002-native-protocol-per-platform.md.

import Foundation

public enum Direction: Sendable {
    case outbound
    case inbound

    public var prefix: [UInt8] {
        switch self {
        case .outbound: return [0x08, 0xEE, 0x00, 0x00, 0x00]
        case .inbound: return [0x09, 0xFF, 0x00, 0x00, 0x01]
        }
    }
}

public struct Command: Hashable, Sendable, CustomStringConvertible {
    public let group: UInt8
    public let id: UInt8

    public init(_ group: UInt8, _ id: UInt8) {
        self.group = group
        self.id = id
    }

    /// Set commands have the high bit of the id set.
    public var isWrite: Bool { id & 0x80 != 0 }

    public var description: String { String(format: "%02x %02x", group, id) }

    public static let requestState = Command(0x01, 0x01)
    /// Pushed by the earbuds: [left, right, case] battery levels.
    public static let batteryUpdate = Command(0x01, 0x03)
    /// Pushed when an earbud goes into or comes out of the case. Layout unknown.
    public static let twsUpdate = Command(0x01, 0x02)
    /// Pushed on charging changes by older models; not seen from the D1206 yet.
    public static let chargingUpdate = Command(0x01, 0x04)
    /// Pushed when an earbud is taken out of or put back in the ear. Not
    /// decoded: byte 1 went 00/01 with the ear, but entry 47, which moved with
    /// it, also read 00 with both buds in (it may follow playback instead).
    public static let wearUpdate = Command(0x01, 0xBC)
    /// Serial number and firmware versions on older models. Carries the
    /// serial number: never logged.
    public static let serialNumberAndFirmware = Command(0x01, 0x05)
    /// Pushed by the earbuds when the listening mode changes.
    public static let soundModesUpdate = Command(0x06, 0x01)
    public static let setSoundModes = Command(0x06, 0x81)
    /// Wearing detection ("Pause when removed") on/off, one byte. From
    /// OpenSCQ30 (SET_WEARING_DETECTION_COMMAND, also its auto play/pause);
    /// confirmed on the D1206, which acknowledges it with an empty 01 81 and
    /// reports the setting in state entry 27. See docs/protocol/soundcore-d1206.md.
    public static let setWearingDetection = Command(0x01, 0x81)
    /// Read request with a one-byte setting id; 41 08 08 asks for wearing
    /// detection and the earbuds answer 41 08 [08, 00 or 01]. From OpenSCQ30
    /// pull request 414 (Liberty 5 Pro), confirmed on the D1206.
    public static let wearingDetectionQuery = Command(0x41, 0x08)
}

public struct Packet: Equatable, Sendable {
    public let direction: Direction
    public let command: Command
    public let body: [UInt8]

    public init(direction: Direction, command: Command, body: [UInt8] = []) {
        self.direction = direction
        self.command = command
        self.body = body
    }

    /// Five direction bytes, two command bytes, two length bytes, one checksum byte.
    static let overhead = 10

    public func bytes() -> [UInt8] {
        let length = Packet.overhead + body.count
        var out = direction.prefix
        out += [command.group, command.id, UInt8(length & 0xFF), UInt8(length >> 8)]
        out += body
        out.append(Packet.checksum(out))
        return out
    }

    public static func checksum<S: Sequence>(_ bytes: S) -> UInt8 where S.Element == UInt8 {
        bytes.reduce(0, &+)
    }
}

extension Packet: CustomStringConvertible {
    public var description: String { "Packet(\(command), \(body.count) bytes)" }
}

/// Reassembles inbound packets from an RFCOMM byte stream. Bytes before a
/// valid header and packets with a bad checksum are dropped.
public struct PacketDecoder {
    private var buffer: [UInt8] = []
    public private(set) var droppedBytes = 0

    public init() {}

    public mutating func feed<S: Sequence>(_ bytes: S) -> [Packet] where S.Element == UInt8 {
        buffer.append(contentsOf: bytes)
        var packets: [Packet] = []
        let prefix = Direction.inbound.prefix
        while true {
            guard let start = PacketDecoder.find(prefix, in: buffer) else {
                // Keep a possible partial prefix at the end.
                let keep = min(buffer.count, prefix.count - 1)
                droppedBytes += buffer.count - keep
                buffer.removeFirst(buffer.count - keep)
                return packets
            }
            if start > 0 {
                droppedBytes += start
                buffer.removeFirst(start)
            }
            guard buffer.count >= 9 else { return packets }
            let length = Int(buffer[7]) | Int(buffer[8]) << 8
            guard length >= Packet.overhead else {
                droppedBytes += 1
                buffer.removeFirst()
                continue
            }
            guard buffer.count >= length else { return packets }
            let candidate = Array(buffer[0..<length])
            if Packet.checksum(candidate.dropLast()) == candidate[length - 1] {
                packets.append(Packet(
                    direction: .inbound,
                    command: Command(candidate[5], candidate[6]),
                    body: Array(candidate[9..<(length - 1)])
                ))
                buffer.removeFirst(length)
            } else {
                droppedBytes += 1
                buffer.removeFirst()
            }
        }
    }

    static func find(_ needle: [UInt8], in haystack: [UInt8]) -> Int? {
        guard haystack.count >= needle.count else { return nil }
        for i in 0...(haystack.count - needle.count) where haystack[i..<(i + needle.count)].elementsEqual(needle) {
            return i
        }
        return nil
    }
}

public enum Hex {
    public static func decode(_ string: String) -> [UInt8]? {
        let clean = string.filter { !$0.isWhitespace }
        guard clean.count % 2 == 0 else { return nil }
        var out: [UInt8] = []
        out.reserveCapacity(clean.count / 2)
        var index = clean.startIndex
        while index < clean.endIndex {
            let next = clean.index(index, offsetBy: 2)
            guard let byte = UInt8(clean[index..<next], radix: 16) else { return nil }
            out.append(byte)
            index = next
        }
        return out
    }

    public static func encode<S: Sequence>(_ bytes: S, separator: String = "") -> String where S.Element == UInt8 {
        bytes.map { String(format: "%02x", $0) }.joined(separator: separator)
    }
}
