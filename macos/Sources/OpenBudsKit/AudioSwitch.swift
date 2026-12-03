// SPDX-License-Identifier: GPL-3.0-or-later
// Moving the audio to the other connected device, and disconnecting this one.
// The earbuds have no command that makes a device the active source: the
// vendor app's code (as read by PairFree), OpenSCQ30 and Gadgetbridge know
// only 0b 81 disconnect, 0b 82 connect, 0b 83 forget, 0b 84 multipoint and
// 0b 85 pairing. So a switch is a sequence of those writes; which sequence
// works on the Liberty Buds 2 is what the probe's `switch` field test finds
// out. See adr/0014-switch-audio-and-disconnect-this-device.md.

public enum AudioSwitch {
    /// The candidate sequences, by their probe names.
    public enum Method: String, CaseIterable, Sendable {
        /// 0b 82 to the other device while it is still connected.
        case reconnect
        /// 0b 81 then 0b 82 to the other device.
        case bounceOther = "bounce-other"
        /// 0b 81 to this host; the host then reopens its own link.
        case bounceSelf = "bounce-self"
        /// 0b 81 to this host, which stays off until it reconnects.
        case dropSelf = "drop-self"
        /// The host closes its own link, without writing to the earbuds.
        case closeLink = "close-link"

        /// Whether this host's own link goes down on the way.
        public var dropsHost: Bool { self == .bounceSelf || self == .dropSelf || self == .closeLink }
    }

    public enum Step: Equatable, Sendable {
        case send(SettingsWrite)
        case wait(seconds: Double)
        /// The host closes its link to the earbuds (no packet).
        case closeHostLink
        /// The host reopens its link and the control channel.
        case reopenHostLink
    }

    /// The method the apps use; nil until probe plan step 6 proves one, and
    /// until then the apps offer the switch only with the field-test switch.
    public static let appMethod: Method? = nil
    /// The method tried under the field-test switch before step 6 settles it.
    public static let fieldTestMethod: Method = .bounceOther

    public static var effectiveMethod: Method? { appMethod ?? (WritePolicy.fieldTestOverride ? fieldTestMethod : nil) }

    /// Seconds between disconnecting a device and connecting it again.
    public static let bounceGap: Double = 3
    /// How long `drop-self` and `close-link` leave this host off in the probe.
    public static let probeOffTime: Double = 10

    /// The steps of one method. `host` and `other` are the address bytes
    /// exactly as the earbuds listed them.
    public static func steps(_ method: Method, host: [UInt8], other: [UInt8]) -> [Step] {
        switch method {
        case .reconnect:
            return [.send(.connect(address: other))]
        case .bounceOther:
            return [.send(.disconnect(address: other)), .wait(seconds: bounceGap), .send(.connect(address: other))]
        case .bounceSelf:
            return [.send(.disconnect(address: host)), .wait(seconds: bounceGap), .reopenHostLink]
        case .dropSelf:
            return [.send(.disconnect(address: host)), .wait(seconds: probeOffTime), .reopenHostLink]
        case .closeLink:
            return [.closeHostLink, .wait(seconds: probeOffTime), .reopenHostLink]
        }
    }

    /// The device the audio should move to: the one other connected device.
    /// Nil when this host is not in the list or not exactly one other
    /// device is connected.
    public static func other(in devices: [Multipoint.Device], isHost: ([UInt8]) -> Bool) -> Multipoint.Device? {
        guard devices.contains(where: { isHost($0.address) }) else { return nil }
        let others = devices.filter { $0.isConnected && !isHost($0.address) }
        return others.count == 1 ? others[0] : nil
    }
}
