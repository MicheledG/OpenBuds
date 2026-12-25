// SPDX-License-Identifier: GPL-3.0-or-later
// RFCOMM control channel to soundcore earbuds through IOBluetooth. The
// service selection follows OpenSCQ30's macOS backend: prefer the vendor
// service 0cf12d31-fac3-4553-bd80-d6832e7xxxxx. There is no fallback to the
// Serial Port Profile: on the Liberty Buds 2 that service is a log channel.

import Foundation
import IOBluetooth
import OpenBudsKit

/// The steps of opening the control channel, in order.
public enum OpenStep: String, Sendable {
    case serviceQuery = "reading the earbuds' service list"
    case link = "connecting to the earbuds"
    case linkReset = "reconnecting the earbuds' link"
    case channelStart = "starting to open the control channel"
    case channelOpen = "opening the control channel"

    /// The step in the app's language; the raw value is for logs.
    var localizedName: String {
        switch self {
        case .serviceQuery: return L("reading the earbuds' service list")
        case .link: return L("connecting to the earbuds")
        case .linkReset: return L("reconnecting the earbuds' link")
        case .channelStart: return L("starting to open the control channel")
        case .channelOpen: return L("opening the control channel")
        }
    }
}

public enum ConnectionError: Error, CustomStringConvertible {
    case noControlService
    case openFailed(OpenStep, IOReturn)
    case timedOut(OpenStep)
    case blockedByWritePolicy(Command)
    case writeFailed(IOReturn)
    case notOpen

    public var description: String {
        switch self {
        case .noControlService: return "The earbuds do not offer a control channel."
        case .openFailed(let step, let code): return "Failed while \(step.rawValue): \(IOReturnName.describe(code))."
        case .timedOut(let step): return "Timed out while \(step.rawValue)."
        case .blockedByWritePolicy(let command): return "Command \(command) is not allowed yet."
        case .writeFailed(let code): return "Could not send to the earbuds: \(IOReturnName.describe(code))."
        case .notOpen: return "The control channel is not open."
        }
    }

    /// What the menu shows; `description` stays in English for logs.
    public var message: String {
        switch self {
        case .noControlService: return L("The earbuds do not offer a control channel.")
        case .openFailed(let step, let code): return L("Failed while %@: %@.", step.localizedName, IOReturnName.describe(code))
        case .timedOut(let step): return L("Timed out while %@.", step.localizedName)
        case .blockedByWritePolicy(let command): return L("Command %@ is not allowed yet.", command)
        case .writeFailed(let code): return L("Could not send to the earbuds: %@.", IOReturnName.describe(code))
        case .notOpen: return L("The control channel is not open.")
        }
    }

    /// What the user can try, most likely first.
    public var hints: [String] {
        switch self {
        case .openFailed(.channelStart, _), .openFailed(.channelOpen, _):
            return [
                L("Only one program on this Mac can hold the control channel: quit the OpenBuds menu bar app and any other earbuds tool, then retry."),
                L("Check that the app you run this from is allowed to use Bluetooth: System Settings > Privacy & Security > Bluetooth."),
                L("Disconnect the earbuds from other phones or computers (or turn their Bluetooth off), then retry."),
                L("Put both earbuds in the case, close it for 10 seconds, take them out and let them reconnect to this Mac."),
            ]
        case .timedOut(.channelOpen):
            return [
                L("The link to the earbuds can get stuck; reconnecting it once usually helps (audio drops for a few seconds)."),
                L("Put both earbuds in the case, close it for 10 seconds, take them out and let them reconnect to this Mac."),
            ]
        case .openFailed(.link, _), .openFailed(.linkReset, _), .timedOut(.link), .timedOut(.linkReset):
            return [L("Connect the earbuds to this Mac in Bluetooth settings, then retry.")]
        case .openFailed(.serviceQuery, _), .timedOut(.serviceQuery), .noControlService:
            return [L("Open System Settings > Bluetooth, click the info button next to the earbuds once, then retry.")]
        default:
            return []
        }
    }
}

/// Names for the IOReturn codes IOBluetooth returns when opening a channel.
public enum IOReturnName {
    public static func describe(_ code: IOReturn) -> String {
        let hex = String(format: "0x%08x", UInt32(bitPattern: code))
        let names: [UInt32: String] = [
            0xE000_02BC: "general error",
            0xE000_02C1: "not privileged",
            0xE000_02C5: "exclusive access",
            0xE000_02CD: "not open",
            0xE000_02D5: "busy",
            0xE000_02D6: "timeout",
            0xE000_02E2: "not permitted",
            0xE000_02E4: "no device",
            0xE000_02F0: "not responding",
        ]
        return names[UInt32(bitPattern: code)].map { "\($0) (\(hex))" } ?? hex
    }
}

