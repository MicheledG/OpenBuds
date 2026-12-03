// SPDX-License-Identifier: GPL-3.0-or-later
// Multipoint ("dual connection") packets of the 0b group. Layout from
// OpenSCQ30 (common/packet/inbound/dual_connections_device.rs) and the
// vendor app's code as read by PairFree; see docs/protocol/soundcore-d1206.md,
// section Multipoint. These packets carry other devices' Bluetooth addresses
// and names: nothing in this file may print either. The probe shows devices
// only as "device 1", "device 2", … and a name's length.

public enum Multipoint {
    public static let listCommand = Command(0x0B, 0x01)
    public static let activeSourceCommand = Command(0x0B, 0x02)
    public static let disconnectCommand = Command(0x0B, 0x81)
    public static let connectCommand = Command(0x0B, 0x82)

    /// One remembered device from a 0b 01 answer.
    public struct Device: Equatable, Sendable {
        public var isConnected: Bool
        /// The six address bytes exactly as the earbuds sent them; echoed
        /// unchanged in connect and disconnect.
        public var address: [UInt8]
        public var name: String

        public init(isConnected: Bool, address: [UInt8], name: String) {
            self.isConnected = isConnected
            self.address = address
            self.name = name
        }
    }

    /// One 0b 01 answer: packet count, packet index (from 1), then entries of
    /// `length (40), connected, 6 address bytes, name (length - 8 bytes, zero-padded)`.
    public struct ListPage: Equatable, Sendable {
        public var total: Int
        public var index: Int
        public var devices: [Device]

        public init?(body: [UInt8]) {
            guard body.count >= 2 else { return nil }
            total = Int(body[0])
            index = Int(body[1])
            devices = []
            var i = 2
            while i < body.count {
                let length = Int(body[i])
                guard length >= 8, i + 8 <= body.count else { return nil }
                let address = Array(body[(i + 2)..<(i + 8)])
                // Clamped: real devices send a last entry a few bytes short.
                let nameEnd = min(i + length, body.count)
                let raw = Array(body[(i + 8)..<nameEnd])
                let trimmed = raw.prefix { $0 != 0 }
                devices.append(Device(isConnected: body[i + 1] != 0, address: address, name: String(decoding: trimmed, as: UTF8.self)))
                i += length
            }
        }
    }

    /// The 0b 02 body: flag, then the active audio source's address.
    public struct ActiveSource: Equatable, Sendable {
        public var isActive: Bool
        public var address: [UInt8]

        public init?(body: [UInt8]) {
            guard body.count == 7 else { return nil }
            isActive = body[0] != 0
            address = Array(body[1...])
        }
    }

    /// Gives each address a stable label ("device 1", "device 2", …) for the
    /// life of one probe run, in the order the addresses first appear.
    public struct Labels: Sendable {
        private var known: [[UInt8]] = []

        public init() {}

        public mutating func label(_ address: [UInt8]) -> String {
            if let i = known.firstIndex(of: address) { return "device \(i + 1)" }
            known.append(address)
            return "device \(known.count)"
        }

        /// The address behind "device n" (1-based), if seen in this run.
        public func address(ofDevice n: Int) -> [UInt8]? {
            n >= 1 && n <= known.count ? known[n - 1] : nil
        }
    }

    /// A masked, one-line description of any 0b packet body: never an
    /// address, a name or raw bytes.
    public static func describe(_ packet: Packet, labels: inout Labels) -> String {
        switch packet.command {
        case listCommand:
            guard let page = ListPage(body: packet.body) else { return "device list (not parsed; \(packet.body.count) bytes, masked)" }
            let rows = page.devices.map { d in
                "\(labels.label(d.address)): \(d.isConnected ? "connected" : "not connected"), name \(d.name.utf8.count) bytes"
            }
            let list = rows.isEmpty ? "no devices" : rows.joined(separator: "; ")
            return "device list page \(page.index) of \(page.total): \(list)"
        case activeSourceCommand:
            guard let source = ActiveSource(body: packet.body) else {
                return packet.body.isEmpty ? "active source: empty" : "active source (not parsed; \(packet.body.count) bytes, masked)"
            }
            return source.isActive ? "active source: \(labels.label(source.address))" : "active source: none"
        case disconnectCommand where packet.body.isEmpty:
            return "acknowledged the disconnect"
        case connectCommand where packet.body.isEmpty:
            return "acknowledged the connect"
        default:
            return "\(packet.body.count) bytes, masked (multipoint packets carry other devices' addresses)"
        }
    }
}
