// SPDX-License-Identifier: GPL-3.0-or-later
// RFCOMM control channel to soundcore earbuds through IOBluetooth. The
// service selection follows OpenSCQ30's macOS backend: prefer the vendor
// service 0cf12d31-fac3-4553-bd80-d6832e7xxxxx. There is no fallback to the
// Serial Port Profile: on the Liberty Buds 2 that service is a log channel.

import Foundation
import IOBluetooth
import OpenBudsKit

public enum ConnectionError: Error, CustomStringConvertible {
    case noControlService
    case openFailed(IOReturn)
    case blockedByWritePolicy(Command)
    case writeFailed(IOReturn)
    case notOpen

    public var description: String {
        switch self {
        case .noControlService: return "The earbuds do not offer a control channel."
        case .openFailed(let code): return "Could not open the control channel (\(String(format: "0x%08x", code)))."
        case .blockedByWritePolicy(let command): return "Command \(command) is not allowed yet."
        case .writeFailed(let code): return "Could not send to the earbuds (\(String(format: "0x%08x", code)))."
        case .notOpen: return "The control channel is not open."
        }
    }
}

public enum Earbuds {
    // The last 20 bits carry the model: the Liberty Buds 2 use ...2e7d1206.
    static let vendorPrefix: [UInt8] = [0x0C, 0xF1, 0x2D, 0x31, 0xFA, 0xC3, 0x45, 0x53, 0xBD, 0x80, 0xD6, 0x83, 0x2E]

    /// Paired devices that look like supported earbuds, connected ones first.
    public static func pairedCandidates() -> [IOBluetoothDevice] {
        let paired = (IOBluetoothDevice.pairedDevices() as? [IOBluetoothDevice]) ?? []
        return paired
            .filter { device in
                let name = (device.name ?? "").lowercased()
                return name.contains("liberty") || name.contains("soundcore") || controlChannelID(device) != nil
            }
            .sorted { $0.isConnected() && !$1.isConnected() }
    }

    /// RFCOMM channel id of the control service, from the cached SDP records.
    public static func controlChannelID(_ device: IOBluetoothDevice) -> BluetoothRFCOMMChannelID? {
        let records = (device.services as? [IOBluetoothSDPServiceRecord]) ?? []
        for record in records {
            var channel: BluetoothRFCOMMChannelID = 0
            guard record.getRFCOMMChannelID(&channel) == kIOReturnSuccess else { continue }
            for uuid in serviceClassUUIDs(record) {
                if isVendor(uuid) { return channel }
            }
        }
        return nil
    }

    static func serviceClassUUIDs(_ record: IOBluetoothSDPServiceRecord) -> [[UInt8]] {
        guard let list = record.getAttributeDataElement(BluetoothSDPServiceAttributeID(kBluetoothSDPAttributeIdentifierServiceClassIDList.rawValue)) else { return [] }
        // The earbuds publish a bare UUID here instead of a sequence of UUIDs.
        let elements = (list.getArrayValue() as? [IOBluetoothSDPDataElement]) ?? [list]
        return elements.compactMap { (element: IOBluetoothSDPDataElement) -> [UInt8]? in
            let value: IOBluetoothSDPUUID? = element.getUUIDValue()
            guard let uuid = value else { return nil }
            let full: IOBluetoothSDPUUID = uuid.getWithLength(16) ?? uuid
            return [UInt8](Data(referencing: full))
        }
    }

    static func isVendor(_ uuid: [UInt8]) -> Bool {
        uuid.count == 16 && Array(uuid.prefix(13)) == vendorPrefix && uuid[13] & 0xF0 == 0x70
    }
}

/// One open control channel. Callbacks arrive on the main run loop.
public final class RFCOMMConnection: NSObject, IOBluetoothRFCOMMChannelDelegate {
    public let device: IOBluetoothDevice
    private var channel: IOBluetoothRFCOMMChannel?
    private var decoder = PacketDecoder()

    public var onPacket: ((Packet) -> Void)?
    public var onClose: (() -> Void)?

    public init(device: IOBluetoothDevice) {
        self.device = device
    }

    public func open() throws {
        if channel != nil { return }
        if (device.services ?? []).isEmpty {
            device.performSDPQuery(nil)
        }
        guard let id = Earbuds.controlChannelID(device) else { throw ConnectionError.noControlService }
        var opened: IOBluetoothRFCOMMChannel?
        let status = device.openRFCOMMChannelSync(&opened, withChannelID: id, delegate: self)
        guard status == kIOReturnSuccess, let opened else { throw ConnectionError.openFailed(status) }
        channel = opened
    }

    public func close() {
        channel?.close()
        channel = nil
    }

    public var isOpen: Bool { channel?.isOpen() ?? false }

    /// Sends a packet if the write policy allows it.
    public func send(_ packet: Packet) throws {
        guard WritePolicy.allows(packet) else { throw ConnectionError.blockedByWritePolicy(packet.command) }
        guard let channel else { throw ConnectionError.notOpen }
        var bytes = packet.bytes()
        let status = bytes.withUnsafeMutableBytes { raw in
            channel.writeSync(raw.baseAddress, length: UInt16(raw.count))
        }
        guard status == kIOReturnSuccess else { throw ConnectionError.writeFailed(status) }
    }

    public func rfcommChannelData(_ rfcommChannel: IOBluetoothRFCOMMChannel!, data dataPointer: UnsafeMutableRawPointer!, length dataLength: Int) {
        let bytes = UnsafeBufferPointer(start: dataPointer.assumingMemoryBound(to: UInt8.self), count: dataLength)
        for packet in decoder.feed(bytes) { onPacket?(packet) }
    }

    public func rfcommChannelClosed(_ rfcommChannel: IOBluetoothRFCOMMChannel!) {
        channel = nil
        onClose?()
    }
}