public enum Earbuds {
    // The last 20 bits carry the model: the Liberty Buds 2 use ...2e7d1206.
    static let vendorPrefix: [UInt8] = [0x0C, 0xF1, 0x2D, 0x31, 0xFA, 0xC3, 0x45, 0x53, 0xBD, 0x80, 0xD6, 0x83, 0x2E]

    /// Paired devices that look like supported earbuds: those with the control
    /// service before those known by name only (a speaker), then connected ones first.
    public static func pairedCandidates() -> [IOBluetoothDevice] {
        let paired = (IOBluetoothDevice.pairedDevices() as? [IOBluetoothDevice]) ?? []
        return paired
            .filter { device in
                DeviceCatalog.looksLikeSoundcore(bluetoothName: device.name ?? "") || controlChannelID(device) != nil
            }
            .map { (device: $0, rank: (controlChannelID($0) != nil ? 2 : 0) + ($0.isConnected() ? 1 : 0)) }
            .sorted { $0.rank > $1.rank }
            .map(\.device)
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

    /// The vendor control service UUID from the cached SDP records, as a
    /// string; its last 20 bits carry the model number.
    public static func controlServiceUUID(_ device: IOBluetoothDevice) -> String? {
        let records = (device.services as? [IOBluetoothSDPServiceRecord]) ?? []
        for record in records {
            for uuid in serviceClassUUIDs(record) where isVendor(uuid) {
                return Hex.encode(uuid)
            }
        }
        return nil
    }

    /// The device profile for these earbuds: from the control service UUID,
    /// then the Bluetooth name. See adr/0007-device-profiles-for-soundcore-models.md.
    public static func profile(for device: IOBluetoothDevice) -> DeviceProfile {
        DeviceCatalog.detect(serviceUUID: controlServiceUUID(device), bluetoothName: device.name)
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

/// One control channel. All calls and callbacks happen on the main thread:
/// the caller must run the main run loop (an app does; the probe pumps it).
///
/// The open sequence follows OpenSCQ30's macOS backend: query SDP if the
/// cache is empty, open the baseband link if needed, open the channel
/// asynchronously and wait for rfcommChannelOpenComplete, which is the only
/// reliable sign that the channel can be written.
public final class RFCOMMConnection: NSObject, IOBluetoothRFCOMMChannelDelegate {
    public let device: IOBluetoothDevice
    private var channel: IOBluetoothRFCOMMChannel?
    private var openComplete = false
    private var decoder = PacketDecoder()

    private var pending: ((Result<Void, ConnectionError>) -> Void)?
    private var pendingStep: OpenStep = .channelStart
    private var timeoutTimer: Timer?
    private var openTimeout: TimeInterval = 5

    /// The model these earbuds were detected as; the write policy checks
    /// every send against it. Unknown until set, so nothing is written.
    public var profile: DeviceProfile = .unknown()

    public var onPacket: ((Packet) -> Void)?
    public var onClose: (() -> Void)?
    /// Called after each packet goes out: the earbuds must answer it.
    public var onSent: (() -> Void)?
    /// Progress lines for diagnostics; never carries identifiers.
    public var onLog: ((String) -> Void)?

    public init(device: IOBluetoothDevice) {
        self.device = device
    }

    public var isOpen: Bool { openComplete && (channel?.isOpen() ?? false) }

    /// Opens the control channel and calls `completion` once, on the main
    /// thread. `resetLink` first closes and reopens the baseband link, which
    /// unsticks a channel that never completes opening but drops audio for
    /// a few seconds.
    public func open(resetLink: Bool = false, timeout: TimeInterval = 5, completion: @escaping (Result<Void, ConnectionError>) -> Void) {
        if isOpen { completion(.success(())); return }
        if pending != nil { fail(.openFailed(.channelStart, kIOReturnBusy)) }
        closeChannel()
        pending = completion
        openTimeout = timeout
        if (device.services ?? []).isEmpty {
            log("no cached service records; querying the earbuds")
            pendingStep = .serviceQuery
            let status = device.performSDPQuery(self)
            guard status == kIOReturnSuccess else { fail(.openFailed(.serviceQuery, status)); return }
            arm(timeout: 10)
        } else {
            afterServiceQuery(resetLink: resetLink)
        }
    }

    @objc public func sdpQueryComplete(_ device: IOBluetoothDevice!, status: IOReturn) {
        guard pending != nil, pendingStep == .serviceQuery else { return }
        disarm()
        guard status == kIOReturnSuccess else { fail(.openFailed(.serviceQuery, status)); return }
        afterServiceQuery(resetLink: false)
    }

    private func afterServiceQuery(resetLink: Bool) {
        guard let id = Earbuds.controlChannelID(device) else { fail(.noControlService); return }
        log("control service on channel \(id)")
        if resetLink {
            resetBaseband { [weak self] in self?.startChannel(id) }
        } else if !device.isConnected() {
            log("earbuds not connected; opening the link")
            let status = device.openConnection()
            guard status == kIOReturnSuccess else { fail(.openFailed(.link, status)); return }
            startChannel(id)
        } else {
            startChannel(id)
        }
    }

    private func resetBaseband(then next: @escaping () -> Void) {
        log("closing the link to the earbuds")
        pendingStep = .linkReset
        let status = device.closeConnection()
        if status != kIOReturnSuccess { log("closing the link returned \(IOReturnName.describe(status))") }
        // Opening while the close is still in flight leaves the channel stuck.
        let deadline = Date().addingTimeInterval(5)
        func poll() {
            if !device.isConnected() {
                log("link closed; reopening it")
                let status = device.openConnection()
                guard status == kIOReturnSuccess else { fail(.openFailed(.linkReset, status)); return }
                next()
            } else if Date() > deadline {
                fail(.timedOut(.linkReset))
            } else {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.05, execute: poll)
            }
        }
        poll()
    }

    private func startChannel(_ id: BluetoothRFCOMMChannelID) {
        pendingStep = .channelStart
        log("opening channel \(id)")
        var opened: IOBluetoothRFCOMMChannel?
        let status = device.openRFCOMMChannelAsync(&opened, withChannelID: id, delegate: self)
        guard status == kIOReturnSuccess, let opened else { fail(.openFailed(.channelStart, status)); return }
        channel = opened
        pendingStep = .channelOpen
        arm(timeout: openTimeout)
    }

    public func rfcommChannelOpenComplete(_ rfcommChannel: IOBluetoothRFCOMMChannel!, status error: IOReturn) {
        guard rfcommChannel === channel else { return }
        disarm()
        guard error == kIOReturnSuccess else { fail(.openFailed(.channelOpen, error)); return }
        openComplete = true
        log("channel open (MTU \(rfcommChannel.getMTU()))")
        let completion = pending
        pending = nil
        completion?(.success(()))
    }

    private func arm(timeout: TimeInterval) {
        disarm()
        let step = pendingStep
        timeoutTimer = Timer.scheduledTimer(withTimeInterval: timeout, repeats: false) { [weak self] _ in
            self?.fail(.timedOut(step))
        }
    }

    private func disarm() {
        timeoutTimer?.invalidate()
        timeoutTimer = nil
    }

    private func fail(_ error: ConnectionError) {
        disarm()
        closeChannel()
        let completion = pending
        pending = nil
        completion?(.failure(error))
    }

    private func closeChannel() {
        openComplete = false
        guard let channel else { return }
        channel.setDelegate(nil)
        channel.close()
        self.channel = nil
    }

    private func log(_ line: String) { onLog?(line) }

    public func close() {
        disarm()
        pending = nil
        closeChannel()
    }

    /// Sends a packet if the write policy allows it.
    public func send(_ packet: Packet) throws {
        guard WritePolicy.allows(packet, profile: profile) else { throw ConnectionError.blockedByWritePolicy(packet.command) }
        guard let channel, openComplete else { throw ConnectionError.notOpen }
        let bytes = packet.bytes()
        let mtu = Int(channel.getMTU())
        let chunkSize = mtu > 0 ? mtu : bytes.count
        for start in stride(from: 0, to: bytes.count, by: max(chunkSize, 1)) {
            var chunk = Array(bytes[start..<min(start + chunkSize, bytes.count)])
            let status = chunk.withUnsafeMutableBytes { raw in
                channel.writeSync(raw.baseAddress, length: UInt16(raw.count))
            }
            guard status == kIOReturnSuccess else { throw ConnectionError.writeFailed(status) }
        }
        onSent?()
    }

    public func rfcommChannelData(_ rfcommChannel: IOBluetoothRFCOMMChannel!, data dataPointer: UnsafeMutableRawPointer!, length dataLength: Int) {
        let bytes = UnsafeBufferPointer(start: dataPointer.assumingMemoryBound(to: UInt8.self), count: dataLength)
        for packet in decoder.feed(bytes) { onPacket?(packet) }
    }

    public func rfcommChannelClosed(_ rfcommChannel: IOBluetoothRFCOMMChannel!) {
        guard rfcommChannel === channel else { return }
        if pending != nil {
            fail(.openFailed(pendingStep, kIOReturnNotOpen))
            return
        }
        channel = nil
        openComplete = false
        onClose?()
    }
}
